package app.nastavnik.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.UUID

/**
 * Клиент Сбер GigaChat API (работает в России напрямую без VPN).
 * Физическим лицам по Сбер ID (`scope=GIGACHAT_API_PERS`) предоставляется бесплатный годовой Freemium-лимит.
 *
 * Особенности протокола:
 * 1. Ключ авторизации (Base64) обменивается на временный OAuth `access_token` (30 минут) на `oauthUrl`;
 * 2. Изображения перед отправкой загружаются через `POST /files` (`purpose=general`) и передаются в `attachments: [fileId]`.
 */
class GigaChatClient(
    private val http: OkHttpClient,
    private val oauthUrl: String = DEFAULT_OAUTH_URL,
    apiBaseUrl: String = DEFAULT_API_BASE_URL,
    private val scope: String = DEFAULT_SCOPE,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : AiBackend {
    override val provider: AiProvider = AiProvider.GIGACHAT

    private val base = apiBaseUrl.trim().trimEnd('/')
    private val tokenMutex = Mutex()
    private var cachedCreds: String = ""
    private var cachedToken: String = ""
    private var expiresAtMs: Long = 0L

    override suspend fun stream(apiKey: String, request: ChatRequest, onUpdate: (StreamUpdate) -> Unit): String? {
        validate(apiKey, request)
        val token = ensureAccessToken(apiKey)
        val attachmentIds = uploadImages(token, request.images)
        val effectiveModel = modelForRequest(request.modelId, attachmentIds.isNotEmpty())
        val canFallback = attachmentIds.isNotEmpty() && effectiveModel == VISION_MODEL

        suspend fun runStream(modelOverride: String?): String? = HttpCalls.withRetry {
            var stop: String? = null
            val httpReq = buildChatRequest(token, request, attachmentIds, stream = true, modelOverride = modelOverride)
            HttpCalls.stream(http, httpReq, { resp ->
                if (resp.code == 401) invalidateToken()
                HttpCalls.errorFromResponse(resp, provider)
            }) { ev ->
                if (ev.data.trim() == "[DONE]") return@stream false
                val chunk = runCatching { HttpCalls.json.parseToJsonElement(ev.data).jsonObject }.getOrNull()
                    ?: return@stream false
                val choice = (chunk["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return@stream false
                OpenAiClient.mapFinish(HttpCalls.str(choice, "finish_reason"))?.let { stop = it }
                val delta = choice["delta"] as? JsonObject
                val text = HttpCalls.str(delta, "content").orEmpty()
                if (text.isNotEmpty()) {
                    onUpdate(StreamUpdate.Text(text))
                    true
                } else {
                    false
                }
            }
            if (stop == StopReasons.REFUSAL) throw AiErrors.refusal()
            onUpdate(StreamUpdate.Stop(stop))
            stop
        }

        return if (!canFallback) {
            runStream(null)
        } else {
            try {
                runStream(effectiveModel)
            } catch (e: AiException) {
                if (e.kind != AiException.Kind.FORBIDDEN && e.kind != AiException.Kind.BUDGET && e.kind != AiException.Kind.NOT_FOUND) {
                    throw e
                }
                try {
                    runStream(VISION_FALLBACK_MODEL)
                } catch (e2: AiException) {
                    if (e2.kind == AiException.Kind.FORBIDDEN || e2.kind == AiException.Kind.BUDGET || e2.kind == AiException.Kind.NOT_FOUND) {
                        throw AiException(
                            AiException.Kind.FORBIDDEN,
                            VISION_UNAVAILABLE_MESSAGE,
                            e2.httpCode,
                            e2,
                        )
                    }
                    throw e2
                }
            }
        }
    }

    override suspend fun complete(apiKey: String, request: ChatRequest): Completion {
        validate(apiKey, request)
        val token = ensureAccessToken(apiKey)
        val attachmentIds = uploadImages(token, request.images)
        val effectiveModel = modelForRequest(request.modelId, attachmentIds.isNotEmpty())
        val canFallback = attachmentIds.isNotEmpty() && effectiveModel == VISION_MODEL

        suspend fun runComplete(modelOverride: String?): Completion = HttpCalls.withRetry {
            val httpReq = buildChatRequest(token, request, attachmentIds, stream = false, modelOverride = modelOverride)
            val body = HttpCalls.plain(http, httpReq) { resp ->
                if (resp.code == 401) invalidateToken()
                HttpCalls.errorFromResponse(resp, provider)
            }
            val obj = runCatching { HttpCalls.json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: throw AiErrors.badResponse()
            val choice = (obj["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
                ?: throw AiErrors.badResponse("нет choices")
            val stop = OpenAiClient.mapFinish(HttpCalls.str(choice, "finish_reason"))
            if (stop == StopReasons.REFUSAL) throw AiErrors.refusal()
            val content = HttpCalls.str(choice["message"] as? JsonObject, "content").orEmpty()
            Completion(content, stop)
        }

        return if (!canFallback) {
            runComplete(null)
        } else {
            try {
                runComplete(effectiveModel)
            } catch (e: AiException) {
                if (e.kind != AiException.Kind.FORBIDDEN && e.kind != AiException.Kind.BUDGET && e.kind != AiException.Kind.NOT_FOUND) {
                    throw e
                }
                try {
                    runComplete(VISION_FALLBACK_MODEL)
                } catch (e2: AiException) {
                    if (e2.kind == AiException.Kind.FORBIDDEN || e2.kind == AiException.Kind.BUDGET || e2.kind == AiException.Kind.NOT_FOUND) {
                        throw AiException(
                            AiException.Kind.FORBIDDEN,
                            VISION_UNAVAILABLE_MESSAGE,
                            e2.httpCode,
                            e2,
                        )
                    }
                    throw e2
                }
            }
        }
    }

    override suspend fun checkKey(apiKey: String, modelId: String): KeyCheck = try {
        val models = listModels(apiKey)
        if (models.isEmpty() || modelId in models) KeyCheck.Ok else KeyCheck.ModelMissing(modelId)
    } catch (e: AiException) {
        KeyCheck.Failed(e.userMessage)
    }

    override suspend fun listModels(apiKey: String): List<String> {
        if (apiKey.isBlank()) throw AiErrors.noKey(provider)
        val token = ensureAccessToken(apiKey)
        return withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("$base/models")
                .header("Accept", "application/json")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            try {
                http.newCall(req).execute().use { resp ->
                    if (resp.code == 401) invalidateToken()
                    if (!resp.isSuccessful) throw HttpCalls.errorFromResponse(resp, provider)
                    val obj = HttpCalls.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    (obj["data"] as? JsonArray).orEmpty()
                        .mapNotNull { HttpCalls.str(it as? JsonObject, "id") }
                        .sorted()
                }
            } catch (e: IOException) {
                throw AiErrors.fromIo(e)
            }
        }
    }

    private fun invalidateToken() {
        cachedToken = ""
        expiresAtMs = 0L
    }

    private suspend fun ensureAccessToken(rawKey: String): String = tokenMutex.withLock {
        val clean = normalizeBasicKey(rawKey)
        if (clean.isEmpty()) throw AiErrors.noKey(provider)
        val now = clock()
        if (cachedToken.isNotEmpty() && cachedCreds == clean && now + 60_000L < expiresAtMs) {
            return@withLock cachedToken
        }

        withContext(Dispatchers.IO) {
            val formBody = "scope=$scope".toRequestBody(FORM_MEDIA)
            val req = Request.Builder()
                .url(oauthUrl)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .header("RqUID", UUID.randomUUID().toString())
                .header("Authorization", "Basic $clean")
                .post(formBody)
                .build()
            try {
                http.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw AiErrors.fromHttp(resp.code, null, body.take(200), p = provider)
                    }
                    val obj = runCatching { HttpCalls.json.parseToJsonElement(body).jsonObject }.getOrNull()
                        ?: throw AiErrors.badResponse("некорректный ответ OAuth GigaChat")
                    val token = obj["access_token"]?.jsonPrimitive?.content?.trim().orEmpty()
                    if (token.isEmpty()) throw AiErrors.badResponse("GigaChat не вернул access_token")
                    val exp = obj["expires_at"]?.jsonPrimitive?.longOrNull ?: (clock() + 25 * 60_000L)
                    cachedCreds = clean
                    cachedToken = token
                    expiresAtMs = exp
                    token
                }
            } catch (e: AiException) {
                throw e
            } catch (e: IOException) {
                throw AiErrors.fromIo(e)
            }
        }
    }

    private suspend fun uploadImages(token: String, images: List<ImagePart>): List<String> {
        if (images.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            images.mapIndexed { idx, img ->
                val ext = if ("png" in img.mediaType.lowercase()) "png" else "jpg"
                val fileBody = img.bytes.toRequestBody(img.mediaType.toMediaType())
                val multipart = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("file", "shot_$idx.$ext", fileBody)
                    .addFormDataPart("purpose", "general")
                    .build()
                val req = Request.Builder()
                    .url("$base/files")
                    .header("Accept", "application/json")
                    .header("Authorization", "Bearer $token")
                    .post(multipart)
                    .build()
                try {
                    http.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            throw AiErrors.fromHttp(resp.code, null, body.take(200), p = provider)
                        }
                        val obj = runCatching { HttpCalls.json.parseToJsonElement(body).jsonObject }.getOrNull()
                            ?: throw AiErrors.badResponse("некорректный ответ загрузки файла GigaChat")
                        val id = obj["id"]?.jsonPrimitive?.content?.trim().orEmpty()
                        if (id.isEmpty()) throw AiErrors.badResponse("GigaChat не вернул id изображения")
                        id
                    }
                } catch (e: AiException) {
                    throw e
                } catch (e: IOException) {
                    throw AiErrors.fromIo(e)
                }
            }
        }
    }

    private fun buildChatRequest(
        token: String,
        request: ChatRequest,
        attachmentIds: List<String>,
        stream: Boolean,
        modelOverride: String? = null,
    ): Request {
        val turns = Turns.normalize(request.turns)
        val payload = buildJsonObject {
            put("model", modelOverride ?: modelForRequest(request.modelId, attachmentIds.isNotEmpty()))
            put("messages", buildJsonArray {
                addJsonObject {
                    put("role", "system")
                    put("content", request.system)
                }
                turns.forEachIndexed { i, t ->
                    addJsonObject {
                        put("role", t.role.wire)
                        put("content", t.text)
                        if (i == turns.lastIndex && attachmentIds.isNotEmpty()) {
                            put("attachments", buildJsonArray {
                                attachmentIds.forEach { add(JsonPrimitive(it)) }
                            })
                        }
                    }
                }
            })
            put("max_tokens", request.maxTokens.coerceIn(128, 4096))
            if (stream) put("stream", true)
        }
        return Request.Builder()
            .url("$base/chat/completions")
            .header("Content-Type", "application/json")
            .header("Accept", if (stream) "text/event-stream" else "application/json")
            .header("Authorization", "Bearer $token")
            .post(payload.toString().toRequestBody(HttpCalls.JSON_MEDIA))
            .build()
    }

    private fun validate(apiKey: String, request: ChatRequest) {
        if (apiKey.isBlank()) throw AiErrors.noKey(provider)
        if (request.modelId.isBlank()) throw AiErrors.noModel()
    }

    companion object {
        const val DEFAULT_OAUTH_URL = "https://ngw.devices.sberbank.ru:9443/api/v2/oauth"
        const val DEFAULT_API_BASE_URL = "https://gigachat.devices.sberbank.ru/api/v1"
        const val DEFAULT_SCOPE = "GIGACHAT_API_PERS"
        const val STUDIO_URL = "https://developers.sber.ru/studio/"
        const val VISION_MODEL = "GigaChat-2-Pro"
        const val VISION_FALLBACK_MODEL = "GigaChat-2-Max"
        private const val VISION_UNAVAILABLE_MESSAGE =
            "Фото понимают только GigaChat 2 Pro и Max, а их бесплатный пакет токенов недоступен. Напиши задачу текстом или подключи другой ИИ в настройках."

        /** Текстовые модели GigaChat (Lite) не принимают изображения — фото автоматически уходят в Pro/Max. */
        internal fun supportsImages(model: String): Boolean {
            val m = model.trim().lowercase()
            return m.contains("pro") || m.contains("max")
        }

        internal fun modelForRequest(model: String, hasImages: Boolean): String =
            if (hasImages && !supportsImages(model)) VISION_MODEL else model.trim()
        private val FORM_MEDIA = "application/x-www-form-urlencoded".toMediaType()
        private val BASE64_TOKEN_RE = Regex("""[A-Za-z0-9+/=_-]{44,240}""")
        private val DECODED_PAIR_RE = Regex("""^[0-9a-fA-F-]{32,40}:[A-Za-z0-9_-]{24,80}$""")

        /**
         * Приводит введённый пользователем ключ GigaChat к чистому Base64 для заголовка `Authorization: Basic …`.
         * Поддерживает также сырую пару `client_id:client_secret` (автоматически кодирует в Base64).
         */
        internal fun normalizeBasicKey(raw: String): String {
            val clean = raw.trim()
                .trim('"', '\'', '`')
                .removePrefix("Basic ")
                .removePrefix("basic ")
                .trim()
            if (clean.isEmpty()) return ""
            if (DECODED_PAIR_RE.matches(clean)) {
                return java.util.Base64.getEncoder().encodeToString(clean.toByteArray(Charsets.UTF_8))
            }
            return clean.replace("\n", "").replace("\r", "").replace(" ", "")
        }

        /**
         * Строгий детектор ключа авторизации GigaChat (`Base64("<client_id>:<client_secret>")`) для
         * автоматического подхвата из буфера обмена при копировании в Sber Studio без ложных срабатываний.
         */
        fun extractStrictAuthKey(raw: String?): String? {
            if (raw.isNullOrBlank() || raw.length > 4096) return null
            val stripped = raw.trim().trim('"', '\'', '`').removePrefix("Basic ").removePrefix("basic ").trim()
            if (DECODED_PAIR_RE.matches(stripped)) {
                return java.util.Base64.getEncoder().encodeToString(stripped.toByteArray(Charsets.UTF_8))
            }
            for (m in BASE64_TOKEN_RE.findAll(stripped)) {
                val candidate = m.value.replace('-', '+').replace('_', '/')
                val padded = when (candidate.length % 4) {
                    2 -> "$candidate=="
                    3 -> "$candidate="
                    0 -> candidate
                    else -> continue
                }
                val decoded = runCatching {
                    String(java.util.Base64.getDecoder().decode(padded), Charsets.UTF_8)
                }.getOrNull() ?: continue
                if (DECODED_PAIR_RE.matches(decoded)) {
                    return padded
                }
            }
            return null
        }
    }
}
