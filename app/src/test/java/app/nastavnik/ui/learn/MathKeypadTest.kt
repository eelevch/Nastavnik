package app.nastavnik.ui.learn

import app.nastavnik.math.Answer
import app.nastavnik.math.Q
import org.junit.Assert.assertEquals
import org.junit.Test

class MathKeypadTest {
    @Test
    fun lastRowMatchesAnswerKind() {
        assertEquals(listOf(",", "0", "C"), keypadLastRow(Answer.Num(Q.of(5))))
        assertEquals(listOf(",", "0", "C"), keypadLastRow(Answer.Approx(3.14)))
        assertEquals(listOf(",", "0", "C"), keypadLastRow(Answer.ExprAns("2x + 1")))
        assertEquals(listOf(",", "0", ";", "∅"), keypadLastRow(Answer.NumSet(listOf(Q.of(1), Q.of(2)))))
        assertEquals(listOf(",", "0", ";", "C"), keypadLastRow(Answer.Point(Q.of(2), Q.of(-3))))
    }
}
