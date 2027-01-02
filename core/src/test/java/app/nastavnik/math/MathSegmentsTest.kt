package app.nastavnik.math

import org.junit.Assert.assertEquals
import org.junit.Test

class MathSegmentsTest {
    @Test
    fun splitsSimpleFractionsInStatement() {
        val segs = mathSegments("Вычислите:\n3/4 + 1/6")
        assertEquals(
            listOf(
                MathSeg.Plain("Вычислите:\n"),
                MathSeg.Frac("3", "4"),
                MathSeg.Plain(" + "),
                MathSeg.Frac("1", "6"),
            ),
            segs,
        )
    }

    @Test
    fun keepsDivisionWithSpacesAsPlain() {
        val segs = mathSegments("x = 42 / 14")
        assertEquals(listOf(MathSeg.Plain("x = 42 / 14")), segs)
    }

    @Test
    fun supportsNegativeFractionWithUnicodeMinus() {
        val segs = mathSegments("−5/6")
        assertEquals(listOf(MathSeg.Frac("−5", "6")), segs)
    }

    @Test
    fun keepsDecimalUntouched() {
        val segs = mathSegments("0,5")
        assertEquals(listOf(MathSeg.Plain("0,5")), segs)
    }

    @Test
    fun matchesFractionBeforeSentencePeriodOrComma() {
        val segs = mathSegments("Получаем 8/20 + 25/20.")
        assertEquals(
            listOf(
                MathSeg.Plain("Получаем "),
                MathSeg.Frac("8", "20"),
                MathSeg.Plain(" + "),
                MathSeg.Frac("25", "20"),
                MathSeg.Plain("."),
            ),
            segs,
        )
        assertEquals(listOf(MathSeg.Plain("3/4,5")), mathSegments("3/4,5"))
    }
}
