package app.nastavnik.gateway

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList

class GatewayServerTest {
    private lateinit var upstream: MockWebServer
    private lateinit var dbFile: File
    private lateinit var store: QuotaStore
    private lateinit var server: GatewayServer
    private val logs = CopyOnWriteArrayList<String>()
    private var nowInstant: Instant = Instant.parse("2026-12-15T10:00:00Z")
    private val client = OkHttpClient()
    private val jsonMedia = "application/json".toMediaType()

    @Before
    fun setUp() {
        upstream = MockWebServer()
        upstream.start()
        dbFile = File.createTempFile("gw-test-", ".db")
        store = QuotaStore(dbFile.absolutePath, clock = { nowInstant })
        val cfg = GatewayConfig(
            host = "127.0.0.1",
            port = 0,
            dbPath = dbFile.absolutePath,
            upstreamBaseUrl = upstream.url("/v1").toString().trimEnd('/'),
            upstreamApiKey = "secret-upstream-key",
            visionModel = "test-vision-model",
            textModel = "test-text-model",
            freePhotoPerDay = 1,
            freeTextPerDay = 2,
            maxTokensCap = 1024,
        )
        server = GatewayServer(cfg, store, onLog = { logs += it })
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
        store.close()
        upstream.shutdown()
        dbFile.delete()
        File(dbFile.absolutePath + "-wal").delete()
        File(dbFile.absolutePath + "-shm").delete()
    }

    private fun url(path: String) = "http://127.0.0.1:${server.boundPort}$path"

    private fun register(): String {
        val req = Request.Builder().url(url("/v1/device")).post("{}".toRequestBody(jsonMedia)).build()
        client.newCall(req).execute().use { resp ->
            assertEquals(200, resp.code)
            val body = Json.parseToJsonElement(resp.body!!.string()).jsonObject
            return body["token"]!!.jsonPrimitive.content
        }
    }

    @Test
    fun healthAndModelsWork() {
        client.newCall(Request.Builder().url(url("/healthz")).get().build()).execute().use {
            assertEquals(200, it.code)
            assertTrue(it.body!!.string().contains("ok"))
        }
        client.newCall(Request.Builder().url(url("/v1/models")).get().build()).execute().use {
            assertEquals(200, it.code)
            assertTrue(it.body!!.string().contains(GatewayServer.AUTO_MODEL))
        }
    }

    @Test
    fun rejectsMissingOrInvalidToken() {
        val req = Request.Builder()
            .url(url("/v1/chat/completions"))
            .header("Authorization", "Bearer invalid_token")
            .post("""{"model":"nastavnik-auto","messages":[{"role":"user","content":"hi"}]}""".toRequestBody(jsonMedia))
            .build()
        client.newCall(req).execute().use { assertEquals(401, it.code) }
    }

    @Test
    fun routesByImagesCapsTokensEnforcesQuotaAndResetsNextDay() {
        val token = register()
        val secretPrompt = "SUPER_SECRET_HOMEWORK_CONTENT_12345"

        // 1. Текстовый запрос -> маршрутизируется на test-text-model, max_tokens урезается до 1024
        upstream.enqueue(MockResponse().setResponseCode(200).setBody("""{"choices":[{"message":{"content":"ok"}}]}"""))
        val textReq = """{"model":"nastavnik-auto","max_tokens":9999,"messages":[{"role":"user","content":"$secretPrompt"}]}"""
        client.newCall(
            Request.Builder().url(url("/v1/chat/completions")).header("Authorization", "Bearer $token")
                .post(textReq.toRequestBody(jsonMedia)).build(),
        ).execute().use { assertEquals(200, it.code) }

        val recordedText = upstream.takeRequest()
        assertEquals("Bearer secret-upstream-key", recordedText.getHeader("Authorization"))
        val forwardedTextJson = Json.parseToJsonElement(recordedText.body.readUtf8()).jsonObject
        assertEquals("test-text-model", forwardedTextJson["model"]!!.jsonPrimitive.content)
        assertEquals(1024, forwardedTextJson["max_tokens"]!!.jsonPrimitive.content.toInt())

        // 2. Фото-запрос -> маршрутизируется на test-vision-model
        upstream.enqueue(MockResponse().setResponseCode(200).setBody("""{"choices":[{"message":{"content":"vision ok"}}]}"""))
        val imgReq = """{"model":"nastavnik-auto","messages":[{"role":"user","content":[{"type":"image_url","image_url":{"url":"data:image/jpeg;base64,AA=="}},{"type":"text","text":"проверь"}]}]}"""
        client.newCall(
            Request.Builder().url(url("/v1/chat/completions")).header("Authorization", "Bearer $token")
                .post(imgReq.toRequestBody(jsonMedia)).build(),
        ).execute().use { assertEquals(200, it.code) }

        val recordedImg = upstream.takeRequest()
        val forwardedImgJson = Json.parseToJsonElement(recordedImg.body.readUtf8()).jsonObject
        assertEquals("test-vision-model", forwardedImgJson["model"]!!.jsonPrimitive.content)

        // 3. Второй фото-запрос в те же сутки -> 429 quota_exceeded + reset_at
        client.newCall(
            Request.Builder().url(url("/v1/chat/completions")).header("Authorization", "Bearer $token")
                .post(imgReq.toRequestBody(jsonMedia)).build(),
        ).execute().use { resp ->
            assertEquals(429, resp.code)
            val errObj = Json.parseToJsonElement(resp.body!!.string()).jsonObject["error"]!!.jsonObject
            assertEquals("quota_exceeded", errObj["code"]!!.jsonPrimitive.content)
            assertEquals("2026-12-16T00:00:00Z", errObj["reset_at"]!!.jsonPrimitive.content)
        }

        // 4. На следующий UTC-день квота сбрасывается
        nowInstant = Instant.parse("2026-12-16T01:00:00Z")
        upstream.enqueue(MockResponse().setResponseCode(200).setBody("""{"choices":[{"message":{"content":"fresh day"}}]}"""))
        client.newCall(
            Request.Builder().url(url("/v1/chat/completions")).header("Authorization", "Bearer $token")
                .post(imgReq.toRequestBody(jsonMedia)).build(),
        ).execute().use { assertEquals(200, it.code) }

        // 5. Проверка приватности логов: ни текста сообщений, ни токенов в логах быть не должно
        val allLogs = logs.joinToString("\n")
        assertFalse("Prompt content leaked to logs!", allLogs.contains(secretPrompt))
        assertFalse("Raw token leaked to logs!", allLogs.contains(token))
        assertFalse("Upstream key leaked to logs!", allLogs.contains("secret-upstream-key"))
    }

    @Test
    fun streamsSsePassthrough() {
        val token = register()
        val ssePayload = "data: {\"choices\":[{\"delta\":{\"content\":\"Привет\"}}]}\n\ndata: [DONE]\n\n"
        upstream.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(ssePayload),
        )
        val reqBody = """{"model":"nastavnik-auto","stream":true,"messages":[{"role":"user","content":"тест"}]}"""
        client.newCall(
            Request.Builder().url(url("/v1/chat/completions")).header("Authorization", "Bearer $token")
                .post(reqBody.toRequestBody(jsonMedia)).build(),
        ).execute().use { resp ->
            assertEquals(200, resp.code)
            assertTrue(resp.header("Content-Type").orEmpty().contains("text/event-stream"))
            val body = resp.body!!.string()
            assertTrue(body.contains("Привет"))
            assertTrue(body.contains("[DONE]"))
        }
    }

    @Test
    fun spoofedXForwardedForCannotBypassDeviceRateLimit() {
        val limitedFile = File.createTempFile("gw-rl-", ".db")
        val limitedStore = QuotaStore(limitedFile.absolutePath, clock = { nowInstant })
        val cfg = GatewayConfig(
            host = "127.0.0.1",
            port = 0,
            dbPath = limitedFile.absolutePath,
            upstreamBaseUrl = upstream.url("/v1").toString().trimEnd('/'),
            deviceRegPerIpHour = 2,
            trustedProxies = emptySet(),
        )
        val srv = GatewayServer(cfg, limitedStore, onLog = {})
        srv.start()
        try {
            val baseUrl = "http://127.0.0.1:${srv.boundPort}/v1/device"
            repeat(2) { i ->
                val req = Request.Builder().url(baseUrl)
                    .header("X-Forwarded-For", "198.51.100.$i")
                    .post("{}".toRequestBody(jsonMedia))
                    .build()
                client.newCall(req).execute().use { assertEquals(200, it.code) }
            }
            val third = Request.Builder().url(baseUrl)
                .header("X-Forwarded-For", "203.0.113.99")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            client.newCall(third).execute().use { assertEquals(429, it.code) }
        } finally {
            srv.close()
            limitedStore.close()
            limitedFile.delete()
            File(limitedFile.absolutePath + "-wal").delete()
            File(limitedFile.absolutePath + "-shm").delete()
        }
    }

    @Test
    fun trustedProxyUsesRightmostUntrustedXForwardedFor() {
        val limitedFile = File.createTempFile("gw-proxy-", ".db")
        val limitedStore = QuotaStore(limitedFile.absolutePath, clock = { nowInstant })
        val cfg = GatewayConfig(
            host = "127.0.0.1",
            port = 0,
            dbPath = limitedFile.absolutePath,
            upstreamBaseUrl = upstream.url("/v1").toString().trimEnd('/'),
            deviceRegPerIpHour = 1,
            trustedProxies = setOf("127.0.0.1"),
        )
        val srv = GatewayServer(cfg, limitedStore, onLog = {})
        srv.start()
        try {
            val baseUrl = "http://127.0.0.1:${srv.boundPort}/v1/device"
            // Клиент подменяет левый IP, но реальный крайний hop — 198.51.100.7
            val r1 = Request.Builder().url(baseUrl)
                .header("X-Forwarded-For", "1.1.1.1, 198.51.100.7")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            client.newCall(r1).execute().use { assertEquals(200, it.code) }

            val r2 = Request.Builder().url(baseUrl)
                .header("X-Forwarded-For", "2.2.2.2, 198.51.100.7")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            client.newCall(r2).execute().use { assertEquals(429, it.code) }
        } finally {
            srv.close()
            limitedStore.close()
            limitedFile.delete()
            File(limitedFile.absolutePath + "-wal").delete()
            File(limitedFile.absolutePath + "-shm").delete()
        }
    }

    @Test
    fun stripsCostAmplifyingParamsAndRefundsQuotaOnUpstream5xx() {
        val token = register()

        // 1. Upstream возвращает 502 -> квота на фото (1/день) возвращается и не утекает сырое тело ошибки.
        upstream.enqueue(MockResponse().setResponseCode(502).setBody("""{"error":{"message":"internal upstream secret org_123"}}"""))
        val imgReq = """{"model":"nastavnik-auto","n":20,"logprobs":true,"tools":[{"type":"function"}],"messages":[{"role":"user","content":[{"type":"image_url","image_url":{"url":"data:image/jpeg;base64,AA=="}},{"type":"text","text":"реши"}]}]}"""
        client.newCall(
            Request.Builder().url(url("/v1/chat/completions")).header("Authorization", "Bearer $token")
                .post(imgReq.toRequestBody(jsonMedia)).build(),
        ).execute().use { resp ->
            assertEquals(502, resp.code)
            val body = resp.body!!.string()
            assertFalse("Raw upstream error leaked!", body.contains("org_123"))
        }
        val firstForwarded = Json.parseToJsonElement(upstream.takeRequest().body.readUtf8()).jsonObject
        assertFalse("Field 'n' must be stripped", "n" in firstForwarded)
        assertFalse("Field 'tools' must be stripped", "tools" in firstForwarded)
        assertFalse("Field 'logprobs' must be stripped", "logprobs" in firstForwarded)

        // 2. Повторная попытка проходит, т.к. квота была возвращена после 502!
        upstream.enqueue(MockResponse().setResponseCode(200).setBody("""{"choices":[{"message":{"content":"ok"}}]}"""))
        client.newCall(
            Request.Builder().url(url("/v1/chat/completions")).header("Authorization", "Bearer $token")
                .post(imgReq.toRequestBody(jsonMedia)).build(),
        ).execute().use { resp ->
            assertEquals(200, resp.code)
        }
    }

    @Test
    fun quotaStoreEvictsStaleIpBucketsToPreventOom() {
        val f = File.createTempFile("gw-evict-", ".db")
        val s = QuotaStore(f.absolutePath, clock = { nowInstant }, maxIpBuckets = 16)
        try {
            repeat(50) { i -> s.registerDevice("10.0.0.$i", maxPerHour = 5) }
            assertTrue("IP bucket map must stay bounded, got ${s.trackedIpBucketCount}", s.trackedIpBucketCount <= 16)
            nowInstant = nowInstant.plusSeconds(3700)
            s.registerDevice("10.0.1.1", maxPerHour = 5)
            assertTrue("Stale IP buckets should be pruned after 1 hour", s.trackedIpBucketCount <= 16)
        } finally {
            s.close()
            f.delete()
            File(f.absolutePath + "-wal").delete()
            File(f.absolutePath + "-shm").delete()
        }
    }
}
