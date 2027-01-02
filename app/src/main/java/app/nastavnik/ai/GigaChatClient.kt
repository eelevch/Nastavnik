package app.nastavnik.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Клиент Сбер GigaChat API (работает в России напрямую без VPN).
 * Физическим лицам по Сбер ID (`scope=GIGACHAT_API_PERS`) предоставляется бесплатный годовой Freemium-лимит.
 *
 * Особенности протокола:
 * 1. Ключ авторизации (Base64) обменивается на временный OAuth `access_token` (до 30 минут) на `oauthUrl`;
 * 2. Изображения перед отправкой загружаются через `POST /files` (`purpose=general`), передаются в `attachments: [fileId]`
 *    и удаляются со Сбера сразу после ответа через `POST /files/{id}/delete`;
 * 3. Персональный ключ допускает 1 одновременный запрос — сериализуем обращения через общий [concurrencyGate].
 */
class GigaChatClient(
    private val http: OkHttpClient,
    private val oauthUrl: String = DEFAULT_OAUTH_URL,
    apiBaseUrl: String = DEFAULT_API_BASE_URL,
    private val scope: String = DEFAULT_SCOPE,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val wallClock: () -> Long = { System.currentTimeMillis() },
) : AiBackend {
    override val provider: AiProvider = AiProvider.GIGACHAT

    private val base = apiBaseUrl.trim().trimEnd('/')
    private val tokenMutex = Mutex()
    @Volatile private var cachedCreds: String = ""
    @Volatile private var cachedToken: String = ""
    @Volatile private var expiresAtMs: Long = 0L

    private val deleteHttp: OkHttpClient by lazy {
        http.newBuilder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    override suspend fun stream(apiKey: String, request: ChatRequest, onUpdate: (StreamUpdate) -> Unit): String? {
        validate(apiKey, request)
        return concurrencyGate.withPermit {
            var activeToken = ensureAccessToken(apiKey)
            val attachmentIds = if (request.images.isNotEmpty()) {
                withAuthRetry(apiKey) { tok ->
                    activeToken = tok
                    uploadImages(tok, request.images)
                }
            } else {
                emptyList()
            }
            val effectiveModel = modelForRequest(request.modelId, attachmentIds.isNotEmpty())
            val canFallback = attachmentIds.isNotEmpty() && effectiveModel == VISION_MODEL

            suspend fun runStream(modelOverride: String?): String? {
                var emittedAny = false
                return withAuthRetry(apiKey, allowRetry = { !emittedAny }) { tok ->
                    activeToken = tok
                    HttpCalls.withRetry {
                        var stop: String? = null
                        val httpReq = buildChatRequest(tok, request, attachmentIds, stream = true, modelOverride = modelOverride)
                        HttpCalls.stream(http, httpReq, ::errorFromGigaChatResponse) { ev ->
                            if (ev.data.trim() == "[DONE]") return@stream false
                            val chunk = runCatching { HttpCalls.json.parseToJsonElement(ev.data).jsonObject }.getOrNull()
                                ?: return@stream false
                            parseUsage(chunk)?.let { u ->
                                onUpdate(StreamUpdate.Tokens(u.input, u.output))
                            }
                            val choice = (chunk["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return@stream false
                            OpenAiClient.mapFinish(HttpCalls.str(choice, "finish_reason"))?.let { stop = it }
                            val delta = choice["delta"] as? JsonObject
                            val text = HttpCalls.str(delta, "content").orEmpty()
                            if (text.isNotEmpty()) {
                                emittedAny = true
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
                }
            }

            try {
                if (!canFallback) {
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
            } finally {
                if (attachmentIds.isNotEmpty()) {
                    deleteUploadedFiles(activeToken, attachmentIds)
                }
            }
        }
    }

    override suspend fun complete(apiKey: String, request: ChatRequest): Completion {
        validate(apiKey, request)
        return concurrencyGate.withPermit {
            var activeToken = ensureAccessToken(apiKey)
            val attachmentIds = if (request.images.isNotEmpty()) {
                withAuthRetry(apiKey) { tok ->
                    activeToken = tok
                    uploadImages(tok, request.images)
                }
            } else {
                emptyList()
            }
            val effectiveModel = modelForRequest(request.modelId, attachmentIds.isNotEmpty())
            val canFallback = attachmentIds.isNotEmpty() && effectiveModel == VISION_MODEL

            suspend fun runComplete(modelOverride: String?): Completion = withAuthRetry(apiKey) { tok ->
                activeToken = tok
                val usedModel = modelOverride ?: effectiveModel
                HttpCalls.withRetry {
                    val httpReq = buildChatRequest(tok, request, attachmentIds, stream = false, modelOverride = modelOverride)
                    val body = HttpCalls.plain(http, httpReq, ::errorFromGigaChatResponse)
                    val obj = runCatching { HttpCalls.json.parseToJsonElement(body).jsonObject }.getOrNull()
                        ?: throw AiErrors.badResponse()
                    val choice = (obj["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
                        ?: throw AiErrors.badResponse("нет choices")
                    val stop = OpenAiClient.mapFinish(HttpCalls.str(choice, "finish_reason"))
                    if (stop == StopReasons.REFUSAL) throw AiErrors.refusal()
                    val content = HttpCalls.str(choice["message"] as? JsonObject, "content").orEmpty()
                    val usage = parseUsage(obj)
                    Completion(text = content, stopReason = stop, usage = usage, model = usedModel)
                }
            }

            try {
                if (!canFallback) {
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
            } finally {
                if (attachmentIds.isNotEmpty()) {
                    deleteUploadedFiles(activeToken, attachmentIds)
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
        return concurrencyGate.withPermit {
            withAuthRetry(apiKey) { token ->
                withContext(Dispatchers.IO) {
                    val req = try {
                        Request.Builder()
                            .url("$base/models")
                            .header("Accept", "application/json")
                            .header("Authorization", "Bearer $token")
                            .get()
                            .build()
                    } catch (_: IllegalArgumentException) {
                        throw AiErrors.badRequest("Некорректные символы в токене GigaChat.")
                    }
                    val call = http.newCall(req)
                    val handle = currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
                    try {
                        call.execute().use { resp ->
                            if (!resp.isSuccessful) throw errorFromGigaChatResponse(resp)
                            val obj = runCatching { HttpCalls.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject }.getOrNull()
                                ?: throw AiErrors.badResponse()
                            (obj["data"] as? JsonArray).orEmpty()
                                .mapNotNull { HttpCalls.str(it as? JsonObject, "id") }
                                .sorted()
                        }
                    } catch (e: AiException) {
                        throw e
                    } catch (e: IOException) {
                        currentCoroutineContext().ensureActive()
                        throw AiErrors.fromIo(e)
                    } finally {
                        handle.dispose()
                    }
                }
            }
        }
    }

    private suspend fun <T> withAuthRetry(
        apiKey: String,
        allowRetry: () -> Boolean = { true },
        block: suspend (token: String) -> T,
    ): T {
        val token = ensureAccessToken(apiKey)
        return try {
            block(token)
        } catch (e: AiException) {
            if (e.kind == AiException.Kind.AUTH && e.httpCode == 401 && allowRetry()) {
                invalidateToken()
                val fresh = ensureAccessToken(apiKey)
                block(fresh)
            } else {
                throw e
            }
        }
    }

    private fun errorFromGigaChatResponse(resp: Response): AiException {
        if (resp.code == 429) {
            val raw = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
            if (!raw.lowercase().contains("quota_exceeded")) {
                return AiException(AiException.Kind.RATE_LIMIT, BUSY_429_MESSAGE, 429)
            }
            val retryAfter = resp.header("retry-after")?.toDoubleOrNull()?.toLong()
            return AiErrors.fromHttp(429, "quota_exceeded", raw.take(200).ifBlank { null }, retryAfter, provider)
        }
        return HttpCalls.errorFromResponse(resp, provider)
    }

    private fun parseUsage(obj: JsonObject): Usage? {
        val u = obj["usage"] as? JsonObject ?: return null
        val prompt = u["prompt_tokens"]?.jsonPrimitive?.intOrNull ?: return null
        val completion = u["completion_tokens"]?.jsonPrimitive?.intOrNull ?: return null
        return Usage(input = prompt, output = completion)
    }

    private suspend fun invalidateToken() = tokenMutex.withLock {
        cachedToken = ""
        expiresAtMs = 0L
    }

    private suspend fun ensureAccessToken(rawKey: String): String = tokenMutex.withLock {
        val clean = normalizeBasicKey(rawKey)
        if (clean.isEmpty()) throw AiErrors.noKey(provider)
        val now = clock()
        if (cachedToken.isNotEmpty() && cachedCreds == clean && now < expiresAtMs) {
            return@withLock cachedToken
        }

        withContext(Dispatchers.IO) {
            val formBody = "scope=$scope".toRequestBody(FORM_MEDIA)
            val req = try {
                Request.Builder()
                    .url(oauthUrl)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Accept", "application/json")
                    .header("RqUID", UUID.randomUUID().toString())
                    .header("Authorization", "Basic $clean")
                    .post(formBody)
                    .build()
            } catch (_: IllegalArgumentException) {
                throw AiErrors.badRequest("Ключ GigaChat содержит недопустимые символы.")
            }
            val call = http.newCall(req)
            val handle = currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
            try {
                call.execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        if (resp.code == 429) {
                            throw AiException(AiException.Kind.RATE_LIMIT, BUSY_429_MESSAGE, 429)
                        }
                        throw AiErrors.fromHttp(resp.code, null, body.take(200), p = provider)
                    }
                    val obj = runCatching { HttpCalls.json.parseToJsonElement(body).jsonObject }.getOrNull()
                        ?: throw AiErrors.badResponse("некорректный ответ OAuth GigaChat")
                    val token = obj["access_token"]?.jsonPrimitive?.content?.trim().orEmpty()
                    if (token.isEmpty()) throw AiErrors.badResponse("GigaChat не вернул access_token")
                    val receivedAt = clock()
                    val wallNow = wallClock()
                    val serverExp = obj["expires_at"]?.jsonPrimitive?.longOrNull
                    val serverTtl = when {
                        serverExp == null -> MAX_TOKEN_TTL_MS
                        serverExp > wallNow -> (serverExp - wallNow).coerceAtMost(MAX_TOKEN_TTL_MS)
                        serverExp > receivedAt -> (serverExp - receivedAt).coerceAtMost(MAX_TOKEN_TTL_MS)
                        else -> MAX_TOKEN_TTL_MS
                    }
                    val effectiveTtl = (minOf(serverTtl, MAX_TOKEN_TTL_MS) - TOKEN_SAFETY_MARGIN_MS).coerceAtLeast(0L)
                    cachedCreds = clean
                    cachedToken = token
                    expiresAtMs = receivedAt + effectiveTtl
                    token
                }
            } catch (e: AiException) {
                throw e
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                throw AiErrors.fromIo(e)
            } finally {
                handle.dispose()
            }
        }
    }

    private suspend fun uploadImages(token: String, images: List<ImagePart>): List<String> {
        if (images.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            val uploaded = ArrayList<String>(images.size)
            try {
                images.forEachIndexed { idx, img ->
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
                    val call = http.newCall(req)
                    val handle = currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
                    try {
                        call.execute().use { resp ->
                            if (!resp.isSuccessful) throw errorFromGigaChatResponse(resp)
                            val body = resp.body?.string().orEmpty()
                            val obj = runCatching { HttpCalls.json.parseToJsonElement(body).jsonObject }.getOrNull()
                                ?: throw AiErrors.badResponse("некорректный ответ загрузки файла GigaChat")
                            val id = obj["id"]?.jsonPrimitive?.content?.trim().orEmpty()
                            if (id.isEmpty()) throw AiErrors.badResponse("GigaChat не вернул id изображения")
                            uploaded += id
                        }
                    } catch (e: AiException) {
                        throw e
                    } catch (e: IOException) {
                        currentCoroutineContext().ensureActive()
                        throw AiErrors.fromIo(e)
                    } finally {
                        handle.dispose()
                    }
                }
                uploaded
            } catch (t: Throwable) {
                if (uploaded.isNotEmpty()) {
                    deleteUploadedFiles(token, uploaded)
                }
                throw t
            }
        }
    }

    /**
     * Best-effort удаление загруженных фото со Сбера после ответа модели,
     * чтобы снимки тетрадей школьников не хранились на сервере бессрочно.
     */
    private suspend fun deleteUploadedFiles(token: String, ids: List<String>) {
        if (token.isBlank() || ids.isEmpty()) return
        withContext(NonCancellable + Dispatchers.IO) {
            val emptyBody = ByteArray(0).toRequestBody(null)
            for (id in ids) {
                runCatching {
                    val req = Request.Builder()
                        .url("$base/files/$id/delete")
                        .header("Accept", "application/json")
                        .header("Authorization", "Bearer $token")
                        .post(emptyBody)
                        .build()
                    deleteHttp.newCall(req).execute().close()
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
        const val BUSY_429_MESSAGE = "ИИ сейчас занят другим запросом — повтори через несколько секунд"
        private const val MAX_TOKEN_TTL_MS = 25 * 60_000L
        private const val TOKEN_SAFETY_MARGIN_MS = 60_000L
        private const val VISION_UNAVAILABLE_MESSAGE =
            "Фото понимают только GigaChat 2 Pro и Max, а их бесплатный пакет токенов недоступен. Напиши задачу текстом или подключи другой ИИ в настройках."

        /** Персональный ключ GigaChat поддерживает 1 одновременный запрос. */
        private val concurrencyGate = Semaphore(1)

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
