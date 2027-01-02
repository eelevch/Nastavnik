package app.nastavnik.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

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
    fun renderDimensionsPxProvidesPrintResolutionAndCapsHugePages() {
        val (wA4, hA4) = NotebookPdfExporter.renderDimensionsPx(PAGE_W, A4_H)
        assertEquals(2200, wA4)
        assertEquals(3111, hA4)
        assertTrue(wA4.toLong() * hA4.toLong() <= NotebookPdfExporter.MAX_RENDER_PIXELS.toLong())

        val (wLong, hLong) = NotebookPdfExporter.renderDimensionsPx(1000f, 8000f)
        assertTrue(wLong >= 400)
        assertTrue(wLong.toLong() * hLong.toLong() <= NotebookPdfExporter.MAX_RENDER_PIXELS.toLong() + 10_000L)

        val (wUltra, hUltra) = NotebookPdfExporter.renderDimensionsPx(1000f, 100_000f)
        assertTrue(wUltra in 1..16_384)
        assertTrue(hUltra in 1..16_384)
        assertTrue(wUltra.toLong() * hUltra.toLong() <= NotebookPdfExporter.MAX_RENDER_PIXELS.toLong())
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

    @Test
    fun streamingJpegPdfWriterProducesExactXrefOffsetsAndIsoStructure() {
        val fakeJpeg1 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02, 0xFF.toByte(), 0xD9.toByte())
        val fakeJpeg2 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x03, 0x04, 0x05, 0xFF.toByte(), 0xD9.toByte())

        val baos = ByteArrayOutputStream()
        val writer = StreamingJpegPdfWriter(baos)
        writer.addJpegPage(fakeJpeg1, 2200, 3111, 595, 841)
        writer.addJpegPage(fakeJpeg2, 2200, 1238, 595, 335)
        writer.finish()

        val bytes = baos.toByteArray()
        val text = String(bytes, Charsets.ISO_8859_1)

        assertTrue(text.startsWith("%PDF-1.4\n"))
        assertTrue(text.endsWith("%%EOF\n"))
        assertTrue(text.contains("/Count 2"))
        assertTrue(text.contains("/Kids [ 5 0 R 8 0 R ]"))
        assertTrue(text.contains("/Filter /DCTDecode"))
        assertTrue(text.contains("/MediaBox [0 0 595 841]"))
        assertTrue(text.contains("/MediaBox [0 0 595 335]"))

        // Verify startxref points directly to "xref\n" and every xref entry offset matches "<id> 0 obj\n"
        val startXrefMatch = Regex("""startxref\n(\d+)\n%%EOF\n$""").find(text)
        assertTrue("Missing startxref footer", startXrefMatch != null)
        val xrefPos = startXrefMatch!!.groupValues[1].toInt()
        assertEquals("xref\n", text.substring(xrefPos, xrefPos + 5))

        val xrefBlock = text.substring(xrefPos).lines()
        assertEquals("0 9", xrefBlock[1])
        assertEquals("0000000000 65535 f ", xrefBlock[2])
        for (objId in 1..8) {
            val entry = xrefBlock[2 + objId]
            assertEquals("xref entry must be 19 chars before \\n", 19, entry.length)
            val off = entry.substring(0, 10).toInt()
            val expectedPrefix = "$objId 0 obj\n"
            assertEquals("Exact byte offset mismatch for obj #$objId", expectedPrefix, text.substring(off, off + expectedPrefix.length))
        }
    }

    @Test
    fun streamingJpegPdfWriterWritesCyrillicInfoAndPageOutlines() {
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0xFF.toByte(), 0xD9.toByte())
        val baos = ByteArrayOutputStream()
        val writer = StreamingJpegPdfWriter(baos, documentTitle = "Матанализ · Лекция 1")
        writer.addJpegPage(fakeJpeg, 2200, 3111, 595, 841, bookmarkTitle = "Страница 1")
        writer.addJpegPage(fakeJpeg, 2200, 3111, 595, 841, bookmarkTitle = "Страница 2")
        writer.finish()

        val text = String(baos.toByteArray(), Charsets.ISO_8859_1)
        assertTrue(text.contains("/Type /Outlines /First 10 0 R /Last 11 0 R /Count 2"))
        assertTrue(text.contains("/Outlines 9 0 R /PageMode /UseOutlines"))
        assertTrue(text.contains("/Dest [5 0 R /Fit]"))
        assertTrue(text.contains("/Dest [8 0 R /Fit]"))
        assertTrue(text.contains("/Next 11 0 R"))
        assertTrue(text.contains("/Prev 10 0 R"))
        assertTrue(text.contains("/Info 12 0 R"))
        assertTrue(text.contains("<FEFF"))

        val startXrefMatch = Regex("""startxref\n(\d+)\n%%EOF\n$""").find(text)
        assertTrue(startXrefMatch != null)
        val xrefPos = startXrefMatch!!.groupValues[1].toInt()
        val xrefBlock = text.substring(xrefPos).lines()
        assertEquals("0 13", xrefBlock[1])
        for (objId in 1..12) {
            val off = xrefBlock[2 + objId].substring(0, 10).toInt()
            val expectedPrefix = "$objId 0 obj\n"
            assertEquals("Exact byte offset mismatch for obj #$objId", expectedPrefix, text.substring(off, off + expectedPrefix.length))
        }
    }
}
