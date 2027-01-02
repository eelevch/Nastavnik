package app.nastavnik.ink

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import app.nastavnik.capture.ImageUtils
import app.nastavnik.data.DeviceProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/**
 * Тетради приложения: хранилище, подложки-фото, импорт фото и PDF, превью и снимки страниц для наставника.
 */
class Notebooks(private val context: Context) {
    // Снимки редактора и повторное открытие тетради проходят через одну очередь.
    val disk = Dispatchers.IO.limitedParallelism(1)
    val store = NotebookStore(File(context.filesDir, "notebooks"))
    private val isWeakDevice = DeviceProfile.isWeakDevice(context)

    /** Подложки в памяти: страница открывается мгновенно, если её уже показывали. Адаптивный размер кэша. */
    private val bgCache = object : android.util.LruCache<String, Bitmap>(DeviceProfile.maxBackgroundCacheBytes()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** Тетрадь пришла с другого устройства — подложки в памяти могли устареть. */
    fun forget(notebookId: Long) {
        bgCache.snapshot().keys.filter { it.startsWith("$notebookId/") }.forEach { bgCache.remove(it) }
    }

    fun defaultTitle(now: Long = System.currentTimeMillis()): String =
        "Тетрадь · " + SimpleDateFormat("d MMMM", Locale.forLanguageTag("ru")).format(Date(now))

    /** Быстрое получение уже декодированной подложки из кэша памяти без блокировки UI-потока. */
    fun cachedBackground(
        notebookId: Long,
        page: InkPage,
        maxSide: Int = DeviceProfile.optimalImageSide(isWeakDevice)
    ): Bitmap? {
        val name = page.background ?: return null
        val key = "$notebookId/$name/$maxSide"
        return bgCache.get(key)
    }

    /** Подложка страницы (фото или страница PDF), не больше [maxSide] пикселей по длинной стороне. */
    suspend fun background(
        notebookId: Long,
        page: InkPage,
        maxSide: Int = DeviceProfile.optimalImageSide(isWeakDevice)
    ): Bitmap? {
        val name = page.background ?: return null
        val key = "$notebookId/$name/$maxSide"
        bgCache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val f = store.background(notebookId, name)
                if (!f.exists()) return@runCatching null
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.path, opts)
                if (opts.outWidth <= 0 || opts.outHeight <= 0) return@runCatching null
                var sample = 1
                while (max(opts.outWidth, opts.outHeight) / (sample * 2) >= maxSide) sample *= 2
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    if (isWeakDevice) inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFile(f.path, decodeOpts)
            }.getOrNull()
        }?.also { bgCache.put(key, it) }
    }

    /** Быстрое получение уже декодированных вырезок страницы из кэша памяти. */
    fun cachedSnippets(notebookId: Long, page: InkPage): Map<String, Bitmap> {
        if (page.snippets.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, Bitmap>(page.snippets.size)
        for (sn in page.snippets) {
            val bmp = bgCache.get("$notebookId/snip/${sn.fileName}")
            if (bmp != null && !bmp.isRecycled) out[sn.fileName] = bmp
        }
        return out
    }

    /** Загрузка всех картинок-вырезок, присутствующих на странице. */
    suspend fun snippetBitmaps(notebookId: Long, page: InkPage): Map<String, Bitmap> {
        if (page.snippets.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, Bitmap>(page.snippets.size)
        for (sn in page.snippets) {
            val key = "$notebookId/snip/${sn.fileName}"
            val cached = bgCache.get(key)
            if (cached != null && !cached.isRecycled) {
                out[sn.fileName] = cached
                continue
            }
            val decoded = withContext(Dispatchers.IO) {
                runCatching {
                    val f = store.snippetFile(notebookId, sn.fileName)
                    if (!f.exists()) return@runCatching null
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(f.path, opts)
                    if (opts.outWidth <= 0 || opts.outHeight <= 0) return@runCatching null
                    var sample = 1
                    while (max(opts.outWidth, opts.outHeight) / (sample * 2) >= MAX_SNIPPET_SIDE) sample *= 2
                    BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
                }.getOrNull()
            }
            if (decoded != null) {
                bgCache.put(key, decoded)
                out[sn.fileName] = decoded
            }
        }
        return out
    }

    /**
     * Сохраняет вырезку учебника в папку тетради (`snip_<id>.jpg`, ≤1200 px, JPEG 85%),
     * кладёт готовый Bitmap в кэш и возвращает пару `(fileName, bitmap)`.
     * Входящий [source] освобождается, если была создана уменьшенная копия.
     */
    suspend fun saveSnippetImage(notebookId: Long, snippetId: Long, source: Bitmap): Pair<String, Bitmap>? =
        withContext(Dispatchers.IO) {
            runCatching {
                val maxSide = max(source.width, source.height)
                val ready = if (maxSide > MAX_SNIPPET_SIDE) {
                    val k = MAX_SNIPPET_SIDE.toFloat() / maxSide
                    val tw = (source.width * k).toInt().coerceAtLeast(1)
                    val th = (source.height * k).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(source, tw, th, true)
                } else {
                    source.copy(Bitmap.Config.ARGB_8888, false)
                }
                val fileName = NotebookStore.snippetFileName(snippetId)
                val target = store.snippetFile(notebookId, fileName)
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, "$fileName.tmp")
                try {
                    FileOutputStream(tmp).use { out ->
                        if (!ready.compress(Bitmap.CompressFormat.JPEG, 85, out)) {
                            throw java.io.IOException("Не удалось сжать вырезку")
                        }
                        out.fd.sync()
                    }
                    if (!tmp.renameTo(target)) {
                        target.delete()
                        if (!tmp.renameTo(target)) throw java.io.IOException("Не удалось сохранить вырезку")
                    }
                } finally {
                    tmp.delete()
                }
                bgCache.put("$notebookId/snip/$fileName", ready)
                fileName to ready
            }.getOrNull()
        }

    /** Снимок страницы для наставника или чистовика: картинка не больше [maxPixels]. */
    suspend fun render(notebookId: Long, page: InkPage, maxPixels: Int): Bitmap {
        val snap = page.snapshot()
        val bg = background(notebookId, snap)
        val snips = snippetBitmaps(notebookId, snap)
        return withContext(Dispatchers.Default) {
            PageRenderer.render(snap, bg, PageRenderer.widthFor(snap, maxPixels), snippetBitmaps = snips)
        }
    }

    suspend fun renderJpeg(notebookId: Long, page: InkPage, maxPixels: Int, quality: Int = 85): ByteArray {
        val bmp = render(notebookId, page, maxPixels)
        return try {
            withContext(Dispatchers.Default) { ImageUtils.toJpeg(bmp, quality) }
        } finally {
            bmp.recycle()
        }
    }

    /** Превью первой страницы для списка тетрадей (пишется атомарно через .tmp). */
    suspend fun saveThumb(meta: NotebookMeta, first: InkPage) {
        val bmp = render(meta.id, first, 260_000)
        try {
            withContext(Dispatchers.IO) {
                runCatching {
                    val target = store.thumb(meta.id)
                    target.parentFile?.mkdirs()
                    val tmp = File(target.parentFile, "${target.name}.tmp")
                    try {
                        FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }
                        if (!tmp.renameTo(target)) {
                            target.delete()
                            tmp.renameTo(target)
                        }
                    } finally {
                        tmp.delete()
                    }
                }
            }
        } finally {
            bmp.recycle()
        }
    }

    // ---------------- импорт ----------------

    suspend fun importImages(uris: List<Uri>, title: String? = null): NotebookMeta? =
        createFrom(title ?: ("Фото · " + SimpleDateFormat("d MMMM, HH:mm", Locale.forLanguageTag("ru")).format(Date()))) {
            prepareImages(it, uris)
        }

    suspend fun importPdf(uri: Uri, title: String? = null): NotebookMeta? = withContext(Dispatchers.IO) {
        createFrom(title ?: displayName(uri)?.substringBeforeLast('.') ?: "PDF") { preparePdf(it, uri) }
    }

    /** Публикуем метаданные только после записи всех файлов. При ошибке исходник не меняется. */
    private suspend fun createFrom(title: String, prepare: suspend (Long) -> List<InkPage>): NotebookMeta? =
        withContext(Dispatchers.IO) {
            val id = store.newId()
            var saved = false
            try {
                val pages = prepare(id)
                if (pages.isEmpty()) return@withContext null
                val now = System.currentTimeMillis()
                val meta = NotebookMeta(id, title, now, now, pages.map { it.id }, Paper.BLANK.name, lastEditedPageId = pages.first().id)
                pages.forEach { store.savePage(id, it) }
                store.saveMeta(meta)
                saved = true
                meta
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } finally {
                if (!saved) store.delete(id)
            }
        }

    suspend fun prepareImages(id: Long, uris: List<Uri>) = preparePages(id) { write ->
        for (u in uris.take(MAX_IMPORT)) {
            currentCoroutineContext().ensureActive()
            pageFromImage(u)?.let { write(it.first, it.second) }
        }
    }

    suspend fun preparePdf(id: Long, uri: Uri) = preparePages(id) { write ->
        context.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
            PdfRenderer(fd).use { pdf ->
                require(pdf.pageCount in 1..MAX_PDF_PAGES)
                for (i in 0 until pdf.pageCount) {
                    currentCoroutineContext().ensureActive()
                    pdf.openPage(i).use { pg ->
                        require(pg.width > 0 && pg.height > 0)
                        val scale = minOf(PDF_WIDTH.toFloat() / pg.width, 3200f / pg.height)
                        val w = (pg.width * scale).toInt().coerceIn(1, PDF_WIDTH)
                        val h = (pg.height * scale).toInt().coerceIn(1, 3200)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        try {
                            bmp.eraseColor(Color.WHITE)
                            pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val page = InkPage(store.newId(), Paper.BLANK, null, PAGE_W * h / w)
                            write(withName(page), ImageUtils.toJpeg(bmp, 88))
                        } finally {
                            bmp.recycle()
                        }
                    }
                }
            }
        }
    }

    /** Держим в памяти один JPEG, даже когда в PDF много страниц. */
    private suspend fun preparePages(
        id: Long,
        decode: suspend ((InkPage, ByteArray) -> Unit) -> Unit,
    ): List<InkPage> = withContext(Dispatchers.IO) {
        val pages = ArrayList<InkPage>()
        var complete = false
        try {
            decode { page, bytes ->
                pages.add(page)
                val file = store.background(id, requireNotNull(page.background))
                file.parentFile?.mkdirs()
                file.writeBytes(bytes)
            }
            complete = true
            pages
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        } catch (_: OutOfMemoryError) {
            emptyList()
        } finally {
            if (!complete) pages.forEach { store.deletePageFiles(id, it.id) }
        }
    }

    private fun pageFromImage(uri: Uri): Pair<InkPage, ByteArray>? = runCatching {
        val src = ImageDecoder.createSource(context.contentResolver, uri)
        val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val k = minOf(1f, MAX_SIDE.toFloat() / max(w, h))
            if (k < 1f) decoder.setTargetSize((w * k).toInt().coerceAtLeast(1), (h * k).toInt().coerceAtLeast(1))
        }
        try {
            if (bmp.width <= 0 || bmp.height <= 0) return@runCatching null
            val page = InkPage(store.newId(), Paper.BLANK, null, PAGE_W * bmp.height / bmp.width)
            withName(page) to ImageUtils.toJpeg(bmp, 88)
        } finally {
            bmp.recycle()
        }
    }.getOrNull()

    /** У страницы с подложкой имя файла подложки — по её id. */
    private fun withName(p: InkPage) = InkPage(p.id, p.paper, NotebookStore.backgroundName(p.id), p.height, p.strokes)

    fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    /** Куда камера кладёт снимок (через FileProvider). */
    fun cameraFile(): File = File(context.cacheDir, "camera").apply { mkdirs() }.let { File(it, "shot_${System.currentTimeMillis()}.jpg") }

    companion object {
        private const val MAX_SIDE = 2400
        private const val MAX_SNIPPET_SIDE = 1200
        private const val PDF_WIDTH = 1600
        private const val MAX_IMPORT = 30
        const val MAX_PDF_PAGES = 200
    }
}
