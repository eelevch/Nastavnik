package app.nastavnik.learn

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * Чистый JVM-загрузчик байтов сетевых обложек:
 * - дедупликация одновременных загрузок по `bookId` (`ConcurrentHashMap<String, Deferred>`);
 * - негативный кэш ошибок на 10 минут;
 * - отказ от сети в офлайне;
 * - проверка `Content-Length` ≤ 4 МБ до чтения тела и ограничение потока чтения;
 * - запрет редиректов (`followRedirects(false)`).
 */
internal class CoverFetcher(
    private val http: OkHttpClient,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val isOnline: () -> Boolean = { true },
    private val urlValidator: (String) -> Boolean = CoverRepo::isAllowedCoverUrl,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = ConcurrentHashMap<String, Deferred<ByteArray?>>()
    private val failedAt = ConcurrentHashMap<String, Long>()
    @Volatile private var offlineUntilMs: Long = 0L

    suspend fun fetch(bookId: String, url: String): ByteArray? {
        if (bookId.isBlank() || !urlValidator(url)) return null
        val now = clock()
        val lastFail = failedAt[bookId]
        if (lastFail != null && now - lastFail < NEGATIVE_CACHE_MS) return null
        if (now < offlineUntilMs || !isOnline()) return null

        val deferred = inFlight.computeIfAbsent(bookId) {
            scope.async {
                try {
                    downloadBytes(url).also { bytes ->
                        if (bytes == null) {
                            failedAt[bookId] = clock()
                        } else {
                            failedAt.remove(bookId)
                        }
                    }
                } finally {
                    inFlight.remove(bookId)
                }
            }
        }
        return deferred.await()
    }

    private fun downloadBytes(url: String): ByteArray? = try {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "NastavnikAndroid/1.9")
            .header("Accept", "image/webp,image/jpeg,image/png,*/*")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.body ?: return@use null
            val contentLength = body.contentLength()
            if (contentLength > MAX_COVER_BYTES) return@use null
            val out = ByteArrayOutputStream(contentLength.takeIf { it in 256..MAX_COVER_BYTES }?.toInt() ?: 32 * 1024)
            body.byteStream().use { input ->
                val buf = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_COVER_BYTES) return@use null
                    out.write(buf, 0, n)
                }
            }
            val bytes = out.toByteArray()
            if (bytes.size < MIN_COVER_BYTES) null else bytes
        }
    } catch (_: UnknownHostException) {
        offlineUntilMs = clock() + OFFLINE_BACKOFF_MS
        null
    } catch (_: IOException) {
        null
    } catch (_: Throwable) {
        null
    }

    companion object {
        const val MIN_COVER_BYTES = 256
        const val MAX_COVER_BYTES = 4 * 1024 * 1024L
        const val NEGATIVE_CACHE_MS = 10 * 60_000L
        const val OFFLINE_BACKOFF_MS = 30_000L
    }
}

/**
 * Локальный кэш и загрузчик обложек учебников:
 * 1) Собственная фотография обложки ученика (`filesDir/covers/user_<subjectId>.jpg`) — наивысший приоритет.
 * 2) Локальный дисковый кэш сетевой обложки (`cacheDir/covers/net_<bookId>.jpg`, чтение legacy `filesDir/covers`).
 * 3) Однократная HTTPS-загрузка обложки строго с разрешённого CDN (`*.labirint.ru`) без редиректов.
 * 4) Декодирование ≤ 600 px в `RGB_565` и память кэша `memoryClass / 16`.
 */
class CoverRepo(private val context: Context, client: OkHttpClient? = null) {

    private val userDir = File(context.filesDir, "covers")
    private val netCacheDir = File(context.cacheDir, "covers")
    private val legacyNetDir = File(context.filesDir, "covers")

    private val http: OkHttpClient by lazy {
        (client ?: OkHttpClient()).newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    private val fetcher: CoverFetcher by lazy {
        CoverFetcher(
            http = http,
            isOnline = ::isNetworkAvailable,
        )
    }

    private val memCache: LruCache<String, Bitmap> by lazy {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memClassMb = (am?.memoryClass ?: 128).coerceAtLeast(64)
        val cacheKb = ((memClassMb / 16).coerceIn(4, 24)) * 1024
        object : LruCache<String, Bitmap>(cacheKb) {
            override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private fun userFile(subjectId: String): File = File(userDir, "user_${safeKey(subjectId)}.jpg")
    private fun netCacheFile(bookId: String): File = File(netCacheDir, "net_${safeKey(bookId)}.jpg")
    private fun legacyNetFile(bookId: String): File = File(legacyNetDir, "net_${safeKey(bookId)}.jpg")

    private fun isNetworkAvailable(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)

    fun hasUserCover(subjectId: String): Boolean =
        subjectId.isNotBlank() && userFile(subjectId).let { it.exists() && it.length() > 0L }

    /** Освобождает кэш декодированных обложек в памяти при нехватке ОЗУ (`onTrimMemory`). */
    fun trimCache() {
        runCatching { memCache.evictAll() }
    }

    suspend fun load(
        subjectId: String,
        bookId: String,
        coverUrl: String,
        useUserCover: Boolean = true,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val rev = _revision.value
        if (useUserCover && subjectId.isNotBlank()) {
            val uFile = userFile(subjectId)
            if (uFile.exists() && uFile.length() > 0L) {
                val uKey = "u:${safeKey(subjectId)}:$rev"
                memCache.get(uKey)?.let { return@withContext it }
                val decoded = decodeSampled(uFile, maxDim = MAX_COVER_DIM)
                if (decoded != null) {
                    memCache.put(uKey, decoded)
                    return@withContext decoded
                }
            }
        }

        if (bookId.isBlank() || !isAllowedCoverUrl(coverUrl)) return@withContext null

        val nKey = "n:${safeKey(bookId)}"
        memCache.get(nKey)?.let { return@withContext it }

        // Сначала новый кэш в cacheDir/covers, затем legacy filesDir/covers для плавного обновления с 1.8.0.
        for (candidate in listOf(netCacheFile(bookId), legacyNetFile(bookId))) {
            if (candidate.exists() && candidate.length() > 0L) {
                val cached = decodeSampled(candidate, maxDim = MAX_COVER_DIM)
                if (cached != null) {
                    memCache.put(nKey, cached)
                    return@withContext cached
                }
                runCatching { candidate.delete() }
            }
        }

        val downloaded = fetcher.fetch(bookId, coverUrl) ?: return@withContext null
        val bmp = decodeSampledBytes(downloaded, maxDim = MAX_COVER_DIM) ?: return@withContext null
        runCatching {
            val jpg = encodeJpeg(bmp, quality = 85)
            writeAtomic(netCacheFile(bookId), jpg)
        }
        memCache.put(nKey, bmp)
        bmp
    }

    suspend fun saveUserCover(subjectId: String, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        if (subjectId.isBlank()) return@withContext false
        runCatching {
            val src = ImageDecoder.createSource(context.contentResolver, uri)
            val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val k = minOf(1f, 900f / max(w, h).coerceAtLeast(1))
                if (k < 1f) {
                    decoder.setTargetSize(
                        (w * k).toInt().coerceAtLeast(1),
                        (h * k).toInt().coerceAtLeast(1),
                    )
                }
            }
            val bytes = try {
                encodeJpeg(bmp, quality = 85)
            } finally {
                bmp.recycle()
            }
            writeAtomic(userFile(subjectId), bytes)
            _revision.value = _revision.value + 1
            true
        }.getOrDefault(false)
    }

    suspend fun deleteUserCover(subjectId: String) = withContext(Dispatchers.IO) {
        if (subjectId.isBlank()) return@withContext
        runCatching { userFile(subjectId).delete() }
        _revision.value = _revision.value + 1
    }

    private fun writeAtomic(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.path + ".tmp")
        FileOutputStream(tmp).use { it.write(bytes) }
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    private fun encodeJpeg(bmp: Bitmap, quality: Int): ByteArray =
        ByteArrayOutputStream(32 * 1024).use { bos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, bos)
            bos.toByteArray()
        }

    private fun decodeSampled(file: File, maxDim: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    }.getOrNull()

    private fun decodeSampledBytes(bytes: ByteArray, maxDim: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }.getOrNull()

    companion object {
        const val MAX_COVER_DIM = 600
        private val SAFE_KEY_RE = Regex("[^a-zA-Z0-9_-]")

        internal fun computeSampleSize(w: Int, h: Int, maxDim: Int): Int {
            var sample = 1
            while (max(w / sample, h / sample) > maxDim) {
                sample *= 2
            }
            return sample
        }

        internal fun safeKey(raw: String): String =
            raw.replace(SAFE_KEY_RE, "_").take(64).ifBlank { "item" }

        /** Разрешаем загрузку обложек строго по HTTPS и только с домена `labirint.ru` (и его CDN-поддоменов). */
        fun isAllowedCoverUrl(url: String): Boolean {
            val trimmed = url.trim()
            if (trimmed.isEmpty()) return false
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
            if (host.isEmpty()) return false
            return host == "labirint.ru" || host.endsWith(".labirint.ru")
        }
    }
}
