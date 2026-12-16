package app.nastavnik.learn

import app.nastavnik.math.Misconceptions
import app.nastavnik.math.TaskBank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CurriculumTest {
    @Test
    fun dagIsValidAndCoversAllGenerators() {
        val errors = Curriculum.validate()
        assertEquals("Curriculum validation errors: $errors", emptyList<String>(), errors)
        assertTrue("Expected ~40 topics, got ${Curriculum.topics.size}", Curriculum.topics.size >= 38)

        val mappedGens = Curriculum.topics.flatMap { it.generators }.toSet()
        assertEquals(TaskBank.byId.keys, mappedGens)

        // Все темы и remedyTopicId в каталоге Misconceptions должны существовать в Curriculum
        for (mc in Misconceptions.all) {
            assertNotNull("Unknown topicId '${mc.topicId}' in ${mc.id}", Curriculum.get(mc.topicId))
            mc.remedyTopicId?.let { rem ->
                assertNotNull("Unknown remedyTopicId '$rem' in ${mc.id}", Curriculum.get(rem))
            }
        }
    }

    @Test
    fun gradeFilteringReturnsPracticeTopics() {
        for (g in 5..12) {
            assertTrue("No practice topics for grade $g", Curriculum.practiceTopicsForGrade(g).isNotEmpty())
        }
    }
}
