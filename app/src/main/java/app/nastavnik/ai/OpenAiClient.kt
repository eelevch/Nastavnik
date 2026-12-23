package app.nastavnik.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Любой сервис с OpenAI-совместимым Chat Completions API: OpenAI, OpenRouter, агрегаторы,
 * локальные серверы. Адрес задаётся в настройках (например, https://openrouter.ai/api/v1).
 */
class OpenAiClient(
    private val http: OkHttpClient,
    baseUrl: String,
) : AiBackend {
    override val provider = AiProvider.OPENAI_COMPAT

    private val base = normalizeBaseUrl(baseUrl)

    override suspend fun stream(apiKey: String, request: ChatRequest, onUpdate: (StreamUpdate) -> Unit): String? {
        validate(apiKey, request)
        return HttpCalls.withRetry {
            var stop: String? = null
            HttpCalls.stream(http, post(apiKey, request, stream = true), { HttpCalls.errorFromResponse(it, provider) }) { ev ->
                if (ev.data.trim() == "[DONE]") return@stream false
                val chunk = runCatching { HttpCalls.json.parseToJsonElement(ev.data).jsonObject }.getOrNull()
                    ?: return@stream false
                // Некоторые сервисы присылают ошибку прямо в потоке.
                (chunk["error"] as? JsonObject)?.let { err ->
                    throw AiErrors.fromHttp(500, HttpCalls.str(err, "type") ?: HttpCalls.str(err, "code"), HttpCalls.str(err, "message"), p = provider)
                }
                val choice = (chunk["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return@stream false
                mapFinish(HttpCalls.str(choice, "finish_reason"))?.let { stop = it }
                val delta = choice["delta"] as? JsonObject
                val text = HttpCalls.str(delta, "content").orEmpty()
                val reasoning = HttpCalls.str(delta, "reasoning") ?: HttpCalls.str(delta, "reasoning_content")
                if (text.isEmpty() && !reasoning.isNullOrEmpty()) onUpdate(StreamUpdate.Thinking)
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
    }

    override suspend fun complete(apiKey: String, request: ChatRequest): Completion {
        validate(apiKey, request)
        return HttpCalls.withRetry {
            val body = HttpCalls.plain(http, post(apiKey, request, stream = false)) { HttpCalls.errorFromResponse(it, provider) }
            val obj = runCatching { HttpCalls.json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: throw AiErrors.badResponse()
            (obj["error"] as? JsonObject)?.let { err ->
                throw AiErrors.fromHttp(500, HttpCalls.str(err, "type"), HttpCalls.str(err, "message"), p = provider)
            }
            val choice = (obj["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: throw AiErrors.badResponse("нет choices")
            val stop = mapFinish(HttpCalls.str(choice, "finish_reason"))
            if (stop == StopReasons.REFUSAL) throw AiErrors.refusal()
            Completion(HttpCalls.str(choice["message"] as? JsonObject, "content").orEmpty(), stop)
        }
    }

    /** У OpenAI-совместимых сервисов проверяем ключ через список моделей. */
    override suspend fun checkKey(apiKey: String, modelId: String): KeyCheck = try {
        val models = listModels(apiKey)
        if (models.isEmpty() || modelId in models) KeyCheck.Ok else KeyCheck.ModelMissing(modelId)
    } catch (e: AiException) {
        KeyCheck.Failed(e.userMessage)
    }

    override suspend fun listModels(apiKey: String): List<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() && keyRequired) throw AiErrors.noKey(provider)
        var handle: kotlinx.coroutines.DisposableHandle? = null
        try {
            val b = Request.Builder().url("$base/models")
            if (apiKey.isNotBlank()) b.header("authorization", "Bearer $apiKey")
            val req = b.get().build()
            val call = http.newCall(req)
            handle = currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
            call.execute().use { resp ->
                if (!resp.isSuccessful) throw HttpCalls.errorFromResponse(resp, provider)
                val obj = runCatching { HttpCalls.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject }.getOrNull()
                    ?: throw AiErrors.badResponse()
                (obj["data"] as? JsonArray).orEmpty().mapNotNull { HttpCalls.str(it as? JsonObject, "id") }.sorted()
            }
        } catch (e: AiException) {
            throw e
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw AiErrors.fromIo(e)
        } catch (e: IllegalArgumentException) {
            throw AiErrors.badBaseUrl(base)
        } finally {
            handle?.dispose()
        }
    }

    /** Публичным облачным сервисам ключ нужен всегда; своему локальному прокси — как настроен. */
    private val keyRequired: Boolean
        get() = requiresApiKey(base)

    private fun validate(apiKey: String, request: ChatRequest) {
        if (apiKey.isBlank() && keyRequired) throw AiErrors.noKey(provider)
        if (request.modelId.isBlank()) throw AiErrors.noModel()
    }

    private fun post(apiKey: String, request: ChatRequest, stream: Boolean): Request {
        val url = "$base/chat/completions"
        val builder = try {
            Request.Builder().url(url).apply {
                if (apiKey.isNotBlank()) header("authorization", "Bearer $apiKey")
            }
        } catch (e: IllegalArgumentException) {
            throw AiErrors.badRequest("Некорректный адрес сервиса или символы в ключе API.")
        }
        return builder
            .header("content-type", "application/json")
            // OpenRouter показывает эти заголовки в статистике; другим сервисам они не мешают.
            .header("x-title", "Nastavnik")
            .post(streamingBody(request, stream))
            .build()
    }

    companion object {
        fun requiresApiKey(baseUrl: String): Boolean {
            val b = baseUrl.lowercase()
            return "api.openai.com" in b ||
                "openrouter.ai" in b ||
                "llm.api.cloud.yandex.net" in b ||
                "proxyapi.ru" in b ||
                "aitunnel.ru" in b ||
                "vsegpt.ru" in b
        }

        /** Убираем хвост «/chat/completions» и лишний «/», если адрес вставили целиком. */
        fun normalizeBaseUrl(url: String): String = url.trim()
            .removeSuffix("/")
            .removeSuffix("/chat/completions")
            .removeSuffix("/")
            .ifBlank { OpenAiCompatPresets.OPENAI }

        /**
         * Тело Chat Completions. Картинка — `image_url` с data-URL в последнем сообщении.
         * Лимит токенов не задаём: разные сервисы ждут разные поля (max_tokens / max_completion_tokens).
         */
        fun buildBody(request: ChatRequest, stream: Boolean): JsonObject {
            val turns = Turns.normalize(request.turns)
            return buildJsonObject {
                put("model", request.modelId.trim())
                put("messages", buildJsonArray {
                    if (request.system.isNotBlank()) {
                        addJsonObject {
                            put("role", "system")
                            put("content", request.system)
                        }
                    }
                    turns.forEachIndexed { i, t ->
                        addJsonObject {
                            put("role", t.role.wire)
                            if (i == turns.lastIndex && request.images.isNotEmpty()) {
                                put("content", buildJsonArray {
                                    addJsonObject {
                                        put("type", "text")
                                        put("text", t.text)
                                    }
                                    request.images.forEach { img ->
                                        addJsonObject {
                                            put("type", "image_url")
                                            putJsonObject("image_url") { put("url", "data:${img.mediaType};base64,${img.base64()}") }
                                        }
                                    }
                                })
                            } else {
                                put("content", t.text)
                            }
                        }
                    }
                })
                if (stream) put("stream", true)
                // Быстрый ответ у моделей с рассуждениями (GPT-5, o-серия) — низкое усилие.
                if (request.fast && reasoningModel(request.modelId)) put("reasoning_effort", "low")
            }
        }

        /** Потоковое тело Chat Completions без полной буферизации Base64 и JSON в RAM. */
        fun streamingBody(request: ChatRequest, stream: Boolean): StreamingJsonRequestBody {
            val turns = Turns.normalize(request.turns)
            return StreamingJsonRequestBody { w ->
                w.obj {
                    field("model", request.modelId.trim())
                    fieldArr("messages") {
                        if (request.system.isNotBlank()) {
                            obj {
                                field("role", "system")
                                field("content", request.system)
                            }
                        }
                        turns.forEachIndexed { i, t ->
                            obj {
                                field("role", t.role.wire)
                                if (i == turns.lastIndex && request.images.isNotEmpty()) {
                                    fieldArr("content") {
                                        obj {
                                            field("type", "text")
                                            field("text", t.text)
                                        }
                                        request.images.forEach { img ->
                                            obj {
                                                field("type", "image_url")
                                                fieldObj("image_url") {
                                                    fieldBase64("url", img.bytes, prefix = "data:${img.mediaType};base64,")
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    field("content", t.text)
                                }
                            }
                        }
                    }
                    if (stream) field("stream", true)
                    if (request.fast && reasoningModel(request.modelId)) field("reasoning_effort", "low")
                }
            }
        }

        internal fun reasoningModel(id: String): Boolean {
            val m = id.lowercase().substringAfterLast('/')
            return m.startsWith("gpt-5") || Regex("^o\\d").containsMatchIn(m)
        }

        internal fun mapFinish(reason: String?): String? = when (reason) {
            null -> null
            "length" -> StopReasons.MAX_TOKENS
            "content_filter" -> StopReasons.REFUSAL
            else -> StopReasons.END
        }
    }
}
