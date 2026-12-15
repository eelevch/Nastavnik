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
            val req = Request.Builder()
                .url(url)
                .post("{}".toRequestBody(JSON_MEDIA))
                .build()
            try {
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

        override suspend fun stream(apiKey: String, request: ChatRequest, onUpdate: (StreamUpdate) -> Unit): String? =
            delegate.stream(token(), request.copy(modelId = AUTO_MODEL), onUpdate)

        override suspend fun complete(apiKey: String, request: ChatRequest): Completion =
            delegate.complete(token(), request.copy(modelId = AUTO_MODEL))

        override suspend fun checkKey(apiKey: String, modelId: String): KeyCheck =
            delegate.checkKey(token(), AUTO_MODEL)

        override suspend fun listModels(apiKey: String): List<String> =
            delegate.listModels(token())
    }
}
