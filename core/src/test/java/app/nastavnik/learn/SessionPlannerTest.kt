package app.nastavnik.learn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionPlannerTest {
    @Test
    fun plansRechecksWeakBlockerAndStretch() {
        val now = 100_000_000L
        val states = mapOf(
            "quadratic_equations" to TopicState("quadratic_equations", p = 0.20, attempts = 3, correct = 0, lastAt = now),
            "linear_equations" to TopicState("linear_equations", p = 0.35, attempts = 2, correct = 0, lastAt = now),
            "fractions" to TopicState("fractions", p = 0.85, attempts = 4, correct = 4, lastAt = now),
        )
        val due = listOf(
            DueRecheck(1L, "powers", "powers", 1, 11L, now - 10_000L),
            DueRecheck(2L, "percents", "percent", 2, 22L, now - 5_000L),
            DueRecheck(3L, "fractions", "frac_ops", 1, 33L, now - 1_000L),
            DueRecheck(4L, "pythagoras", "pythagoras", 1, 44L, now + 50_000L), // ещё не наступило
        )

        val plan = SessionPlanner.plan(grade = 9, states = states, dueRechecks = due, now = now, sessionSeed = 77L)
        assertEquals(7, plan.size)

        val rechecks = plan.filter { it.reason == PlanReason.RECHECK }
        assertEquals(2, rechecks.size)
        assertEquals(listOf(1L, 2L), rechecks.map { it.recheckAttemptId })

        // quadratic_equations слабее всех, но заблокирована linear_equations -> тренируем linear_equations
        val weak = plan.filter { it.reason == PlanReason.WEAK }
        assertTrue(weak.isNotEmpty())
        assertTrue(weak.all { it.topicId == "linear_equations" })
        assertTrue(weak.all { it.level in 1..3 })
    }

    @Test
    fun staircaseAdjustsDifficulty() {
        assertEquals(1, SessionPlanner.nextLevel(1, correct = true, consecutiveCorrect = 1))
        assertEquals(2, SessionPlanner.nextLevel(1, correct = true, consecutiveCorrect = 2))
        assertEquals(3, SessionPlanner.nextLevel(2, correct = true, consecutiveCorrect = 2))
        assertEquals(3, SessionPlanner.nextLevel(3, correct = true, consecutiveCorrect = 3))
        assertEquals(2, SessionPlanner.nextLevel(3, correct = false, consecutiveCorrect = 0))
        assertEquals(1, SessionPlanner.nextLevel(1, correct = false, consecutiveCorrect = 0))
    }
}
