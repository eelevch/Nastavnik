package app.nastavnik.ai

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Автоматический доступ массовой редакции к ИИ через шлюз `:gateway` без пользовательского API-ключа.
 * Активен только когда задан `GATEWAY_URL` при сборке и пользователь не настроил свой ключ/прокси.
 */
object CloudAccess {
    const val AUTO_MODEL = "nastavnik-auto"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }

    fun isGatewayActive(gatewayUrl: String, isMass: Boolean, hasOwnAi: Boolean): Boolean =
        isMass && gatewayUrl.isNotBlank() && !hasOwnAi

    /**
     * Получает сохранённый токен устройства или регистрирует устройство на шлюзе (`POST /v1/device`).
     */
    suspend fun ensureToken(
        http: OkHttpClient,
        gatewayUrl: String,
        readToken: () -> String,
        writeToken: (String) -> Unit,
    ): String {
        val existing = readToken().trim()
        if (existing.isNotEmpty()) return existing

        val url = "${gatewayUrl.trimEnd('/')}/v1/device"
        return withContext(Dispatchers.IO) {
            try {
                val req = try {
                    Request.Builder()
                        .url(url)
                        .post("{}".toRequestBody(JSON_MEDIA))
                        .build()
                } catch (_: IllegalArgumentException) {
                    throw AiErrors.badBaseUrl(gatewayUrl)
                }
                http.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw AiErrors.fromHttp(resp.code, null, body.take(200), p = AiProvider.OPENAI_COMPAT)
                    }
                    val obj = json.parseToJsonElement(body).jsonObject
                    val token = obj["token"]?.jsonPrimitive?.content?.trim().orEmpty()
                    if (token.isEmpty()) throw AiErrors.badResponse("шлюз не выдал токен устройства")
                    writeToken(token)
                    token
                }
            } catch (e: AiException) {
                throw e
            } catch (e: IOException) {
                throw AiErrors.fromIo(e)
            } catch (e: Exception) {
                throw AiErrors.badResponse(e.message)
            }
        }
    }

    /**
     * Обёртка над [OpenAiClient], работающая через шлюз `:gateway`:
     * лениво регистрирует устройство (сохраняет токен в KeyStoreVault) и маршрутизирует запросы на `nastavnik-auto`.
     */
    class GatewayBackend(
        private val http: OkHttpClient,
        private val gatewayUrl: String,
        private val readToken: () -> String,
        private val writeToken: (String) -> Unit,
    ) : AiBackend {
        override val provider: AiProvider = AiProvider.OPENAI_COMPAT
        private val mutex = Mutex()
        private val delegate = OpenAiClient(http, "${gatewayUrl.trimEnd('/')}/v1")

        private suspend fun token(): String = mutex.withLock {
            ensureToken(http, gatewayUrl, readToken, writeToken)
        }

        private suspend fun <T> withTokenRetry(
            allowRetry: () -> Boolean = { true },
            block: suspend (token: String) -> T,
        ): T {
            val tok = token()
            return try {
                block(tok)
            } catch (e: AiException) {
                if (e.kind == AiException.Kind.AUTH && e.httpCode == 401 && allowRetry()) {
                    val fresh = mutex.withLock {
                        writeToken("")
                        ensureToken(http, gatewayUrl, readToken, writeToken)
                    }
                    block(fresh)
                } else {
                    throw e
                }
            }
        }

        override suspend fun stream(apiKey: String, request: ChatRequest, onUpdate: (StreamUpdate) -> Unit): String? {
            var emittedAny = false
            return withTokenRetry(allowRetry = { !emittedAny }) { tok ->
                delegate.stream(tok, request.copy(modelId = AUTO_MODEL)) { u ->
                    if (u is StreamUpdate.Text && u.delta.isNotEmpty()) emittedAny = true
                    onUpdate(u)
                }
            }
        }

        override suspend fun complete(apiKey: String, request: ChatRequest): Completion =
            withTokenRetry { tok ->
                delegate.complete(tok, request.copy(modelId = AUTO_MODEL))
            }

        override suspend fun checkKey(apiKey: String, modelId: String): KeyCheck = try {
            withTokenRetry { tok ->
                delegate.checkKey(tok, AUTO_MODEL)
            }
        } catch (e: AiException) {
            KeyCheck.Failed(e.userMessage)
        } catch (e: Exception) {
            KeyCheck.Failed(e.message ?: "Шлюз временно недоступен.")
        }

        override suspend fun listModels(apiKey: String): List<String> =
            withTokenRetry { tok ->
                delegate.listModels(tok)
            }
    }
}
