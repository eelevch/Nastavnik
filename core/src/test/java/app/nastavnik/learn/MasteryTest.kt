package app.nastavnik.learn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MasteryTest {
    private val day = 24 * 3_600_000L

    @Test
    fun bktUpdatesAndWeightScaling() {
        val now = 1_000_000L
        val afterRight = Mastery.update(null, "linear_equations", correct = true, now = now, weight = 1.0)
        assertTrue(afterRight.p > Mastery.PRIOR)
        assertEquals(1, afterRight.attempts)
        assertEquals(1, afterRight.correct)

        val afterHalfRight = Mastery.update(null, "linear_equations", correct = true, now = now, weight = 0.5)
        assertTrue(afterHalfRight.p > Mastery.PRIOR && afterHalfRight.p < afterRight.p)

        val afterWrong = Mastery.update(afterRight, "linear_equations", correct = false, now = now + 1000L)
        assertTrue(afterWrong.p < afterRight.p)
    }

    @Test
    fun exponentialDecayTowardPrior() {
        val t0 = 10_000_000L
        val high = TopicState("powers", p = 0.90, attempts = 5, correct = 5, lastAt = t0)
        val after30Days = Mastery.decayed(high, t0 + 30 * day)
        // Через период полураспада 30 дней: 0.30 + (0.90 - 0.30) * 0.5 = 0.60
        assertEquals(0.60, after30Days, 1e-3)
        assertEquals(TopicStatus.LEARNING, Mastery.status(high, t0 + 30 * day))
        assertEquals(TopicStatus.MASTERED, Mastery.status(high, t0))
        assertEquals(TopicStatus.NO_DATA, Mastery.status(null, t0))
    }

    @Test
    fun masteredRequiresAtLeastThreeCorrectAnswers() {
        val t0 = 2_000_000L
        val afterOne = Mastery.update(Mastery.initial("fractions"), "fractions", correct = true, now = t0)
        assertEquals(TopicStatus.LEARNING, Mastery.status(afterOne, t0))

        val afterTwo = Mastery.update(afterOne, "fractions", correct = true, now = t0 + 1_000L)
        assertEquals(TopicStatus.LEARNING, Mastery.status(afterTwo, t0 + 1_000L))

        val afterThree = Mastery.update(afterTwo, "fractions", correct = true, now = t0 + 2_000L)
        assertEquals(TopicStatus.MASTERED, Mastery.status(afterThree, t0 + 2_000L))
    }

    @Test
    fun gapTracerFindsNearestBlockersFirst() {
        val now = 5_000_000L
        val states = mapOf(
            "linear_equations" to TopicState("linear_equations", p = 0.25, attempts = 2, correct = 0, lastAt = now),
            "fractions" to TopicState("fractions", p = 0.30, attempts = 2, correct = 0, lastAt = now),
            "roots_radicals" to TopicState("roots_radicals", p = 0.85, attempts = 3, correct = 3, lastAt = now),
        )
        // Для quadratic_equations: linear_equations на глубине 1, fractions на глубине 3 (через algebraic_expressions)
        val blockers = GapTracer.blockers("quadratic_equations", states, now)
        val ids = blockers.map { it.id }
        assertTrue("Expected linear_equations in $ids", "linear_equations" in ids)
        assertTrue("Expected fractions in $ids", "fractions" in ids)
        assertTrue("linear_equations should appear before deeper fractions", ids.indexOf("linear_equations") < ids.indexOf("fractions"))
        assertTrue("Mastered roots_radicals must not be a blocker", "roots_radicals" !in ids)
    }
}
