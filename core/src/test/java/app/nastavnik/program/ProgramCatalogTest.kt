package app.nastavnik.program

import app.nastavnik.learn.Curriculum
import app.nastavnik.learn.TopicTheory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgramCatalogTest {
    @Test
    fun coversAllGradesAndCoreSubjectsWithUniqueIds() {
        val ids = ProgramCatalog.textbooks.map { it.id }
        assertEquals("Textbook IDs must be unique", ids.size, ids.toSet().size)
        assertTrue("Expected at least 30 FPU textbook lines", ProgramCatalog.textbooks.size >= 30)

        for (grade in 5..11) {
            val subjects = SchoolSubject.forGrade(grade)
            assertTrue("Expected >=8 subjects for grade $grade", subjects.size >= 8)
            for (subj in subjects) {
                val books = ProgramCatalog.forGradeAndSubject(grade, subj)
                assertTrue("Expected textbook for grade=$grade subject=$subj", books.isNotEmpty())
                books.forEach { book ->
                    assertTrue("Chapters must not be empty in ${book.id}", book.chapters.isNotEmpty())
                }
            }
        }
    }

    @Test
    fun allChapterTopicLinksExistInCurriculumAndGeneratorsHaveTheory() {
        for (book in ProgramCatalog.textbooks) {
            for (ch in book.chapters) {
                for (tid in ch.topicIds) {
                    assertNotNull("Unknown topicId '$tid' in ${book.id}", Curriculum.get(tid))
                }
            }
        }

        val generatorTopics = Curriculum.topics.filter { it.generators.isNotEmpty() }
        assertEquals(12, generatorTopics.size)
        for (t in generatorTopics) {
            val card = TopicTheory.get(t.id)
            assertNotNull("Missing TopicTheory card for generator topic ${t.id}", card)
            assertTrue(card!!.idea.isNotBlank() && card.rule.isNotBlank() && card.trap.isNotBlank())
        }
    }
}
