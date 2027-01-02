package app.nastavnik.study

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal enum class FishModel(val id: String, val label: String) {
    S3_PRO("s3-pro", "S3 Pro"),
    S3_PRO_FREE("s3-pro-free", "S3 Pro Free"),
    S21_PRO("s2.1-pro", "S2.1 Pro"),
    S21_PRO_FREE("s2.1-pro-free", "S2.1 Pro Free"),
    S2_PRO("s2-pro", "S2 Pro"),
    DRAMA_3("drama-3", "Drama 3"),
    S1("s1", "S1");

    companion object {
        fun fromId(id: String?): FishModel = entries.firstOrNull { it.id == id } ?: S3_PRO_FREE
    }
}

internal class FishHttpError(val status: Int, model: FishModel) : IllegalStateException(
    "Fish Audio · ${model.label} (HTTP $status). " + when (status) {
        400, 404, 422 -> "Проверь ID голоса и доступность модели."
        401, 403 -> "Проверь API-ключ и права доступа."
        402 -> "Проверь баланс API и лимит расходов ключа в Fish Audio."
        429 -> "Достигнут лимит запросов. Попробуй позже."
        else -> "Сервис не смог обработать запрос."
    }
)

internal object NeuralSpeech {
    suspend fun withFreeFallback(
        selected: FishModel,
        fetch: suspend (FishModel) -> ByteArray,
    ): Pair<FishModel, ByteArray> {
        return try {
            selected to fetch(selected)
        } catch (error: FishHttpError) {
            val free = FishModel.S3_PRO_FREE
            if (error.status != 402 || selected == free || selected == FishModel.S21_PRO_FREE) throw error
            free to fetch(free)
        }
    }

    fun failureMessage(error: Exception, model: FishModel): String {
        if (error is FishHttpError) return error.message.orEmpty()
        val reason = when (error) {
            is java.net.UnknownHostException -> "Не удалось найти api.fish.audio. Проверь сеть и DNS."
            is javax.net.ssl.SSLException -> "Не удалось установить защищённое соединение с api.fish.audio."
            is java.io.InterruptedIOException -> "Истекло время ожидания ответа."
            is IOException -> "Ошибка соединения с api.fish.audio. Проверь доступ к сети."
            is IllegalArgumentException -> "Проверь формат ключа и ID голоса."
            is IllegalStateException -> "Сервис не вернул аудио в формате MP3."
            else -> "Не удалось получить озвучку."
        }
        return "Fish Audio · ${model.label}. $reason"
    }


    const val DEFAULT_VOICE = "de9a2c99fcee4dfbbaec90327eab36d8"
    val voices = listOf(
        DEFAULT_VOICE to "Голос 1 · de9a2c99",
        "911cdc7841634850ba72d88f5ed8c576" to "Голос 2 · 911cdc78",
    )
    private val http = OkHttpClient.Builder().readTimeout(90, TimeUnit.SECONDS).callTimeout(90, TimeUnit.SECONDS).build()
    fun chunks(text: String, maxChunkLen: Int = 2500): List<String> {
        val cap = maxChunkLen.coerceAtLeast(200)
        val minSentencePos = (cap * 2) / 5
        val result = mutableListOf<String>()
        var remaining = text.trim()
        while (remaining.isNotEmpty()) {
            val limit = minOf(cap, remaining.length)
            val boundary = if (limit == remaining.length) limit else
                (remaining.lastIndexOfAny(charArrayOf('.', '!', '?', '\n'), limit - 1)
                    .takeIf { it >= minSentencePos }?.plus(1)
                    ?: remaining.lastIndexOf(' ', limit - 1).takeIf { it > 0 } ?: limit)
            result += remaining.take(boundary)
            remaining = remaining.drop(boundary).trimStart()
        }
        return result
    }

    fun validVoiceId(id: String) = id.matches(Regex("[a-fA-F0-9]{32}"))

    fun request(key: String, text: String, voice: String, model: FishModel): Request {
        require(validVoiceId(voice)) { "Неверный ID голоса Fish Audio" }
        val body = buildJsonObject {
            put("text", text)
            put("reference_id", voice)
            put("format", "mp3")
        }
        return Request.Builder().url("https://api.fish.audio/v1/tts")
            .header("Authorization", "Bearer $key")
            .header("model", model.id)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
    }

    fun audio(bytes: ByteArray): ByteArray {
        val id3 = bytes.size >= 10 && String(bytes, 0, 3, Charsets.US_ASCII) == "ID3"
        val frame = bytes.size >= 4 && bytes[0] == 0xff.toByte() && (bytes[1].toInt() and 0xe0) == 0xe0
        check(id3 || frame) { "Fish Audio не вернул MP3" }
        return bytes
    }

    suspend fun generate(key: String, text: String, voice: String, model: FishModel, client: OkHttpClient? = null): ByteArray =
        suspendCancellableCoroutine { continuation ->
            val effectiveHttp = if (client != null) {
                client.newBuilder().readTimeout(90, TimeUnit.SECONDS).callTimeout(90, TimeUnit.SECONDS).build()
            } else {
                http
            }
            val call = effectiveHttp.newCall(request(key, text, voice, model))
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) { if (continuation.isActive) continuation.resumeWithException(e) }
                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        val result = runCatching {
                            if (!it.isSuccessful) throw FishHttpError(it.code, model)
                            audio(it.body?.bytes() ?: error("Пустой ответ озвучки"))
                        }
                        if (continuation.isActive) result.fold(continuation::resume, continuation::resumeWithException)
                    }
                }
            })
        }
}
