package app.nastavnik.ai

import kotlinx.serialization.json.Json
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import kotlin.random.Random

class StreamingJsonRequestBodyTest {
    private val json = Json

    private fun readBody(body: StreamingJsonRequestBody): String {
        val buf = Buffer()
        body.writeTo(buf)
        return buf.readUtf8()
    }

    private fun sampleImages(): List<ImagePart> {
        val rnd = Random(2026)
        return listOf(
            ImagePart(ByteArray(0), "image/png"),
            ImagePart(rnd.nextBytes(3071), "image/jpeg"),
            ImagePart(rnd.nextBytes(3072), "image/webp"),
            ImagePart(rnd.nextBytes(3073), "image/jpeg"),
            ImagePart(rnd.nextBytes(65_537), "image/png"),
        )
    }

    private fun trickyText(): String =
        "Проверь формулу: \$\\frac{a}{b}\$ и \"цитату\" \\ обратный слэш\nновая строка\r\tтаб\b\u000C\u0001 — кириллица Ёё!"

    @Test
    fun claudeStreamingMatchesBuildExactly() {
        val images = sampleImages()
        val turns = listOf(
            ChatTurn(Role.USER, trickyText(), hadImage = true),
            ChatTurn(Role.ASSISTANT, "Понял \"контекст\" \\ шаг 1\nшаг 2"),
            ChatTurn(Role.USER, "Разбери выделение на доске: ${trickyText()}"),
        )
        val reqCached = MessageRequest(
            model = ClaudeModel.SONNET.id,
            system = "Системный промт: ${trickyText()}",
            turns = turns,
            images = images,
            maxTokens = 2048,
            stream = true,
            effort = "medium",
            compat = false,
            fast = true,
            promptCache = true,
        )
        val bodyCached = RequestBuilder.streamingBody(reqCached)
        assertFalse(bodyCached.isOneShot())
        assertEquals(RequestBuilder.build(reqCached), json.parseToJsonElement(readBody(bodyCached)))
        // Повторная запись при ретрае даёт идентичный результат
        assertEquals(RequestBuilder.build(reqCached), json.parseToJsonElement(readBody(bodyCached)))

        val reqCompat = reqCached.copy(compat = true, promptCache = false, stream = false, fast = false)
        assertEquals(
            RequestBuilder.build(reqCompat),
            json.parseToJsonElement(readBody(RequestBuilder.streamingBody(reqCompat))),
        )
    }

    @Test
    fun openAiStreamingMatchesBuildBodyExactly() {
        val req = ChatRequest(
            modelId = "gpt-5-mini",
            system = "Учитель математики:\n${trickyText()}",
            turns = listOf(
                ChatTurn(Role.USER, "Первое сообщение", hadImage = true),
                ChatTurn(Role.ASSISTANT, "Ответ с \\LaTeX и \"кавычками\""),
                ChatTurn(Role.USER, trickyText()),
            ),
            images = sampleImages(),
            maxTokens = 4096,
            fast = true,
        )
        for (stream in listOf(false, true)) {
            val streaming = OpenAiClient.streamingBody(req, stream)
            assertFalse(streaming.isOneShot())
            assertEquals(
                OpenAiClient.buildBody(req, stream),
                json.parseToJsonElement(readBody(streaming)),
            )
        }
    }

    @Test
    fun geminiStreamingMatchesBuildBodyExactly() {
        val reqPro = ChatRequest(
            modelId = "gemini-2.5-pro",
            system = "Инструкция Gemini:\t${trickyText()}",
            turns = listOf(
                ChatTurn(Role.USER, trickyText()),
                ChatTurn(Role.ASSISTANT, "Промежуточный ответ"),
                ChatTurn(Role.USER, "Проверь все 5 изображений"),
            ),
            images = sampleImages(),
            maxTokens = 1024,
            fast = true,
            jsonOutput = true,
        )
        val streamingPro = GeminiClient.streamingBody(reqPro)
        assertFalse(streamingPro.isOneShot())
        assertEquals(
            GeminiClient.buildBody(reqPro),
            json.parseToJsonElement(readBody(streamingPro)),
        )

        val reqFlash = reqPro.copy(modelId = "gemini-2.5-flash", jsonOutput = false, system = "")
        assertEquals(
            GeminiClient.buildBody(reqFlash),
            json.parseToJsonElement(readBody(GeminiClient.streamingBody(reqFlash))),
        )
    }
}
