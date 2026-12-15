package app.nastavnik.learn

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * Локальный кэш и загрузчик обложек учебников:
 * 1) Собственная фотография обложки ученика (`filesDir/covers/user_<subjectId>.jpg`) — наивысший приоритет.
 * 2) Локальный дисковый кэш сетевой обложки (`filesDir/covers/net_<bookId>.jpg`).
 * 3) Однократная HTTPS-загрузка обложки строго с разрешённого CDN (`*.labirint.ru`).
 * 4) При офлайне или ошибке — тихо возвращает `null`, и UI рисует аккуратную сгенерированную обложку.
 */
class CoverRepo(private val context: Context) {

    private val dir = File(context.filesDir, "covers")
    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .build()
    }

    private val memCache = object : LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private fun userFile(subjectId: String): File = File(dir, "user_${safeKey(subjectId)}.jpg")
    private fun netFile(bookId: String): File = File(dir, "net_${safeKey(bookId)}.jpg")

    fun hasUserCover(subjectId: String): Boolean =
        subjectId.isNotBlank() && userFile(subjectId).let { it.exists() && it.length() > 0L }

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
                val decoded = decodeSampled(uFile, maxDim = 600)
                if (decoded != null) {
                    memCache.put(uKey, decoded)
                    return@withContext decoded
                }
            }
        }

        if (bookId.isBlank() || !isAllowedCoverUrl(coverUrl)) return@withContext null

        val nKey = "n:${safeKey(bookId)}"
        memCache.get(nKey)?.let { return@withContext it }

        val nFile = netFile(bookId)
        if (nFile.exists() && nFile.length() > 0L) {
            val cached = decodeSampled(nFile, maxDim = 600)
            if (cached != null) {
                memCache.put(nKey, cached)
                return@withContext cached
            }
            nFile.delete()
        }

        val downloaded = fetchCoverBytes(coverUrl) ?: return@withContext null
        val bmp = decodeSampledBytes(downloaded, maxDim = 600) ?: return@withContext null
        runCatching {
            val jpg = encodeJpeg(bmp, quality = 85)
            writeAtomic(nFile, jpg)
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

    private fun fetchCoverBytes(url: String): ByteArray? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "NastavnikAndroid/1.8")
            .header("Accept", "image/webp,image/jpeg,image/png,*/*")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.body ?: return@use null
            val bytes = body.bytes()
            if (bytes.size < 256 || bytes.size > 4 * 1024 * 1024) return@use null
            bytes
        }
    }.getOrNull()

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
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    }.getOrNull()

    private fun decodeSampledBytes(bytes: ByteArray, maxDim: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }.getOrNull()

    private fun computeSampleSize(w: Int, h: Int, maxDim: Int): Int {
        var sample = 1
        while (max(w / sample, h / sample) > maxDim * 2) {
            sample *= 2
        }
        return sample
    }

    companion object {
        private val SAFE_KEY_RE = Regex("[^a-zA-Z0-9_-]")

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
