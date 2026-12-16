package app.nastavnik.ink

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfDocument
import app.nastavnik.notes.NoteStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Векторный экспорт рукописного конспекта (тетради) в многостраничный PDF формата A4:
 * - разлиновка бумаги (клетка, линейка, точки), рукописные штрихи ручки, маркера, фигуры и печатные блоки текста
 *   рисуются векторными командами в [PdfDocument] без потери чёткости при любом увеличении;
 * - подложки страниц (фото или страницы импортированного PDF) декодируются по одной в высоком разрешении
 *   и освобождаются сразу после записи страницы, чтобы не расходовать лишнюю память на больших тетрадях;
 * - результат сохраняется в `cacheDir/export/` (для отправки через `FileProvider`) и публикуется
 *   в `Documents/Конспекты/<Предмет>/` через [NoteStorage].
 */
object NotebookPdfExporter {

    const val A4_W_PT: Int = 595
    private const val MAX_BG_SIDE: Int = 2200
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
        pages.map { p ->
            InkPage(
                id = p.id,
                paper = p.paper,
                background = p.background,
                height = p.height,
                strokes = ArrayList(p.strokes),
                texts = ArrayList(p.texts),
            )
        }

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
        val pdf = PdfDocument()
        try {
            for ((index, page) in pages.withIndex()) {
                val (wPt, hPt) = pageSizePt(PAGE_W, page.height, A4_W_PT)
                val info = PdfDocument.PageInfo.Builder(wPt, hPt, index + 1).create()
                val pdfPage = pdf.startPage(info)
                val bg = decodePrintBackground(notebooks.store, meta.id, page.background)
                try {
                    val scale = wPt.toFloat() / PAGE_W
                    pdfPage.canvas.save()
                    pdfPage.canvas.scale(scale, scale)
                    drawer.drawPage(
                        c = pdfPage.canvas,
                        paper = page.paper,
                        pageHeight = page.height,
                        strokes = page.strokes,
                        texts = page.texts,
                        background = bg,
                    )
                    pdfPage.canvas.restore()
                } finally {
                    pdf.finishPage(pdfPage)
                    bg?.recycle()
                }
            }
            FileOutputStream(tmpFile).use { out -> pdf.writeTo(out) }
        } catch (e: Throwable) {
            runCatching { tmpFile.delete() }
            throw e
        } finally {
            pdf.close()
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

    private fun cleanupStaleExports(dir: File, now: Long = System.currentTimeMillis()) {
        dir.listFiles()?.forEach { f ->
            if (f.isFile && (f.name.endsWith(".pdf") || f.name.endsWith(".pdf.tmp")) && now - f.lastModified() > STALE_EXPORT_MS) {
                runCatching { f.delete() }
            }
        }
    }
}
