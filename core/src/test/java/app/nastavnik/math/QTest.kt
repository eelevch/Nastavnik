package app.nastavnik.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QTest {
    @Test
    fun normalizationAndArithmetic() {
        assertEquals(Q.of(1, 2), Q.of(6, 12))
        assertEquals(Q.of(-3, 4), Q.of(6, -8))
        assertEquals(Q.ZERO, Q.of(0, -5))
        assertTrue(Q.of(10, 5).isInteger)
        assertFalse(Q.of(3, 4).isInteger)

        assertEquals(Q.of(5, 6), Q.of(1, 2) + Q.of(1, 3))
        assertEquals(Q.of(-1, 6), Q.of(1, 3) - Q.of(1, 2))
        assertEquals(Q.of(2, 5), Q.of(4, 3) * Q.of(3, 10))
        assertEquals(Q.of(9, 4), Q.of(3, 2) / Q.of(2, 3))
        assertEquals(Q.of(9, 4), Q.of(2, 3).pow(-2))
        assertEquals(Q.ONE, Q.of(-7, 3).pow(0))
    }

    @Test
    fun parsingAndDisplay() {
        assertEquals(Q.of(3, 4), Q.parse("3/4"))
        assertEquals(Q.of(3, 4), Q.parse("0,75"))
        assertEquals(Q.of(3, 4), Q.parse("0.75"))
        assertEquals(Q.of(-5, 2), Q.parse("−2,5"))
        assertEquals(Q.of(-5, 2), Q.parse("–2.5"))
        assertEquals(Q.of(-7), Q.parse(" -7 "))
        assertEquals("−3/4", Q.of(-3, 4).display())
        assertEquals("−0,75", Q.of(-3, 4).displayDecimalIfFinite())
        assertEquals("1/3", Q.of(1, 3).displayDecimalIfFinite())

        assertNull(Q.parse(""))
        assertNull(Q.parse("1/0"))
        assertNull(Q.parse("1/2/3"))
        assertNull(Q.parse("abc"))

        // Смешанные дроби «1 1/2», «−2 3/4» и защита от склейки «1 2» -> 12
        assertEquals(Q.of(3, 2), Q.parse("1 1/2"))
        assertEquals(Q.of(3, 2), Q.parse("  1\u00A01/2 "))
        assertEquals(Q.of(-11, 4), Q.parse("−2 3/4"))
        assertEquals(Q.of(-11, 4), Q.parse("-2 3/4"))
        assertNull(Q.parse("1 1/0"))
        assertNull(Q.parse("1 2"))
        assertNull(Q.parse("1 2 3"))
    }
}
