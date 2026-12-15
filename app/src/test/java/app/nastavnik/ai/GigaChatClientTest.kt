package app.nastavnik.ai

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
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

        val chat2 = server.takeRequest()
        assertEquals("/api/v1/chat/completions", chat2.path)
    }
}
