package app.nastavnik.learn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticTest {
    @Test
    fun wrongAnswerProbesPrerequisiteNext() {
        val diag = Diagnostic(grade = 9, seed = 42L, maxQuestions = 8)
        val first = diag.next()
        assertNotNull(first)
        diag.answer(correct = false)

        val second = diag.next()
        assertNotNull(second)
        // Второй вопрос должен быть предпосылкой первого (если у первого есть предпосылки с генераторами)
        val firstPrereqs = Curriculum.allPrereqs(first!!.topic.id)
        val hasGenPrereq = firstPrereqs.any { Curriculum.get(it)?.generators?.isNotEmpty() == true }
        if (hasGenPrereq) {
            assertTrue("Expected prereq of ${first.topic.id}, got ${second!!.topic.id}", second!!.topic.id in firstPrereqs)
        }
    }

    @Test
    fun completesWithinLimitAndProducesStates() {
        val diag = Diagnostic(grade = 9, seed = 7L, maxQuestions = 8)
        var count = 0
        while (!diag.isDone) {
            val item = diag.next() ?: break
            assertNotNull(item.genId)
            diag.answer(correct = count % 2 == 0)
            count++
        }
        assertTrue(count in 1..8)
        val states = diag.resultStates(now = 1_000_000L)
        assertTrue(states.isNotEmpty())
        assertTrue(states.any { it.p >= 0.70 })
        assertTrue(states.any { it.p <= 0.30 })
    }

    @Test
    fun allCorrectCreditsPrerequisites() {
        val diag = Diagnostic(grade = 11, seed = 13L, maxQuestions = 8)
        while (!diag.isDone) {
            diag.next() ?: break
            diag.answer(correct = true)
        }
        val states = diag.resultStates(now = 1_000_000L)
        assertTrue(states.all { it.p >= 0.70 })
        assertEquals(states.size, states.map { it.topicId }.distinct().size)
    }
}
