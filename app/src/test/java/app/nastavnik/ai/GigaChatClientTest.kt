package app.nastavnik.ai

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GigaChatClientTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun exchangesOAuthCachesTokenAndUploadsImageAttachments() = runTest {
        val now = 1_700_000_000_000L
        // 1. OAuth response
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"access_token":"tok_abc123","expires_at":${now + 1_800_000L}}"""),
        )
        // 2. File upload response
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"id":"file-uuid-42","object":"file"}"""),
        )
        // 3. First chat completion
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"Посмотри на знак во 2-й строке."},"finish_reason":"stop"}]}"""),
        )
        // 4. Second chat completion (reuses cached OAuth token -> no second /oauth call!)
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"Верно!"},"finish_reason":"stop"}]}"""),
        )

        val client = GigaChatClient(
            http = OkHttpClient(),
            oauthUrl = server.url("/api/v2/oauth").toString(),
            apiBaseUrl = server.url("/api/v1").toString(),
            clock = { now },
        )

        val first = client.complete(
            apiKey = "Basic dGVzdF9rZXk=",
            request = ChatRequest(
                modelId = "GigaChat-2",
                system = "Ты наставник.",
                turns = listOf(ChatTurn(Role.USER, "Проверь моё решение", hadImage = true)),
                images = listOf(ImagePart(byteArrayOf(1, 2, 3, 4), "image/jpeg")),
                maxTokens = 512,
            ),
        )
        assertEquals("Посмотри на знак во 2-й строке.", first.text)

        val second = client.complete(
            apiKey = "dGVzdF9rZXk=",
            request = ChatRequest(
                modelId = "GigaChat-2",
                system = "Ты наставник.",
                turns = listOf(ChatTurn(Role.USER, "А теперь: x = 3")),
                maxTokens = 512,
            ),
        )
        assertEquals("Верно!", second.text)
        assertEquals(4, server.requestCount)

        val oauthReq = server.takeRequest()
        assertEquals("/api/v2/oauth", oauthReq.path)
        assertEquals("Basic dGVzdF9rZXk=", oauthReq.getHeader("Authorization"))
        assertTrue(!oauthReq.getHeader("RqUID").isNullOrBlank())
        assertEquals("scope=GIGACHAT_API_PERS", oauthReq.body.readUtf8())

        val uploadReq = server.takeRequest()
        assertEquals("/api/v1/files", uploadReq.path)
        assertEquals("Bearer tok_abc123", uploadReq.getHeader("Authorization"))

        val chat1 = server.takeRequest()
        assertEquals("/api/v1/chat/completions", chat1.path)
        val chat1Body = chat1.body.readUtf8()
        assertTrue("Expected attachments array in $chat1Body", "\"attachments\":[\"file-uuid-42\"]" in chat1Body)
        assertTrue("Expected image request to auto-route to GigaChat-2-Pro in $chat1Body", "\"model\":\"GigaChat-2-Pro\"" in chat1Body)

        val chat2 = server.takeRequest()
        assertEquals("/api/v1/chat/completions", chat2.path)
        val chat2Body = chat2.body.readUtf8()
        assertTrue("Expected text-only request to stay on GigaChat-2 in $chat2Body", "\"model\":\"GigaChat-2\"" in chat2Body)
        assertFalse("Text-only request must not use Pro: $chat2Body", "\"model\":\"GigaChat-2-Pro\"" in chat2Body)
    }

    @Test
    fun routesVisionModelsCorrectly() {
        assertFalse(GigaChatClient.supportsImages("GigaChat-2"))
        assertTrue(GigaChatClient.supportsImages("GigaChat-2-Pro"))
        assertTrue(GigaChatClient.supportsImages("GigaChat-2-Max"))
        assertEquals("GigaChat-2-Pro", GigaChatClient.modelForRequest("GigaChat-2", hasImages = true))
        assertEquals("GigaChat-2", GigaChatClient.modelForRequest("GigaChat-2", hasImages = false))
        assertEquals("GigaChat-2-Max", GigaChatClient.modelForRequest("GigaChat-2-Max", hasImages = true))
    }

    @Test
    fun fallsBackFromProToMaxWhenProQuotaUnavailable() = runTest {
        val now = 1_700_000_000_000L
        // 1. OAuth 200
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"access_token":"tok_abc123","expires_at":${now + 1_800_000L}}"""),
        )
        // 2. File upload 200
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"id":"file-uuid-99","object":"file"}"""),
        )
        // 3. Pro chat returns 402 (maps to FORBIDDEN -> triggers single fallback to Max)
        server.enqueue(
            MockResponse()
                .setResponseCode(402)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"message":"insufficient credits"}"""),
        )
        // 4. Max fallback returns 200
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"Вижу задачу на фото!"},"finish_reason":"stop"}]}"""),
        )

        val client = GigaChatClient(
            http = OkHttpClient(),
            oauthUrl = server.url("/api/v2/oauth").toString(),
            apiBaseUrl = server.url("/api/v1").toString(),
            clock = { now },
        )

        val res = client.complete(
            apiKey = "dGVzdF9rZXk=",
            request = ChatRequest(
                modelId = "GigaChat-2",
                system = "Ты наставник.",
                turns = listOf(ChatTurn(Role.USER, "Проверь фото", hadImage = true)),
                images = listOf(ImagePart(byteArrayOf(9, 8, 7), "image/jpeg")),
                maxTokens = 256,
            ),
        )
        assertEquals("Вижу задачу на фото!", res.text)
        assertEquals(4, server.requestCount)

        server.takeRequest() // oauth
        server.takeRequest() // upload
        val proReq = server.takeRequest()
        assertTrue("First vision attempt must use Pro", "\"model\":\"GigaChat-2-Pro\"" in proReq.body.readUtf8())
        val maxReq = server.takeRequest()
        val maxBody = maxReq.body.readUtf8()
        assertTrue("Fallback attempt must use Max: $maxBody", "\"model\":\"GigaChat-2-Max\"" in maxBody)
        assertTrue("Fallback must reuse uploaded attachment: $maxBody", "\"attachments\":[\"file-uuid-99\"]" in maxBody)
    }

    @Test
    fun strictAuthKeyDetectorRecognizesSberStudioKeysWithoutFalsePositives() {
        val pair = "0195a1b2-c3d4-7e8f-9a0b-1c2d3e4f5a6b:fedcba98-7654-3210-fedc-ba9876543210"
        val b64 = java.util.Base64.getEncoder().encodeToString(pair.toByteArray(Charsets.UTF_8))

        assertEquals(b64, GigaChatClient.extractStrictAuthKey(b64))
        assertEquals(b64, GigaChatClient.extractStrictAuthKey("  Basic $b64 \n"))
        assertEquals(b64, GigaChatClient.extractStrictAuthKey("Authorization: Basic $b64"))
        assertEquals(b64, GigaChatClient.extractStrictAuthKey("""{"authorization_key":"$b64","client_id":"0195a1b2-c3d4-7e8f-9a0b-1c2d3e4f5a6b"}"""))
        assertEquals(b64, GigaChatClient.extractStrictAuthKey(pair))
        assertEquals(b64, GigaChatClient.normalizeBasicKey(pair))

        // Must NOT trigger on unrelated clipboard text, URLs, passwords, or non-UUID Base64
        assertEquals(null, GigaChatClient.extractStrictAuthKey(""))
        assertEquals(null, GigaChatClient.extractStrictAuthKey("https://developers.sber.ru/studio/projects"))
        assertEquals(null, GigaChatClient.extractStrictAuthKey("Просто обычный русский текст в буфере обмена"))
        val randomB64 = java.util.Base64.getEncoder().encodeToString(
            "just-some-random-long-string-without-valid-uuid-pair-inside".toByteArray(Charsets.UTF_8),
        )
        assertEquals(null, GigaChatClient.extractStrictAuthKey(randomB64))
    }
}
