package app.nastavnik.learn

import app.nastavnik.program.SchoolSubject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProgramRepoTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun defaultsPersistenceChapterBoundsAndFutureRestrictionPrompt() {
        val stateFile = File(tmp.newFolder(), "programs/state.json")
        val repo = ProgramRepo(stateFile)

        repo.ensureDefaultsForGrade(9)
        val summary = repo.shortProgramSummary(9)
        assertTrue("Summary should mention 9 кл and author: $summary", summary.contains("9 кл") && summary.contains("Макарычев"))

        repo.selectTextbook(SchoolSubject.ALGEBRA, "alg8_makarychev")
        repo.setCurrentChapter(SchoolSubject.ALGEBRA, 1, grade = 8) // Гл. 2 Квадратные корни

        val prompt = repo.promptContextFor(SchoolSubject.ALGEBRA, 8).joinToString("\n")
        assertTrue("Prompt should name current chapter: $prompt", prompt.contains("Квадратные корни"))
        assertTrue("Prompt should forbid unstudied future chapters: $prompt", prompt.contains("Ещё НЕ проходили") && prompt.contains("Квадратные уравнения"))

        // Reload from disk
        val reloaded = ProgramRepo(stateFile)
        val savedProg = reloaded.programFor(SchoolSubject.ALGEBRA, 8)
        assertEquals("alg8_makarychev", savedProg.catalogBookId)
        assertEquals(1, savedProg.currentChapter)
    }

    @Test
    fun experimentalProgramAndMaterialsContext() {
        val stateFile = File(tmp.newFolder(), "programs/state.json")
        val repo = ProgramRepo(stateFile)

        repo.setExperimental(SchoolSubject.PHYSICS, "Физмат-лицей · авторский листок")
        val mat = repo.registerLessonMaterial(
            subject = SchoolSubject.PHYSICS,
            title = "Конспект 14 дек · Законы сохранения",
            kind = "photo",
            notebookId = 42L,
        )
        assertEquals(1, repo.materialsFor(SchoolSubject.PHYSICS).size)

        val prompt = repo.promptContextFor(SchoolSubject.PHYSICS, 9).joinToString("\n")
        assertTrue(prompt.contains("Физмат-лицей"))
        assertTrue(prompt.contains("Законы сохранения"))

        repo.removeMaterial(mat.id)
        assertTrue(repo.materialsFor(SchoolSubject.PHYSICS).isEmpty())
        assertNotNull(repo.activeChapterPracticeTopic(9))
    }
}
