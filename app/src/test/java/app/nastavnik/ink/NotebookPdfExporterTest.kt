package app.nastavnik.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotebookPdfExporterTest {

    @Test
    fun pageSizePtPreservesStandardAndCustomAspectRatios() {
        val (wA4, hA4) = NotebookPdfExporter.pageSizePt(PAGE_W, A4_H)
        assertEquals(595, wA4)
        assertEquals(841, hA4)

        val (wSlide, hSlide) = NotebookPdfExporter.pageSizePt(1000f, 562.5f)
        assertEquals(595, wSlide)
        assertEquals(335, hSlide)

        val (wTall, hTall) = NotebookPdfExporter.pageSizePt(1000f, 2000f)
        assertEquals(595, wTall)
        assertEquals(1190, hTall)

        val (wFallback, hFallback) = NotebookPdfExporter.pageSizePt(Float.NaN, -10f)
        assertEquals(595, wFallback)
        assertEquals(841, hFallback)
    }

    @Test
    fun exportFileNameSanitizesLatexAndIllegalCharacters() {
        assertEquals("Конспект.pdf", NotebookPdfExporter.exportFileName("   "))
        assertEquals("Матанализ Предел 1∕x.pdf", NotebookPdfExporter.exportFileName("""Матанализ: Предел $\frac{1}{x}$?"""))
        val veryLong = "Лекция ".repeat(30)
        val out = NotebookPdfExporter.exportFileName(veryLong)
        assertTrue(out.endsWith(".pdf"))
        assertTrue(out.length <= 84)
    }

    @Test
    fun formatSizeFormatsBytesKilobytesAndMegabytes() {
        assertEquals("512 Б", NotebookPdfExporter.formatSize(512))
        assertEquals("1 КБ", NotebookPdfExporter.formatSize(1024))
        assertEquals("417 КБ", NotebookPdfExporter.formatSize(417 * 1024L))
        assertEquals("2,5 МБ", NotebookPdfExporter.formatSize((2.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun snapshotPagesIsolatesConcurrentUiMutations() {
        val stroke1 = Stroke(Tool.PEN, 0xFF112233.toInt(), 3.2f, floatArrayOf(10f, 20f, 0.5f, 40f, 50f, 0.6f))
        val text1 = TextBox(30f, 40f, 200f, "Дано: f(x)", 24f, 0xFF000000.toInt())
        val livePage = InkPage(
            id = 42L,
            paper = Paper.GRID,
            background = null,
            height = A4_H,
            strokes = mutableListOf(stroke1),
            texts = mutableListOf(text1),
        )

        val snap = NotebookPdfExporter.snapshotPages(listOf(livePage))
        livePage.strokes.clear()
        livePage.texts.clear()

        assertEquals(1, snap.size)
        assertEquals(1, snap[0].strokes.size)
        assertEquals(1, snap[0].texts.size)
        assertEquals("Дано: f(x)", snap[0].texts[0].text)
    }
}
