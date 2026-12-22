package app.nastavnik.study

import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.json.*
import okio.Buffer

class NeuralSpeechTest {
    @Test fun fishRequestUsesSelectedVoiceAndOnlyProvidedText() {
        val text = "Что значит \"интеграл\"?\nОбъясни."
        val voices = NeuralSpeech.voices.map { it.first }
        assertEquals(listOf("de9a2c99fcee4dfbbaec90327eab36d8", "911cdc7841634850ba72d88f5ed8c576"), voices)
        for (voice in voices + "933563129e564b19a115bedd57b7406a") {
            val request = NeuralSpeech.request("test-key", text, voice, FishModel.S3_PRO)
            assertEquals("https://api.fish.audio/v1/tts", request.url.toString())
            assertEquals("POST", request.method)
            assertEquals("Bearer test-key", request.header("Authorization"))
            assertEquals("s3-pro", request.header("model"))
            val body = requireNotNull(request.body)
            assertEquals("json", body.contentType()?.subtype)
            val buffer = Buffer()
            body.writeTo(buffer)
            val json = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            assertEquals(text, json.getValue("text").jsonPrimitive.content)
            assertEquals(voice, json.getValue("reference_id").jsonPrimitive.content)
            assertEquals("mp3", json.getValue("format").jsonPrimitive.content)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidId() { NeuralSpeech.request("key", "Привет", "../id", FishModel.S3_PRO) }

    @Test fun modelSelectionSurvivesReloadAndIsSentWithCustomVoice() {
        val ids = setOf("s3-pro", "s3-pro-free", "s2.1-pro", "s2.1-pro-free", "s2-pro", "drama-3", "s1")
        assertEquals(ids, FishModel.entries.map { it.id }.toSet())
        val voice = "933563129e564b19a115bedd57b7406a"
        for (id in ids) {
            val request = NeuralSpeech.request("key", "Привет", voice, FishModel.fromId(id))
            assertEquals(id, request.header("model"))
            val buffer = Buffer()
            requireNotNull(request.body).writeTo(buffer)
            assertEquals(voice, Json.parseToJsonElement(buffer.readUtf8()).jsonObject.getValue("reference_id").jsonPrimitive.content)
        }
    }

    @Test fun missingOrUnknownModelUsesFreeTier() {
        assertEquals(FishModel.S3_PRO_FREE, FishModel.fromId(null))
        assertEquals(FishModel.S3_PRO_FREE, FishModel.fromId("retired"))
    }

    @Test fun retriesOnlyPaid402Once() = kotlinx.coroutines.runBlocking {
        for (selected in FishModel.entries) {
            for (status in listOf(401, 402, 429)) {
                val attempts = mutableListOf<FishModel>()
                val error = runCatching {
                    NeuralSpeech.withFreeFallback(selected) {
                        attempts += it
                        throw FishHttpError(status, it)
                    }
                }.exceptionOrNull()
                val retry = status == 402 && !selected.id.endsWith("-free")
                assertEquals(if (retry) listOf(selected, FishModel.S3_PRO_FREE) else listOf(selected), attempts)
                assertEquals(status, (error as FishHttpError).status)
            }
        }
    }

    @Test fun longTextIsNotTruncatedAndWordsStayTogether() {
        val text = ("Это предложение для чтения вслух. ").repeat(400).trim()
        val chunks = NeuralSpeech.chunks(text)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 2500 })
        assertEquals(text, chunks.joinToString(" ").replace(Regex(" +"), " "))
    }

    @Test fun acceptsMp3WithAndWithoutId3() {
        for (data in listOf("ID3".toByteArray() + ByteArray(10), byteArrayOf(-1, -5, 0, 0))) {
            assertArrayEquals(data, NeuralSpeech.audio(data))
        }
    }

    @Test(expected = IllegalStateException::class)
    fun missingAudioIsAnError() { NeuralSpeech.audio(byteArrayOf()) }

    @Test(expected = IllegalStateException::class)
    fun rejectsJson() { NeuralSpeech.audio("""{"error":"invalid"}""".toByteArray()) }
}
