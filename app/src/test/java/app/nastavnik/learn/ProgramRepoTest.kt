package app.nastavnik.learn

import app.nastavnik.program.SchoolSubject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun shelfLifecyclePrimaryGradesAndCustomTopicText() {
        val stateFile = File(tmp.newFolder(), "programs/state.json")
        val repo = ProgramRepo(stateFile)

        // Grade 3 (primary school)
        repo.ensureDefaultsForGrade(3)
        assertEquals(SchoolSubject.MATH, repo.primaryMathSubject(3))
        val grade3Shelf = repo.shelfSubjects(3)
        assertTrue(SchoolSubject.WORLD in grade3Shelf)
        assertTrue(SchoolSubject.LIT_READING in grade3Shelf)
        assertFalse(SchoolSubject.PHYSICS in grade3Shelf)

        // Add & remove subject on shelf
        repo.addToShelf(SchoolSubject.MUSIC, grade = 3)
        assertTrue(SchoolSubject.MUSIC in repo.shelfSubjects(3))
        repo.removeFromShelf(SchoolSubject.MUSIC, grade = 3)
        assertFalse(SchoolSubject.MUSIC in repo.shelfSubjects(3))

        // Custom currentTopicText flows into AI prompt context even for non-chapter FPU books
        repo.setCurrentTopicText(SchoolSubject.WORLD, "Круговорот воды в природе")
        val worldPrompt = repo.promptContextFor(SchoolSubject.WORLD, 3).joinToString("\n")
        assertTrue("Prompt should include custom topic text: $worldPrompt", worldPrompt.contains("Круговорот воды в природе"))

        // Changing grade resets shelf to new grade defaults
        repo.ensureDefaultsForGrade(8)
        val grade8Shelf = repo.shelfSubjects(8)
        assertTrue(SchoolSubject.ALGEBRA in grade8Shelf)
        assertTrue(SchoolSubject.CHEMISTRY in grade8Shelf)
        assertFalse(SchoolSubject.WORLD in grade8Shelf)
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

    @Test
    fun loadsLegacyV170JsonWithoutNewFields() {
        val dir = tmp.newFolder()
        val stateFile = File(dir, "programs/state.json")
        stateFile.parentFile?.mkdirs()
        stateFile.writeText(
            """
            {
              "subjects": {
                "algebra": {
                  "subjectId": "algebra",
                  "mode": "TEXTBOOK",
                  "catalogBookId": "alg8_makarychev",
                  "currentChapter": 2
                }
              },
              "materials": []
            }
            """.trimIndent(),
        )
        val repo = ProgramRepo(stateFile)
        val prog = repo.programFor(SchoolSubject.ALGEBRA, 8)
        assertEquals("alg8_makarychev", prog.catalogBookId)
        assertEquals(2, prog.currentChapter)
        assertFalse(prog.pinned)
        assertTrue(repo.shelfSubjects(8).isNotEmpty())
    }

    @Test
    fun corruptJsonIsBackedUpBeforeReset() {
        val dir = tmp.newFolder()
        val stateFile = File(dir, "programs/state.json")
        stateFile.parentFile?.mkdirs()
        stateFile.writeText("{ broken json")

        val repo = ProgramRepo(stateFile)
        assertTrue(repo.state().subjects.isEmpty())
        val backups = stateFile.parentFile!!.listFiles { f -> f.name.startsWith("state.json.bad-") }.orEmpty()
        assertEquals("Corrupt state.json must be backed up", 1, backups.size)
        assertEquals("{ broken json", backups.first().readText())
    }

    @Test
    fun offGradePinnedTextbookPersistsForSameGradeAndResetsOnGradeChange() {
        val stateFile = File(tmp.newFolder(), "programs/state.json")
        val repo = ProgramRepo(stateFile)

        repo.ensureDefaultsForGrade(7)
        // Pick an 8th-grade Algebra textbook while studying in 7th grade ("Все классы")
        repo.selectTextbook(SchoolSubject.ALGEBRA, "alg8_makarychev")
        assertTrue(repo.programFor(SchoolSubject.ALGEBRA, 7).pinned)
        assertEquals("alg8_makarychev", repo.programFor(SchoolSubject.ALGEBRA, 7).catalogBookId)

        // Calling ensureDefaultsForGrade for the same grade must preserve the pinned off-grade book
        repo.ensureDefaultsForGrade(7)
        assertEquals("alg8_makarychev", repo.programFor(SchoolSubject.ALGEBRA, 7).catalogBookId)
        assertEquals("alg8_makarychev", repo.resolvedTextbook(SchoolSubject.ALGEBRA, 7)?.id)

        // Reload from disk and verify persistence
        val reloaded = ProgramRepo(stateFile)
        assertEquals("alg8_makarychev", reloaded.programFor(SchoolSubject.ALGEBRA, 7).catalogBookId)
        assertTrue(reloaded.programFor(SchoolSubject.ALGEBRA, 7).pinned)

        // Switching to grade 9 clears pin and replaces mismatched 8th-grade textbook with grade 9 default
        reloaded.ensureDefaultsForGrade(9)
        val grade9Prog = reloaded.programFor(SchoolSubject.ALGEBRA, 9)
        assertFalse(grade9Prog.pinned)
        assertTrue(grade9Prog.catalogBookId != "alg8_makarychev")
    }

    @Test
    fun noOpUpdateDoesNotRewriteFile() {
        val stateFile = File(tmp.newFolder(), "programs/state.json")
        val repo = ProgramRepo(stateFile)

        repo.ensureDefaultsForGrade(7)
        assertTrue(stateFile.exists())
        val past = 1_700_000_000_000L
        assertTrue(stateFile.setLastModified(past))

        // Repeat identical ensureDefaultsForGrade — must be a no-op with zero disk write
        repo.ensureDefaultsForGrade(7)
        assertEquals("No-op update must not rewrite state.json", past, stateFile.lastModified())
    }
}
