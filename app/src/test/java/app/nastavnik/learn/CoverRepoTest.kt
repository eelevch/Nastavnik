package app.nastavnik.learn

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class CoverRepoTest {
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
    fun allowsOnlyHttpsLabirintUrls() {
        assertTrue(CoverRepo.isAllowedCoverUrl("https://imo10.labirint.ru/books/924874/cover.jpg/363-0"))
        assertTrue(CoverRepo.isAllowedCoverUrl("https://www.labirint.ru/images/cover.jpg"))
        assertTrue(CoverRepo.isAllowedCoverUrl("https://labirint.ru/books/1/cover.jpg"))

        assertFalse(CoverRepo.isAllowedCoverUrl(""))
        assertFalse(CoverRepo.isAllowedCoverUrl("http://imo10.labirint.ru/books/924874/cover.jpg"))
        assertFalse(CoverRepo.isAllowedCoverUrl("https://evil-labirint.ru/books/1/cover.jpg"))
        assertFalse(CoverRepo.isAllowedCoverUrl("https://labirint.ru.evil.com/books/1/cover.jpg"))
        assertFalse(CoverRepo.isAllowedCoverUrl("file:///etc/passwd"))
        assertFalse(CoverRepo.isAllowedCoverUrl("javascript:alert(1)"))
    }

    @Test
    fun sampleSizeCapsDecodedDimensionTo600Px() {
        assertEquals(1, CoverRepo.computeSampleSize(400, 600, 600))
        assertEquals(2, CoverRepo.computeSampleSize(800, 1200, 600))
        assertEquals(4, CoverRepo.computeSampleSize(1600, 2400, 600))
    }

    @Test
    fun deduplicatesInFlightRequestsForSameBook() = runTest {
        val payload = ByteArray(1024) { (it % 251).toByte() }
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBodyDelay(150, TimeUnit.MILLISECONDS)
                .setBody(Buffer().write(payload)),
        )
        val fetcher = CoverFetcher(
            http = OkHttpClient.Builder().followRedirects(false).build(),
            urlValidator = { true },
        )
        val url = server.url("/cover.jpg").toString()
        val results = (1..4).map { async { fetcher.fetch("book_alg7", url) } }.awaitAll()
        results.forEach {
            assertNotNull(it)
            assertEquals(payload.size, it!!.size)
        }
        assertEquals("Concurrent loads of the same book must make only 1 HTTP request", 1, server.requestCount)
    }

    @Test
    fun negativeCacheSkipsRetriesForTenMinutesAndOfflineSkipsImmediately() = runTest {
        var now = 1_000L
        var online = true
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(ByteArray(512) { 7 })))

        val fetcher = CoverFetcher(
            http = OkHttpClient.Builder().followRedirects(false).build(),
            clock = { now },
            isOnline = { online },
            urlValidator = { true },
        )
        val url = server.url("/missing.jpg").toString()

        assertNull(fetcher.fetch("book_missing", url))
        assertEquals(1, server.requestCount)

        // Within 10 minutes: must hit negative cache, zero network calls
        now += 5 * 60_000L
        assertNull(fetcher.fetch("book_missing", url))
        assertEquals(1, server.requestCount)

        // Past 10 minutes while offline: still zero network calls
        now += 6 * 60_000L
        online = false
        assertNull(fetcher.fetch("book_missing", url))
        assertEquals(1, server.requestCount)

        // Back online after 10 minutes: retries and succeeds
        online = true
        val ok = fetcher.fetch("book_missing", url)
        assertNotNull(ok)
        assertEquals(512, ok!!.size)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun rejectsOversizedContentLengthAndRedirects() = runTest {
        // Content-Length > 4 MB rejected before reading body (set header AFTER setBody so MockResponse keeps it)
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(ByteArray(512) { 1 }))
                .setHeader("Content-Length", (5 * 1024 * 1024).toString()),
        )
        // Redirect (302) must NOT be followed
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .setHeader("Location", server.url("/evil").toString()),
        )

        val fetcher = CoverFetcher(
            http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build(),
            urlValidator = { true },
        )
        assertNull(fetcher.fetch("book_huge", server.url("/huge.jpg").toString()))
        assertNull(fetcher.fetch("book_redir", server.url("/redir.jpg").toString()))
        assertEquals(2, server.requestCount)
    }
}
