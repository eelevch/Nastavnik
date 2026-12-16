package app.nastavnik.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerCheckerTest {
    @Test
    fun numChecking() {
        val ans = Answer.Num(Q.of(-3, 2))
        assertEquals(Check.Correct, AnswerChecker.check(ans, "-1,5"))
        assertEquals(Check.Correct, AnswerChecker.check(ans, "Ответ: x = −3/2"))
        assertEquals(Check.Correct, AnswerChecker.check(ans, "-6/4"))
        assertEquals(Check.Wrong, AnswerChecker.check(ans, "1,5"))
        assertTrue(AnswerChecker.check(ans, "???") is Check.Unparsed)
    }

    @Test
    fun numSetOrderInsensitiveAndNoRoots() {
        val roots = Answer.NumSet(listOf(Q.of(-2), Q.of(5)))
        assertEquals(Check.Correct, AnswerChecker.check(roots, "5; -2"))
        assertEquals(Check.Correct, AnswerChecker.check(roots, "x1 = −2; x2 = 5"))
        assertEquals(Check.Correct, AnswerChecker.check(roots, "-2, 5"))
        assertEquals(Check.Wrong, AnswerChecker.check(roots, "5"))
        assertEquals(Check.Wrong, AnswerChecker.check(roots, "нет корней"))

        val decimalRoot = Answer.NumSet(listOf(Q.of(5, 2)))
        // Русская десятичная запятая 2,5 не должна разбиваться на два корня 2 и 5
        assertEquals(Check.Correct, AnswerChecker.check(decimalRoot, "2,5"))

        val empty = Answer.NumSet(emptyList())
        assertEquals(Check.Correct, AnswerChecker.check(empty, "нет"))
        assertEquals(Check.Correct, AnswerChecker.check(empty, "нет корней"))
        assertEquals(Check.Correct, AnswerChecker.check(empty, "∅"))
        assertEquals(Check.Wrong, AnswerChecker.check(empty, "0"))
    }

    @Test
    fun pointChecking() {
        val pt = Answer.Point(Q.of(2), Q.of(-3))
        assertEquals(Check.Correct, AnswerChecker.check(pt, "(2; -3)"))
        assertEquals(Check.Correct, AnswerChecker.check(pt, "2;-3"))
        assertEquals(Check.Correct, AnswerChecker.check(pt, "x=2, y=-3"))
        assertEquals(Check.Correct, AnswerChecker.check(pt, "y = −3; x = 2"))
        assertEquals(Check.Wrong, AnswerChecker.check(pt, "(-3; 2)"))
        assertTrue(AnswerChecker.check(pt, "2") is Check.Unparsed)
    }

    @Test
    fun approxAndExprChecking() {
        val approx = Answer.Approx(1.414, tol = 0.01)
        assertEquals(Check.Correct, AnswerChecker.check(approx, "√2"))
        assertEquals(Check.Correct, AnswerChecker.check(approx, "1,41"))
        assertEquals(Check.Wrong, AnswerChecker.check(approx, "1,5"))

        val expr = Answer.ExprAns("2x + 6", listOf("x"))
        assertEquals(Check.Correct, AnswerChecker.check(expr, "2(x + 3)"))
        assertEquals(Check.Correct, AnswerChecker.check(expr, "6 + 2*x"))
        // Кириллический «х» и префиксы производных «f'(x) =», «y' =»
        assertEquals(Check.Correct, AnswerChecker.check(expr, "2х + 6"))
        assertEquals(Check.Correct, AnswerChecker.check(expr, "f'(x) = 2x + 6"))
        assertEquals(Check.Correct, AnswerChecker.check(expr, "y' = 2·х + 6"))
        assertEquals(Check.Wrong, AnswerChecker.check(expr, "2x + 3"))

        val mixedAns = Answer.Num(Q.of(3, 2))
        assertEquals(Check.Correct, AnswerChecker.check(mixedAns, "1 1/2"))
    }
}
