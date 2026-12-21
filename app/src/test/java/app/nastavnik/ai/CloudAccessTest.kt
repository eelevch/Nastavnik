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

class CloudAccessTest {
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
    fun gatewayActiveOnlyInMassWithoutOwnAi() {
        assertTrue(CloudAccess.isGatewayActive("https://gw.example", isMass = true, hasOwnAi = false))
        assertFalse(CloudAccess.isGatewayActive("", isMass = true, hasOwnAi = false))
        assertFalse(CloudAccess.isGatewayActive("https://gw.example", isMass = false, hasOwnAi = false))
        assertFalse(CloudAccess.isGatewayActive("https://gw.example", isMass = true, hasOwnAi = true))
    }

    @Test
    fun registersDeviceOnceAndForwardsWithBearerToken() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"token":"nsk_test_token_123"}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"message":{"content":"Отличный шаг!"},"finish_reason":"stop"}]}""",
            ),
        )

        var stored = ""
        val backend = CloudAccess.GatewayBackend(
            http = OkHttpClient(),
            gatewayUrl = server.url("/").toString().trimEnd('/'),
            readToken = { stored },
            writeToken = { stored = it },
        )

        val comp = backend.complete(
            apiKey = "",
            request = ChatRequest(
                modelId = "ignored-model",
                system = "sys",
                turns = listOf(ChatTurn(Role.USER, "проверь")),
                maxTokens = 512,
            ),
        )

        assertEquals("nsk_test_token_123", stored)
        assertEquals("Отличный шаг!", comp.text)

        val regReq = server.takeRequest()
        assertEquals("/v1/device", regReq.path)
        assertEquals("POST", regReq.method)

        val chatReq = server.takeRequest()
        assertEquals("/v1/chat/completions", chatReq.path)
        assertEquals("Bearer nsk_test_token_123", chatReq.getHeader("Authorization"))
        assertTrue(chatReq.body.readUtf8().contains("nastavnik-auto"))
    }

    @Test
    fun mapsQuotaExceeded429ToRussianBudgetError() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(429).setBody(
                """{"error":{"type":"quota_exceeded","code":"quota_exceeded","message":"Дневной лимит бесплатных проверок ИИ исчерпан.","reset_at":"2026-12-16T00:00:00Z"}}""",
            ),
        )
        val backend = CloudAccess.GatewayBackend(
            http = OkHttpClient(),
            gatewayUrl = server.url("/").toString().trimEnd('/'),
            readToken = { "nsk_cached" },
            writeToken = {},
        )

        var caught: AiException? = null
        try {
            backend.complete(
                apiKey = "",
                request = ChatRequest(
                    modelId = CloudAccess.AUTO_MODEL,
                    system = "sys",
                    turns = listOf(ChatTurn(Role.USER, "тест")),
                    maxTokens = 256,
                ),
            )
        } catch (e: AiException) {
            caught = e
        }

        assertTrue(caught != null)
        assertEquals(AiException.Kind.BUDGET, caught!!.kind)
        assertEquals(429, caught.httpCode)
        assertTrue(caught.userMessage.contains("Дневной лимит"))
    }

    @Test
    fun resetsTokenAndReRegistersOnceOn401() = runTest {
        // 1. Old token rejected with 401
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"revoked"}}"""))
        // 2. Re-registration returns a fresh token
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"token":"nsk_fresh_token_456"}"""))
        // 3. Retried completion succeeds
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"message":{"content":"Снова на связи!"},"finish_reason":"stop"}]}""",
            ),
        )

        var stored = "nsk_revoked_old"
        val backend = CloudAccess.GatewayBackend(
            http = OkHttpClient(),
            gatewayUrl = server.url("/").toString().trimEnd('/'),
            readToken = { stored },
            writeToken = { stored = it },
        )

        val comp = backend.complete(
            apiKey = "",
            request = ChatRequest(
                modelId = CloudAccess.AUTO_MODEL,
                system = "sys",
                turns = listOf(ChatTurn(Role.USER, "привет")),
                maxTokens = 128,
            ),
        )
        assertEquals("Снова на связи!", comp.text)
        assertEquals("nsk_fresh_token_456", stored)
        assertEquals(3, server.requestCount)
        assertEquals("Bearer nsk_revoked_old", server.takeRequest().getHeader("Authorization"))
        assertEquals("/v1/device", server.takeRequest().path)
        assertEquals("Bearer nsk_fresh_token_456", server.takeRequest().getHeader("Authorization"))
    }
}
