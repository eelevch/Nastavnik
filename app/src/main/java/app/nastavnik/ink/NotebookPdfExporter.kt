package app.nastavnik.ink

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import app.nastavnik.notes.NoteStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Экспорт рукописного конспекта (тетради) в многостраничный PDF формата A4 («итог на листе»):
 * - каждая страница полностью рендерится тем же [PageDrawer], что рисует лист на экране,
 *   в единое чёткое растровое изображение печатного качества (~266 DPI, ширина 2200 px):
 *   бумага/разлиновка + подложка (фото/PDF) + полупрозрачный маркер (`BlendMode.MULTIPLY`)
 *   + печатный текст + сглаженные чернила ручки и фигур;
 * - итоговое изображение страницы потоково записывается в стандартный PDF 1.4 (`/Filter /DCTDecode`),
 *   а битмапы страницы и подложки сразу освобождаются — без утечек памяти, без дефектов `SkPDFDevice`
 *   и без «рассыпающихся» отдельных штрихов в сторонних просмотрщиках;
 * - копия сохраняется в `cacheDir/export/` (для `FileProvider`) и в `Documents/Конспекты/<Предмет>/`.
 */
object NotebookPdfExporter {

    const val A4_W_PT: Int = 595
    const val TARGET_RENDER_WIDTH_PX: Int = 2200
    const val MAX_RENDER_PIXELS: Int = 7_500_000
    private const val MAX_SIDE_PX: Int = 16_384
    private const val MAX_BG_SIDE: Int = 2400
    private const val JPEG_QUALITY: Int = 94
    private const val STALE_EXPORT_MS: Long = 24L * 60L * 60L * 1000L

    data class Result(
        val title: String,
        val file: File,
        val pageCount: Int,
        val sizeBytes: Long,
        val publicPath: String?,
        val publicError: String?,
    )

    /** Потокобезопасный снимок страниц перед фоновой генерацией PDF. */
    fun snapshotPages(pages: List<InkPage>): List<InkPage> =
        pages.map { it.snapshot() }

    /** Размер страницы PDF в типографских пунктах (ширина A4 = 595 pt, высота пропорциональна листу тетради). */
    fun pageSizePt(
        pageWidthUnits: Float = PAGE_W,
        pageHeightUnits: Float = A4_H,
        targetWidthPt: Int = A4_W_PT,
    ): Pair<Int, Int> {
        val safeW = pageWidthUnits.takeIf { it.isFinite() && it > 1f } ?: PAGE_W
        val safeH = pageHeightUnits.takeIf { it.isFinite() && it > 1f } ?: A4_H
        val wPt = targetWidthPt.coerceIn(72, 2400)
        val hPt = (wPt * (safeH / safeW)).roundToInt().coerceIn(84, 14_400)
        return wPt to hPt
    }

    /** Размер растрового холста страницы в пикселях (~266 DPI для A4 с защитой от OOM на длинных листах). */
    fun renderDimensionsPx(
        pageWidthUnits: Float = PAGE_W,
        pageHeightUnits: Float = A4_H,
        targetWidthPx: Int = TARGET_RENDER_WIDTH_PX,
        maxPixels: Int = MAX_RENDER_PIXELS,
    ): Pair<Int, Int> {
        val safeW = pageWidthUnits.takeIf { it.isFinite() && it > 1f } ?: PAGE_W
        val safeH = pageHeightUnits.takeIf { it.isFinite() && it > 1f } ?: A4_H
        val ratio = (safeH / safeW).coerceIn(0.05f, 40f)
        var w = targetWidthPx.coerceIn(200, 3200)
        var h = (w * ratio).roundToInt().coerceIn(1, MAX_SIDE_PX)
        if (w.toLong() * h.toLong() > maxPixels.toLong()) {
            w = sqrt(maxPixels.toDouble() / ratio).toInt().coerceIn(64, targetWidthPx)
            h = (w * ratio).roundToInt().coerceIn(1, MAX_SIDE_PX)
            if (w.toLong() * h.toLong() > maxPixels.toLong()) {
                w = (maxPixels / h).coerceAtLeast(64)
            }
        }
        return w to h
    }

    /** Безопасное имя PDF-файла конспекта. */
    fun exportFileName(title: String): String {
        val base = NoteStorage.sanitize(NoteStorage.plainTitle(title)).ifBlank { "Конспект" }.take(80).trim()
        return "$base.pdf"
    }

    /** Человекочитаемый размер PDF-файла. */
    fun formatSize(bytes: Long): String = when {
        bytes < 1024L -> "$bytes Б"
        bytes < 1024L * 1024L -> "${(bytes / 1024L).coerceAtLeast(1L)} КБ"
        else -> String.format(Locale.forLanguageTag("ru"), "%.1f МБ", bytes / (1024.0 * 1024.0))
    }

    suspend fun export(
        context: Context,
        notebooks: Notebooks,
        meta: NotebookMeta,
        pagesSnapshot: List<InkPage>? = null,
        publishToDocuments: Boolean = true,
    ): Result = withContext(Dispatchers.IO) {
        val pages = pagesSnapshot ?: notebooks.store.loadPages(meta)
        if (pages.isEmpty()) {
            throw IllegalStateException("В конспекте нет страниц для экспорта.")
        }

        val exportDir = File(context.cacheDir, "export").apply { mkdirs() }
        cleanupStaleExports(exportDir)

        val outFile = File(exportDir, exportFileName(meta.title))
        val tmpFile = File(exportDir, ".export_${meta.id}_${System.nanoTime()}.pdf.tmp")

        val drawer = PageDrawer().apply { dark = false }
        val docTitle = NoteStorage.plainTitle(meta.title).ifBlank { "Конспект" }
        try {
            BufferedOutputStream(FileOutputStream(tmpFile), 64 * 1024).use { bos ->
                val writer = StreamingJpegPdfWriter(bos, documentTitle = docTitle)
                pages.forEachIndexed { pageIndex, page ->
                    currentCoroutineContext().ensureActive()
                    val cb = if (page.infinite) page.contentBounds() else null
                    val pad = 72f
                    val originX = if (page.infinite) (cb?.get(0)?.minus(pad) ?: 0f) else 0f
                    val originY = if (page.infinite) (cb?.get(1)?.minus(pad) ?: 0f) else 0f
                    val pageW = if (page.infinite) ((cb?.let { it[2] - it[0] + pad * 2f } ?: PAGE_W).coerceAtLeast(PAGE_W * 0.6f)) else PAGE_W
                    val pageH = if (page.infinite) ((cb?.let { it[3] - it[1] + pad * 2f } ?: A4_H).coerceAtLeast(PAGE_W * 0.6f)) else page.height
                    val (wPt, hPt) = pageSizePt(pageW, pageH, A4_W_PT)
                    val (wPx, hPx) = renderDimensionsPx(pageW, pageH)
                    val bg = if (page.infinite) null else decodePrintBackground(notebooks.store, meta.id, page.background)
                    val snipBmps = decodeSnippetBitmaps(notebooks.store, meta.id, page.snippets)
                    val pageBmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
                    val jpegBytes = try {
                        val canvas = Canvas(pageBmp)
                        val scale = wPx.toFloat() / pageW
                        canvas.save()
                        canvas.scale(scale, scale)
                        if (page.infinite) canvas.translate(-originX, -originY)
                        drawer.drawPage(
                            c = canvas,
                            paper = page.paper,
                            pageHeight = pageH,
                            strokes = page.strokes,
                            texts = page.texts,
                            background = bg,
                            visible = if (page.infinite) android.graphics.RectF(originX, originY, originX + pageW, originY + pageH) else null,
                            infinite = page.infinite,
                            snippets = page.snippets,
                            snippetBitmaps = snipBmps,
                        )
                        canvas.restore()
                        val baos = ByteArrayOutputStream(256 * 1024)
                        if (!pageBmp.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, baos)) {
                            throw IllegalStateException("Не удалось закодировать страницу конспекта.")
                        }
                        baos.toByteArray()
                    } finally {
                        pageBmp.recycle()
                        bg?.recycle()
                        snipBmps.values.forEach { if (!it.isRecycled) it.recycle() }
                    }
                    writer.addJpegPage(
                        jpegBytes = jpegBytes,
                        imageWidthPx = wPx,
                        imageHeightPx = hPx,
                        pageWidthPt = wPt,
                        pageHeightPt = hPt,
                        bookmarkTitle = "Страница ${pageIndex + 1}",
                    )
                }
                writer.finish()
            }
        } catch (e: Throwable) {
            runCatching { tmpFile.delete() }
            throw e
        }

        if (outFile.exists()) {
            outFile.delete()
        }
        if (!tmpFile.renameTo(outFile)) {
            tmpFile.copyTo(outFile, overwrite = true)
            tmpFile.delete()
        }

        val published = if (publishToDocuments) {
            NoteStorage(context).publish(
                pdf = outFile,
                pngs = emptyList(),
                subject = meta.subject.ifBlank { "Тетради" },
                title = meta.title,
            )
        } else {
            NoteStorage.Published(null, null, null)
        }

        Result(
            title = meta.title,
            file = outFile,
            pageCount = pages.size,
            sizeBytes = outFile.length(),
            publicPath = published.publicPath,
            publicError = published.error,
        )
    }

    private fun decodePrintBackground(store: NotebookStore, notebookId: Long, bgName: String?): Bitmap? {
        if (bgName.isNullOrBlank()) return null
        val f = store.background(notebookId, bgName)
        if (!f.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_BG_SIDE) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(f.path, opts)
    }

    private fun decodeSnippetBitmaps(store: NotebookStore, notebookId: Long, snippets: List<PageSnippet>): Map<String, Bitmap> {
        if (snippets.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, Bitmap>(snippets.size)
        for (sn in snippets) {
            if (sn.fileName in out) continue
            val f = store.snippetFile(notebookId, sn.fileName)
            if (!f.exists()) continue
            runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull()?.let { out[sn.fileName] = it }
        }
        return out
    }

    private fun cleanupStaleExports(dir: File, now: Long = System.currentTimeMillis()) {
        dir.listFiles()?.forEach { f ->
            if (f.isFile && (f.name.endsWith(".pdf") || f.name.endsWith(".pdf.tmp")) && now - f.lastModified() > STALE_EXPORT_MS) {
                runCatching { f.delete() }
            }
        }
    }
}

/**
 * Потоковый генератор стандартного PDF 1.4 (`ISO 32000-1`) из готовых JPEG-страниц (`/Filter /DCTDecode`).
 * Не держит страницы в оперативной памяти: каждую страницу сразу дописывает в поток, фиксируя точные
 * байтовые смещения для таблицы `xref`. Работает в чистой JVM и покрыт юнит-тестами.
 */
internal class StreamingJpegPdfWriter(
    private val out: OutputStream,
    private val documentTitle: String? = null,
    private val creator: String = "Наставник",
) {
    private var bytesWritten: Long = 0L
    private var nextObjId: Int = 3 // 1 = Catalog, 2 = Pages
    private val offsets = LinkedHashMap<Int, Long>()
    private val pageObjIds = ArrayList<Int>()
    private val bookmarks = ArrayList<Pair<Int, String>>()
    private var finished = false

    init {
        writeAscii("%PDF-1.4\n")
        // Стандартный бинарный комментарий PDF (4 байта > 127), чтобы программы считали файл бинарным.
        writeRaw(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))
    }

    fun addJpegPage(
        jpegBytes: ByteArray,
        imageWidthPx: Int,
        imageHeightPx: Int,
        pageWidthPt: Int,
        pageHeightPt: Int,
        bookmarkTitle: String? = null,
    ) {
        check(!finished) { "PDF уже завершён." }
        require(jpegBytes.isNotEmpty()) { "Пустое изображение страницы." }
        require(imageWidthPx > 0 && imageHeightPx > 0) { "Некорректный размер изображения." }
        require(pageWidthPt > 0 && pageHeightPt > 0) { "Некорректный размер страницы PDF." }

        val imgObjId = nextObjId++
        val contentObjId = nextObjId++
        val pageObjId = nextObjId++

        // 1. Image XObject (сырой JPEG без повторного перекодирования)
        offsets[imgObjId] = bytesWritten
        writeAscii(
            "$imgObjId 0 obj\n" +
                "<< /Type /XObject /Subtype /Image " +
                "/Width $imageWidthPx /Height $imageHeightPx " +
                "/ColorSpace /DeviceRGB /BitsPerComponent 8 " +
                "/Filter /DCTDecode /Length ${jpegBytes.size} >>\n" +
                "stream\n",
        )
        writeRaw(jpegBytes)
        writeAscii("\nendstream\nendobj\n")

        // 2. Content stream: растянуть картинку ровно на всю страницу (0,0)-(pageWidthPt,pageHeightPt)
        val cmdBytes = "q\n$pageWidthPt 0 0 $pageHeightPt 0 0 cm\n/Im0 Do\nQ\n".toByteArray(Charsets.US_ASCII)
        offsets[contentObjId] = bytesWritten
        writeAscii("$contentObjId 0 obj\n<< /Length ${cmdBytes.size} >>\nstream\n")
        writeRaw(cmdBytes)
        writeAscii("endstream\nendobj\n")

        // 3. Page dictionary
        offsets[pageObjId] = bytesWritten
        writeAscii(
            "$pageObjId 0 obj\n" +
                "<< /Type /Page /Parent 2 0 R " +
                "/MediaBox [0 0 $pageWidthPt $pageHeightPt] " +
                "/Resources << /ProcSet [/PDF /ImageC] /XObject << /Im0 $imgObjId 0 R >> >> " +
                "/Contents $contentObjId 0 R >>\n" +
                "endobj\n",
        )
        pageObjIds += pageObjId
        bookmarkTitle?.trim()?.takeIf { it.isNotEmpty() }?.let { bookmarks += pageObjId to it }
    }

    fun finish() {
        check(!finished) { "PDF уже завершён." }
        check(pageObjIds.isNotEmpty()) { "Нельзя завершить PDF без страниц." }
        finished = true

        // Optional Outlines (PDF table of contents / page bookmarks)
        val outlinesRootId: Int? = if (bookmarks.isNotEmpty()) {
            val rootId = nextObjId++
            val itemIds = bookmarks.map { nextObjId++ }
            offsets[rootId] = bytesWritten
            writeAscii(
                "$rootId 0 obj\n" +
                    "<< /Type /Outlines /First ${itemIds.first()} 0 R /Last ${itemIds.last()} 0 R /Count ${itemIds.size} >>\n" +
                    "endobj\n",
            )
            bookmarks.forEachIndexed { idx, (pageId, title) ->
                val objId = itemIds[idx]
                val prevPart = if (idx > 0) " /Prev ${itemIds[idx - 1]} 0 R" else ""
                val nextPart = if (idx < itemIds.lastIndex) " /Next ${itemIds[idx + 1]} 0 R" else ""
                offsets[objId] = bytesWritten
                writeAscii(
                    "$objId 0 obj\n" +
                        "<< /Title ${pdfUtf16Hex(title)} /Parent $rootId 0 R$prevPart$nextPart /Dest [$pageId 0 R /Fit] >>\n" +
                        "endobj\n",
                )
            }
            rootId
        } else {
            null
        }

        // Optional Document Info dictionary (UTF-16BE BOM hex supports Cyrillic cleanly in all PDF readers)
        val cleanTitle = documentTitle?.trim()?.takeIf { it.isNotEmpty() }
        val infoObjId: Int? = if (cleanTitle != null) {
            val id = nextObjId++
            offsets[id] = bytesWritten
            writeAscii(
                "$id 0 obj\n" +
                    "<< /Title ${pdfUtf16Hex(cleanTitle)} /Creator ${pdfUtf16Hex(creator)} >>\n" +
                    "endobj\n",
            )
            id
        } else {
            null
        }

        // Catalog (1 0 obj)
        val outlinesRef = outlinesRootId?.let { " /Outlines $it 0 R /PageMode /UseOutlines" }.orEmpty()
        offsets[1] = bytesWritten
        writeAscii("1 0 obj\n<< /Type /Catalog /Pages 2 0 R$outlinesRef >>\nendobj\n")

        // Pages tree (2 0 obj)
        val kids = pageObjIds.joinToString(" ") { "$it 0 R" }
        offsets[2] = bytesWritten
        writeAscii("2 0 obj\n<< /Type /Pages /Kids [ $kids ] /Count ${pageObjIds.size} >>\nendobj\n")

        val totalObjects = nextObjId // IDs: 1..(nextObjId - 1)
        val xrefOffset = bytesWritten
        writeAscii("xref\n0 $totalObjects\n")
        writeAscii("0000000000 65535 f \n")
        for (id in 1 until totalObjects) {
            val off = offsets[id] ?: error("Отсутствует смещение для объекта PDF #$id")
            writeAscii(String.format(Locale.US, "%010d 00000 n \n", off))
        }
        val infoRef = infoObjId?.let { " /Info $it 0 R" }.orEmpty()
        writeAscii(
            "trailer\n" +
                "<< /Size $totalObjects /Root 1 0 R$infoRef >>\n" +
                "startxref\n" +
                "$xrefOffset\n" +
                "%%EOF\n",
        )
        out.flush()
    }

    private fun pdfUtf16Hex(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_16BE)
        val sb = StringBuilder(6 + bytes.size * 2)
        sb.append("<FEFF")
        for (b in bytes) {
            sb.append(String.format(Locale.US, "%02X", b.toInt() and 0xFF))
        }
        sb.append('>')
        return sb.toString()
    }

    private fun writeAscii(s: String) {
        writeRaw(s.toByteArray(Charsets.US_ASCII))
    }

    private fun writeRaw(bytes: ByteArray) {
        out.write(bytes)
        bytesWritten += bytes.size
    }
}
