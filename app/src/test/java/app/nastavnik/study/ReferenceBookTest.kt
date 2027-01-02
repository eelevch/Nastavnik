package app.nastavnik.study

import org.junit.Assert.*
import org.junit.Test

class ReferenceBookTest {
    @Test fun validatesIdentifiersAndBoundsPages() {
        val book = ReferenceBook("a".repeat(64), "Анализ", ReferenceKind.PDF, 243, 0, 40L)
        assertTrue(book.valid)
        assertEquals(0, book.page(-3))
        assertEquals(242, book.page(800))
        assertEquals(87, book.page(87))
        assertTrue(book.copy(id = "hw-814abe19-fca").valid)
        assertFalse(book.copy(id = "hw-../../file").valid)
        assertFalse(book.copy(pages = 0).valid)
        assertFalse(book.copy(title = " ").valid)
        assertFalse(book.copy(bytes = 0).valid)
        assertEquals("Геометрия", ReferenceBook.cleanTitle("\n Геометрия \u0000"))
    }

    @Test fun decodeIsBoundedEvenForExtremePageAspectRatios() {
        val sides = listOf(10 to 15000, 20_000 to 13000, 1 to 1, Int.MAX_VALUE to 3, 900 to 2400)
        for ((w, h) in sides) {
            val (x, y) = ReferenceBook.dimensions(w, h, 3200, 1_700_000)
            assertTrue(x in 1..3200)
            assertTrue(y in 1..3200)
            assertTrue(x * y <= 1_700_000)
        }
        assertEquals(240 to 480, ReferenceBook.dimensions(1, 2, 480, 1_000_000))
    }

    @Test fun textIsLosslessAcrossUnicodeAndParagraphBreaks() {
        val text = "А".repeat(1799) + "📚" + "Пример\n".repeat(800)
        val pages = ReferenceBook.splitText(text)
        assertTrue(pages.size > 3)
        assertTrue(pages.all { it.length <= 1800 && !it.last().isHighSurrogate() })
        assertEquals(text, pages.joinToString(""))
        assertTrue(runCatching { ReferenceBook.splitText(" \n") }.isFailure)
        assertTrue(runCatching { ReferenceBook.splitText("abc\u0000abc") }.isFailure)
    }
}
