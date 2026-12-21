package app.nastavnik.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

class ExprTest {
    @Test
    fun arithmeticAndImplicitMultiplication() {
        assertEquals(Q.of(14), Expr.parse("2 + 3 * 4").evalExact())
        assertEquals(Q.of(20), Expr.parse("(2 + 3) * 4").evalExact())
        assertEquals(Q.of(7, 2), Expr.parse("3,5").evalExact())
        assertEquals(Q.of(-9), Expr.parse("−3²").evalExact())
        assertEquals(Q.of(9), Expr.parse("(−3)²").evalExact())
        assertEquals(Q.of(8), Expr.parse("2³").evalExact())
        assertEquals(Q.of(5), Expr.parse("√25").evalExact())
        assertEquals(Q.of(6), Expr.parse("2·3").evalExact())
        assertEquals(Q.of(4), Expr.parse("12 : 3").evalExact())

        val e1 = Expr.parse("2x + 3(x - 1)")
        assertEquals(Q.of(17), e1.evalExact(mapOf("x" to Q.of(4))))

        val e2 = Expr.parse("x(x - 1)")
        assertEquals(Q.of(12), e2.evalExact(mapOf("x" to Q.of(4))))
    }

    @Test
    fun functionsAndConstants() {
        assertEquals(PI, Expr.parse("π").evalDouble(), 1e-9)
        assertEquals(sqrt(2.0), Expr.parse("sqrt(2)").evalDouble(), 1e-9)
        assertEquals(1.0, Expr.parse("sin(π/2)").evalDouble(), 1e-9)
        assertEquals(1.0, Expr.parse("cos(0)").evalDouble(), 1e-9)
        assertEquals(0.0, Expr.parse("ln(1)").evalDouble(), 1e-9)
        assertEquals(2.0, Expr.parse("log(100)").evalDouble(), 1e-9)
    }

    @Test
    fun russianErrorsOnBadInput() {
        val cases = listOf("", "(2 + 3", "2 + )", "2 @ 3")
        for (c in cases) {
            var caught: ExprParseException? = null
            try {
                Expr.parse(c)
            } catch (e: ExprParseException) {
                caught = e
            }
            assertTrue("Expected ExprParseException for '$c'", caught != null)
            assertTrue("Expected Russian message for '$c': ${caught!!.message}", caught.message!!.any { it in 'а'..'я' || it in 'А'..'Я' })
        }
    }
}
