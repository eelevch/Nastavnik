package app.nastavnik.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskBankTest {
    @Test
    fun allTwelveGeneratorsAcross500Seeds() {
        assertEquals(12, TaskBank.all.size)
        for (gen in TaskBank.all) {
            for (level in 1..3) {
                for (seedIdx in 0 until 500) {
                    val seed = seedIdx.toLong() * 31_337L + level * 997L + 1L
                    val task = gen.generate(seed, level)

                    assertEquals(gen.id, task.genId)
                    assertEquals(gen.topicId, task.topicId)
                    assertEquals(level, task.level)
                    assertEquals(seed, task.seed)
                    assertTrue("Empty statement for ${gen.id} L$level s=$seed", task.statement.isNotBlank())
                    assertTrue("LaTeX dollar found in ${gen.id}: ${task.statement}", !task.statement.contains('$'))
                    assertTrue("LaTeX backslash found in ${gen.id}: ${task.statement}", !task.statement.contains('\\'))
                    assertTrue("Empty steps for ${gen.id} L$level", task.steps.isNotEmpty())
                    assertTrue("Need >= 2 misconceptions for ${gen.id} L$level", task.misconceptions.size >= 2)

                    // Канонический ответ обязан проходить проверку
                    val canonical = task.answer.canonicalText()
                    assertEquals(
                        "Canonical answer '$canonical' failed for ${gen.id} L$level s=$seed",
                        Check.Correct,
                        AnswerChecker.check(task.answer, canonical),
                    )

                    // Каждая ошибка мышления должна существовать в каталоге и отличаться от верного ответа
                    for (mc in task.misconceptions) {
                        assertNotNull("Unknown misconception '${mc.id}' in ${gen.id}", Misconceptions.get(mc.id))
                        val mcText = mc.answer.canonicalText()
                        assertNotEquals(
                            "Misconception ${mc.id} matches correct answer in ${gen.id} L$level s=$seed",
                            Check.Correct,
                            AnswerChecker.check(task.answer, mcText),
                        )
                    }

                    // Детерминизм и код задачи (проверяем на первых 20 сидах для скорости)
                    if (seedIdx < 20) {
                        val again = gen.generate(seed, level)
                        assertEquals(task, again)
                        val code = TaskBank.code(task)
                        val decoded = TaskBank.fromCode(code.lowercase())
                        assertEquals(task, decoded)
                    }
                }
            }
        }
    }

    @Test
    fun diagnosisMatchesMisconception() {
        val task = TaskBank.generate("lin_eq", 1, 42L)
        val mc = task.misconceptions.first()
        val diag = TaskDiagnoser.evaluate(task, mc.answer.canonicalText())
        assertTrue(diag is Diagnosis.MatchedMisconception)
        assertEquals(mc.id, (diag as Diagnosis.MatchedMisconception).misconception.id)
    }

    @Test
    fun invalidCodeReturnsNull() {
        assertNull(TaskBank.fromCode("BAD"))
        assertNull(TaskBank.fromCode("UNKNOWN-1-10"))
        assertNull(TaskBank.fromCode("LIN_EQ-9-10"))
    }
}
