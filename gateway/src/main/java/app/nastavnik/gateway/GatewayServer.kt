package app.nastavnik.gateway

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.time.Instant
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Провайдеро-независимый OpenAI-совместимый ИИ-шлюз на JDK 17 HttpServer:
 * - GET /healthz
 * - POST /v1/device
 * - GET /v1/models (возвращает nastavnik-auto)
 * - POST /v1/chat/completions (авторизация Bearer, квоты photo/text, роутинг VISION/TEXT, SSE-стрим)
 *
 * Логи содержат ТОЛЬКО метаданные (время, статус, тип, модель, задержка) — никогда содержимое запросов и токены.
 */
class GatewayServer(
    private val config: GatewayConfig,
    private val store: QuotaStore,
    private val upstreamClient: OkHttpClient = defaultClient(),
    private val onLog: (String) -> Unit = { println(it) },
) : AutoCloseable {

    private val json = Json { ignoreUnknownKeys = true }
    private val executor = ThreadPoolExecutor(
        minOf(8, config.maxConcurrentRequests),
        config.maxConcurrentRequests,
        60L,
        TimeUnit.SECONDS,
        ArrayBlockingQueue(config.maxConcurrentRequests * 2),
        { r -> Thread(r, "gateway-http").apply { isDaemon = true } },
        ThreadPoolExecutor.CallerRunsPolicy(),
    )
    private val server: HttpServer = HttpServer.create(InetSocketAddress(config.host, config.port), 128).apply {
        executor = this@GatewayServer.executor
        createContext("/healthz") { handleSafe(it, ::handleHealth) }
        createContext("/v1/device") { handleSafe(it, ::handleDevice) }
        createContext("/v1/models") { handleSafe(it, ::handleModels) }
        createContext("/v1/chat/completions") { handleSafe(it, ::handleChatCompletions) }
    }

    val boundPort: Int get() = server.address.port

    fun start() {
        server.start()
        onLog("gateway_started host=${config.host} port=$boundPort")
    }

    override fun close() {
        server.stop(1)
        executor.shutdownNow()
    }

    private fun handleSafe(ex: HttpExchange, handler: (HttpExchange) -> Unit) {
        val started = System.nanoTime()
        try {
            handler(ex)
        } catch (e: Exception) {
            val ms = (System.nanoTime() - started) / 1_000_000L
            onLog("ts=${Instant.now()} path=${ex.requestURI.path} status=500 err=${e.javaClass.simpleName} ms=$ms")
            if (ex.responseCode < 0) {
                runCatching {
                    sendJson(ex, 500, errorJson("server_error", "Внутренняя ошибка шлюза"))
                }
            }
        } finally {
            runCatching { ex.close() }
        }
    }

    private fun handleHealth(ex: HttpExchange) {
        if (ex.requestMethod != "GET") {
            sendJson(ex, 405, errorJson("method_not_allowed", "Method not allowed"))
            return
        }
        sendJson(ex, 200, """{"status":"ok"}""")
    }

    internal fun resolveClientIp(ex: HttpExchange): String {
        val remoteIp = ex.remoteAddress?.address?.hostAddress?.trim().orEmpty()
        if (remoteIp.isNotEmpty() && remoteIp in config.trustedProxies) {
            val xff = ex.requestHeaders.getFirst("X-Forwarded-For").orEmpty()
            val hops = xff.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            // Идём справа налево, пропуская доверенные прокси, чтобы поддельный левый X-Forwarded-For не обходил лимит.
            val clientHop = hops.asReversed().firstOrNull { it !in config.trustedProxies }
            if (!clientHop.isNullOrBlank()) return clientHop
        }
        return remoteIp.ifBlank { "unknown" }
    }

    private fun handleDevice(ex: HttpExchange) {
        val started = System.nanoTime()
        if (ex.requestMethod != "POST") {
            sendJson(ex, 405, errorJson("method_not_allowed", "Use POST"))
            return
        }
        val ip = resolveClientIp(ex)
        val token = store.registerDevice(ip, config.deviceRegPerIpHour)
        val ms = (System.nanoTime() - started) / 1_000_000L
        if (token == null) {
            onLog("ts=${Instant.now()} path=/v1/device status=429 ms=$ms")
            sendJson(ex, 429, errorJson("rate_limit", "Слишком много регистраций с этого адреса. Попробуйте позже."))
            return
        }
        val body = buildJsonObject {
            put("token", token)
            put("model", AUTO_MODEL)
            put("free_photo_per_day", config.freePhotoPerDay)
            put("free_text_per_day", config.freeTextPerDay)
        }.toString()
        onLog("ts=${Instant.now()} path=/v1/device status=200 ms=$ms")
        sendJson(ex, 200, body)
    }

    private fun handleModels(ex: HttpExchange) {
        if (ex.requestMethod != "GET") {
            sendJson(ex, 405, errorJson("method_not_allowed", "Use GET"))
            return
        }
        val body = buildJsonObject {
            put("object", "list")
            put(
                "data",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("id", AUTO_MODEL)
                            put("object", "model")
                            put("owned_by", "nastavnik")
                        },
                    )
                },
            )
        }.toString()
        sendJson(ex, 200, body)
    }

    private fun handleChatCompletions(ex: HttpExchange) {
        val started = System.nanoTime()
        if (ex.requestMethod != "POST") {
            sendJson(ex, 405, errorJson("method_not_allowed", "Use POST"))
            return
        }
        val auth = ex.requestHeaders.getFirst("Authorization").orEmpty()
        val token = auth.removePrefix("Bearer ").trim().takeIf { auth.startsWith("Bearer ", ignoreCase = true) }
        if (token.isNullOrBlank() || !store.isValidToken(token)) {
            onLog("ts=${Instant.now()} path=/v1/chat/completions status=401")
            sendJson(ex, 401, errorJson("authentication_error", "Недействительный токен устройства"))
            return
        }

        val rawBytes = readBounded(ex.requestBody, config.maxBodyBytes)
        if (rawBytes == null) {
            onLog("ts=${Instant.now()} path=/v1/chat/completions status=413")
            sendJson(ex, 413, errorJson("request_too_large", "Слишком большой запрос (лимит ${config.maxBodyBytes / (1024 * 1024)} МБ)"))
            return
        }

        val payload = try {
            json.parseToJsonElement(rawBytes.toString(Charsets.UTF_8)).jsonObject
        } catch (_: Exception) {
            onLog("ts=${Instant.now()} path=/v1/chat/completions status=400 reason=bad_json")
            sendJson(ex, 400, errorJson("invalid_request", "Некорректный JSON"))
            return
        }

        val messages = payload["messages"] as? JsonArray
        if (messages == null || messages.isEmpty()) {
            onLog("ts=${Instant.now()} path=/v1/chat/completions status=400 reason=missing_messages")
            sendJson(ex, 400, errorJson("invalid_request", "Поле messages обязательно"))
            return
        }
        if (messages.size > config.maxMessages) {
            onLog("ts=${Instant.now()} path=/v1/chat/completions status=400 reason=too_many_messages count=${messages.size}")
            sendJson(ex, 400, errorJson("invalid_request", "Слишком длинный диалог (максимум ${config.maxMessages} сообщений)"))
            return
        }
        val textChars = countPromptChars(messages)
        if (textChars > config.maxPromptChars) {
            onLog("ts=${Instant.now()} path=/v1/chat/completions status=400 reason=prompt_too_long chars=$textChars")
            sendJson(ex, 400, errorJson("invalid_request", "Слишком длинный текст запроса"))
            return
        }

        val imageCount = countImages(payload)
        if (imageCount > config.maxImages) {
            onLog("ts=${Instant.now()} path=/v1/chat/completions status=400 reason=too_many_images count=$imageCount")
            sendJson(ex, 400, errorJson("invalid_request", "Слишком много изображений (максимум ${config.maxImages})"))
            return
        }

        val kind = if (imageCount > 0) QuotaKind.PHOTO else QuotaKind.TEXT
        val limit = if (kind == QuotaKind.PHOTO) config.freePhotoPerDay else config.freeTextPerDay
        val quota = store.consume(token, kind, limit)
        if (!quota.allowed) {
            val ms = (System.nanoTime() - started) / 1_000_000L
            onLog("ts=${Instant.now()} path=/v1/chat/completions status=429 kind=${kind.name.lowercase()} used=${quota.used} limit=${quota.limit} ms=$ms")
            val body = buildJsonObject {
                put(
                    "error",
                    buildJsonObject {
                        put("type", "quota_exceeded")
                        put("code", "quota_exceeded")
                        put("message", "Дневной лимит бесплатных проверок ИИ исчерпан. Завтра лимит обновится, а тренировки и карта знаний работают без ограничений.")
                        put("reset_at", quota.resetAtIso)
                    },
                )
            }.toString()
            sendJson(ex, 429, body)
            return
        }

        val targetModel = if (kind == QuotaKind.PHOTO) config.visionModel else config.textModel
        val stream = payload["stream"]?.jsonPrimitive?.booleanOrNull == true
        val forwardedJson = rewritePayload(payload, targetModel, config.maxTokensCap)

        val upstreamUrl = "${config.upstreamBaseUrl.trimEnd('/')}/chat/completions"
        val reqBuilder = Request.Builder()
            .url(upstreamUrl)
            .post(forwardedJson.toRequestBody(JSON_MEDIA))
            .header("Content-Type", "application/json")
        if (config.upstreamApiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${config.upstreamApiKey}")
        }

        val response = try {
            upstreamClient.newCall(reqBuilder.build()).execute()
        } catch (e: IOException) {
            store.refund(token, kind, quota.dayUtc)
            val ms = (System.nanoTime() - started) / 1_000_000L
            onLog("ts=${Instant.now()} path=/v1/chat/completions status=502 kind=${kind.name.lowercase()} model=$targetModel err=${e.javaClass.simpleName} ms=$ms")
            sendJson(ex, 502, errorJson("upstream_unavailable", "Сервис ИИ временно недоступен. Попробуйте ещё раз через несколько секунд."))
            return
        }

        response.use { resp ->
            val code = resp.code
            val ms = (System.nanoTime() - started) / 1_000_000L
            onLog("ts=${Instant.now()} path=/v1/chat/completions status=$code kind=${kind.name.lowercase()} model=$targetModel stream=$stream images=$imageCount ms=$ms")

            // Если upstream упал с 5xx или перегружен (429), возвращаем списанную квоту пользователю.
            if (code >= 500 || code == 429) {
                store.refund(token, kind, quota.dayUtc)
                val outCode = if (code == 429) 429 else 502
                val msg = if (code == 429) {
                    "Сервис ИИ временно перегружен. Повторите запрос чуть позже."
                } else {
                    "Сервис ИИ временно недоступен. Квота за этот запрос возвращена."
                }
                sendJson(ex, outCode, errorJson("upstream_error", msg))
                return
            }

            val respBody = resp.body
            if (stream && code in 200..299 && respBody != null) {
                ex.responseHeaders.set("Content-Type", "text/event-stream; charset=utf-8")
                ex.responseHeaders.set("Cache-Control", "no-cache")
                ex.sendResponseHeaders(code, 0)
                val out = ex.responseBody
                try {
                    respBody.byteStream().use { inp ->
                        val buf = ByteArray(4096)
                        while (true) {
                            val n = inp.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            out.flush()
                        }
                    }
                } catch (_: IOException) {
                    // Клиент оборвал SSE-соединение — тихо завершаем стрим без повторной отправки заголовков.
                } finally {
                    runCatching { out.close() }
                }
            } else {
                val bytes = respBody?.bytes() ?: ByteArray(0)
                val ct = resp.header("Content-Type") ?: "application/json; charset=utf-8"
                ex.responseHeaders.set("Content-Type", ct)
                ex.sendResponseHeaders(code, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
        }
    }

    private fun rewritePayload(src: JsonObject, targetModel: String, maxTokensCap: Int): String {
        val map = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
        // Пропускаем только белый список безопасных параметров chat/completions (защита от n>1, tools, logprobs и т.д.).
        for (key in ALLOWED_REQUEST_FIELDS) {
            src[key]?.let { map[key] = it }
        }
        map["model"] = JsonPrimitive(targetModel)
        val reqMax = src["max_tokens"]?.jsonPrimitive?.intOrNull
        map["max_tokens"] = JsonPrimitive(if (reqMax == null || reqMax <= 0) maxTokensCap else minOf(reqMax, maxTokensCap))
        val reqMaxComp = src["max_completion_tokens"]?.jsonPrimitive?.intOrNull
        if (reqMaxComp != null) {
            map["max_completion_tokens"] = JsonPrimitive(reqMaxComp.coerceIn(1, maxTokensCap))
        }
        return JsonObject(map).toString()
    }

    private fun countPromptChars(messages: JsonArray): Int {
        var chars = 0
        for (msgEl in messages) {
            val content = (msgEl as? JsonObject)?.get("content") ?: continue
            when (content) {
                is JsonPrimitive -> chars += content.contentOrNull?.length ?: 0
                is JsonArray -> {
                    for (partEl in content) {
                        val part = partEl as? JsonObject ?: continue
                        val type = part["type"]?.jsonPrimitive?.contentOrNull
                        if (type == "text" || type == "input_text") {
                            chars += part["text"]?.jsonPrimitive?.contentOrNull?.length ?: 0
                        }
                    }
                }
                else -> Unit
            }
        }
        return chars
    }

    private fun countImages(payload: JsonObject): Int {
        val messages = payload["messages"] as? JsonArray ?: return 0
        var count = 0
        for (msgEl in messages) {
            val content = (msgEl as? JsonObject)?.get("content") as? JsonArray ?: continue
            for (partEl in content) {
                val type = (partEl as? JsonObject)?.get("type")?.jsonPrimitive?.contentOrNull
                if (type == "image_url" || type == "input_image" || type == "image") {
                    count++
                }
            }
        }
        return count
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun sendJson(ex: HttpExchange, code: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
        ex.sendResponseHeaders(code, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private fun errorJson(code: String, message: String): String = buildJsonObject {
        put(
            "error",
            buildJsonObject {
                put("type", code)
                put("code", code)
                put("message", message)
            },
        )
    }.toString()

    companion object {
        const val AUTO_MODEL = "nastavnik-auto"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private val ALLOWED_REQUEST_FIELDS = setOf(
            "messages",
            "temperature",
            "top_p",
            "stream",
            "stop",
            "frequency_penalty",
            "presence_penalty",
            "response_format",
            "seed",
        )

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
