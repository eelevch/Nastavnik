package app.nastavnik.study

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import app.nastavnik.NastavnikApp
import app.nastavnik.data.DeviceProfile
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** Локальные оригиналы для чтения. Не входят в снимок тетради, экспорт конспекта и синхронизацию. */
class ReferenceLibrary(private val app: NastavnikApp) {
    private val dir get() = File(app.noBackupFilesDir, "references")
    private val prefs = app.getSharedPreferences("reference_reading", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val disk = Dispatchers.IO.limitedParallelism(1)
    private val renderer = Dispatchers.IO.limitedParallelism(1)
    private val revision = MutableStateFlow(0)
    val version = revision.asStateFlow()
    private val maxPixels = if (DeviceProfile.isWeakDevice(app)) 1_700_000 else 3_600_000
    private val pageCache = object : LruCache<String, Bitmap>(3) {}

    fun currentPage(book: ReferenceBook): Int = book.page(prefs.getInt("page.${book.id}", 0))
    fun rememberPage(book: ReferenceBook, page: Int) {
        prefs.edit().putInt("page.${book.id}", book.page(page)).apply()
    }

    fun pinned(notebookId: Long): String? = prefs.getString("pin.$notebookId", null)
    fun expanded(notebookId: Long): Boolean = prefs.getBoolean("open.$notebookId", false)
    fun pin(notebookId: Long, id: String?, expanded: Boolean) {
        prefs.edit().putString("pin.$notebookId", id).putBoolean("open.$notebookId", expanded).apply()
    }

    fun trimCache() {
        pageCache.evictAll()
    }

    private var cleaned = false
    private fun clearOrphans() {
        if (cleaned) return
        cleaned = true
        // Вызывается в той же последовательной очереди, что и импорт.
        dir.listFiles()?.filter { it.name.startsWith(".import-") || it.name.startsWith(".stale-") }?.forEach { it.deleteRecursively() }
    }

    private fun local(id: String): ReferenceBook? {
        if (!ReferenceBook.LOCAL_ID.matches(id)) return null
        val folder = File(dir, id)
        return runCatching {
            val file = File(folder, "book.json")
            require(file.length() in 1..8192)
            json.decodeFromString(ReferenceBook.serializer(), file.readText())
                .takeIf { it.valid && it.id == id && File(folder, "source").length() == it.bytes }
        }.getOrNull()
    }

    private fun homework(book: Textbook): ReferenceBook? {
        if (!ReferenceBook.HOMEWORK_ID.matches("hw-${book.id}")) return null
        val source = Homeworks.bookFile(app, book.id)
        return ReferenceBook("hw-${book.id}", book.title, ReferenceKind.PDF, book.pages, source.lastModified(),
            source.length(), book.subject).takeIf { it.valid }
    }

    suspend fun find(id: String): ReferenceBook? = withContext(disk) {
        if (ReferenceBook.HOMEWORK_ID.matches(id)) Homeworks.book(app, id.removePrefix("hw-"))?.let(::homework)
        else local(id)
    }

    suspend fun list(): List<ReferenceBook> = withContext(disk) {
        clearOrphans()
        val own = dir.listFiles().orEmpty().mapNotNull { local(it.name) }
        (own + Homeworks.books(app).mapNotNull(::homework)).sortedByDescending { it.added }
    }

    private fun save(folder: File, book: ReferenceBook) {
        val tmp = File(folder, "book.tmp")
        try {
            tmp.outputStream().use {
                it.write(json.encodeToString(ReferenceBook.serializer(), book).toByteArray())
                it.fd.sync()
            }
            if (!tmp.renameTo(File(folder, "book.json"))) throw IOException()
        } finally {
            tmp.delete()
        }
    }

    suspend fun rename(book: ReferenceBook, name: String): Boolean = withContext(disk) {
        val title = ReferenceBook.cleanTitle(name)
        val current = local(book.id) ?: return@withContext false
        if (title.isBlank()) return@withContext false
        runCatching {
            save(File(dir, book.id), current.copy(title = title))
            revision.value++
        }.isSuccess
    }

    suspend fun remove(book: ReferenceBook): Boolean = withContext(disk) {
        if (!ReferenceBook.LOCAL_ID.matches(book.id)) return@withContext false
        val folder = File(dir, book.id)
        if (!folder.deleteRecursively()) return@withContext false
        val edit = prefs.edit().remove("page.${book.id}")
        for ((key, value) in prefs.all) {
            if (key.startsWith("pin.") && value == book.id) {
                edit.remove(key).remove("open." + key.removePrefix("pin."))
            }
        }
        edit.apply()
        pageCache.evictAll()
        revision.value++
        true
    }

    data class Imported(val book: ReferenceBook, val existing: Boolean)

    /** Не храним временное разрешение на URI. Готовая папка появляется в библиотеке одним переименованием. */
    suspend fun importFile(uri: Uri): Result<Imported> = withContext(disk) {
        clearOrphans()
        val temp = File(dir, ".import-" + UUID.randomUUID())
        var pdf = false
        try {
            if (!temp.mkdirs()) throw IOException()
            val displayName = app.notebooks.displayName(uri) ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
            val mime = runCatching { app.contentResolver.getType(uri) }.getOrNull().orEmpty()
            val file = File(temp, "source")
            val digest = MessageDigest.getInstance("SHA-256")
            val limit = minOf(MAX_BYTES, (temp.usableSpace - 16L * 1024 * 1024).coerceAtLeast(0))
            app.contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val size = input.read(buffer)
                        if (size < 0) break
                        total += size
                        if (total > MAX_BYTES) throw ImportProblem("Выберите файл меньше 512 МБ.")
                        if (total > limit) throw ImportProblem("На устройстве недостаточно свободного места для копии.")
                        digest.update(buffer, 0, size)
                        output.write(buffer, 0, size)
                    }
                    output.fd.sync()
                }
            } ?: throw IOException()
            if (file.length() == 0L) throw ImportProblem("Файл пуст. Выберите другой материал.")
            val id = digest.digest().joinToString("") { "%02x".format(it) }
            local(id)?.let { return@withContext Result.success(Imported(it, true)) }
            val header = file.inputStream().use { input ->
                val data = ByteArray(1024)
                String(data, 0, input.read(data).coerceAtLeast(0), Charsets.ISO_8859_1)
            }
            pdf = header.contains("%PDF-")
            val kind = when {
                pdf -> ReferenceKind.PDF
                mime == "text/plain" || mime == "text/markdown" || displayName.substringAfterLast('.').lowercase() in listOf("txt", "md") ->
                    ReferenceKind.TEXT
                else -> ReferenceKind.IMAGE
            }
            val pages = when (kind) {
                ReferenceKind.PDF -> withPdf(file) { it.pageCount.also { n -> require(n > 0) } }
                ReferenceKind.IMAGE -> 1
                ReferenceKind.TEXT -> {
                    if (file.length() > MAX_TEXT_BYTES) throw ImportProblem("Текстовый файл должен быть меньше 2 МБ.")
                    readText(file).size
                }
            }
            val title = ReferenceBook.cleanTitle(displayName.substringBeforeLast('.')).ifBlank {
                when (kind) {
                    ReferenceKind.PDF -> "Учебник"
                    ReferenceKind.TEXT -> "Текст"
                    ReferenceKind.IMAGE -> "Фотография"
                }
            }
            if (kind != ReferenceKind.TEXT) {
                val bitmap = decode(file, kind, 0, COVER)
                try {
                    File(temp, "cover.png").outputStream().use { out ->
                        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) throw IOException()
                        out.fd.sync()
                    }
                } finally {
                    bitmap.recycle()
                }
            }
            currentCoroutineContext().ensureActive()
            val book = ReferenceBook(id, title, kind, pages, System.currentTimeMillis(), file.length())
            save(temp, book)
            val target = File(dir, id)
            // Прерванное питание могло оставить папку с нулевыми файлами. Повторный
            // импорт того же оригинала должен восстановить её, даже если индекс не читается.
            val stale = File(dir, ".stale-" + UUID.randomUUID())
            if (target.exists() && !target.renameTo(stale)) throw IOException()
            if (!temp.renameTo(target)) {
                if (stale.exists()) stale.renameTo(target)
                throw IOException()
            }
            if (stale.exists()) stale.deleteRecursively()
            revision.value++
            Result.success(Imported(book, false))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ImportProblem) {
            Result.failure(e)
        } catch (_: OutOfMemoryError) {
            Result.failure(ImportProblem("Не хватает памяти. Попробуйте уменьшить файл."))
        } catch (_: Exception) {
            Result.failure(ImportProblem(if (pdf) "PDF повреждён или защищён паролем. Выберите PDF без пароля."
                else "Не удалось открыть файл. Выберите PDF, фотографию или текст в UTF-8."))
        } finally {
            temp.deleteRecursively()
        }
    }

    private fun source(book: ReferenceBook): File {
        require(book.valid)
        return if (book.fromHomework) Homeworks.bookFile(app, book.id.removePrefix("hw-"))
        else File(File(dir, book.id), "source")
    }

    private fun readText(file: File): List<String> {
        require(file.length() in 1..MAX_TEXT_BYTES)
        return ReferenceBook.splitText(file.readBytes().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF"))
    }

    suspend fun text(book: ReferenceBook, page: Int): String? = withContext(renderer) {
        runCatching { readText(source(book))[book.page(page)] }.getOrNull()
    }

    suspend fun cover(book: ReferenceBook): Bitmap? = withContext(renderer) {
        if (book.kind == ReferenceKind.TEXT || !book.valid) return@withContext null
        runCatching {
            if (!book.fromHomework) BitmapFactory.decodeFile(File(File(dir, book.id), "cover.png").path)
            else decode(source(book), book.kind, 0, COVER)
        }.getOrNull()
    }

    suspend fun render(book: ReferenceBook, page: Int, longSide: Int): Bitmap? = withContext(renderer) {
        val p = book.page(page)
        val side = longSide.coerceIn(480, 3200)
        val key = "${book.id}:$p:$side"
        pageCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withContext it }
        runCatching {
            decode(source(book), book.kind, p, side).also { pageCache.put(key, it) }
        }.getOrNull()
    }

    private fun decode(file: File, kind: ReferenceKind, page: Int, side: Int): Bitmap {
        if (kind == ReferenceKind.IMAGE) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_LOW_RAM
                val w = info.size.width
                val h = info.size.height
                val target = ReferenceBook.dimensions(w, h, minOf(max(w, h), side), maxPixels)
                decoder.setTargetSize(target.first, target.second)
            }
        }
        require(kind == ReferenceKind.PDF)
        return withPdf(file) { pdf ->
            pdf.openPage(page).use { pg ->
                val (w, h) = ReferenceBook.dimensions(pg.width, pg.height, side, maxPixels)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                try {
                    bmp.eraseColor(Color.WHITE)
                    pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                } catch (e: Throwable) {
                    bmp.recycle()
                    throw e
                }
            }
        }
    }

    private fun <T> withPdf(file: File, block: (PdfRenderer) -> T): T =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use(block) }

    private class ImportProblem(message: String) : IOException(message)

    private companion object {
        const val MAX_BYTES = 512L * 1024 * 1024
        const val MAX_TEXT_BYTES = 2L * 1024 * 1024
        const val COVER = 480
    }
}
