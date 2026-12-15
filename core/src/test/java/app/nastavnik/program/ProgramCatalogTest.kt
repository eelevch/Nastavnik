package app.nastavnik.program

import app.nastavnik.learn.Curriculum
import app.nastavnik.learn.TopicTheory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgramCatalogTest {
    @Test
    fun fullFpuCatalogHasOver1100UniqueEntriesAndValidGrades() {
        val books = ProgramCatalog.textbooks
        val ids = books.map { it.id }
        assertEquals("Textbook IDs must be unique", ids.size, ids.toSet().size)
        assertTrue("Expected at least 1100 textbooks, got ${books.size}", books.size >= 1100)

        for (book in books) {
            assertTrue("gradeFrom out of 1..11 in ${book.id}: ${book.gradeFrom}", book.gradeFrom in 1..11)
            assertTrue("gradeTo out of gradeFrom..11 in ${book.id}: ${book.gradeTo}", book.gradeTo in book.gradeFrom..11)
            assertTrue("title must not be blank in ${book.id}", book.title.isNotBlank())
        }
    }

    @Test
    fun everyDefaultShelfSubjectHasAtLeastOneTextbookForGrades1To11() {
        for (grade in 1..11) {
            val shelf = SchoolSubject.defaultShelf(grade)
            assertTrue("Default shelf must not be empty for grade $grade", shelf.size >= 4)
            for (subj in shelf) {
                val books = ProgramCatalog.forGradeAndSubject(grade, subj)
                assertTrue("Expected textbook for grade=$grade subject=$subj", books.isNotEmpty())
                val def = ProgramCatalog.defaultTextbook(grade, subj)
                assertNotNull("Expected default textbook for grade=$grade subject=$subj", def)
                assertTrue("Default textbook for grade=$grade subject=$subj should not be adaptive", !def!!.adaptive)
            }
        }
    }

    @Test
    fun deduplicatesCuratedMakarychevAndPreservesFpuMetadata() {
        val mak8 = ProgramCatalog.byId("alg8_makarychev")
        assertNotNull("Curated alg8_makarychev must exist", mak8)
        assertTrue("alg8_makarychev should be marked inCurrentFpu=true", mak8!!.inCurrentFpu)
        assertTrue("alg8_makarychev should receive fpuNumber", mak8.fpuNumber.isNotBlank())
        assertTrue("alg8_makarychev should keep curated chapters", mak8.chapters.isNotEmpty())

        val alg8MakMatches = ProgramCatalog.forGradeAndSubject(8, SchoolSubject.ALGEBRA)
            .filter { !it.adaptive && ProgramCatalog.normalizeText(it.authors).contains("макарычев") }
        assertEquals("Should not duplicate 8th grade Makarychev", 1, alg8MakMatches.size)
    }

    @Test
    fun searchFindsPeryshkinAndSupportsPrimaryGradesInCurriculum() {
        val hits = ProgramCatalog.search("Перышкин", subject = SchoolSubject.PHYSICS)
        assertTrue("Expected Peryshkin physics results", hits.isNotEmpty())
        assertEquals(Curriculum.forGrade(5), Curriculum.forGrade(3))
        assertEquals(Curriculum.forGrade(5), Curriculum.forGrade(1))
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
