package app.nastavnik.learn

import app.nastavnik.ai.CoordMode
import app.nastavnik.ai.Prompts
import app.nastavnik.ai.Strictness
import app.nastavnik.program.SchoolSubject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachPromptTest {

    @Test
    fun includesChildSafetyInCoachAndMassTemplates() {
        val coach = CoachPrompt.buildSystemPrompt(
            learnerPhrase = Prompts.massLearnerPhrase(7),
            subject = SchoolSubject.ALGEBRA,
            grade = 7,
            programLines = listOf("Учебник: Макарычев"),
            learnerLines = listOf("Слабая тема: дроби"),
            hasPhoto = false,
        )
        assertTrue(coach.startsWith(Prompts.CHILD_SAFETY))
        assertTrue(coach.contains("8-800-2000-122"))
        assertTrue(coach.contains("112"))

        val mentor = Prompts.mentorSystem(
            strictness = Strictness.HINTS,
            coords = CoordMode.PIXELS_XY,
            customTemplate = Prompts.MASS_MENTOR_TEMPLATE,
            learner = Prompts.massLearnerPhrase(7),
        )
        assertTrue(mentor.startsWith(Prompts.CHILD_SAFETY))
        assertTrue(mentor.contains("ученика 7 класса"))
        assertFalse("Mass mentor must not mention IT freshmen", mentor.contains("студента 1 курса ИТ-специальности"))
        assertFalse("Mass mentor must not give full solutions on surrender", mentor.contains("Полное решение показывай"))

        val clean = Prompts.massCleanSystem(6)
        assertTrue(clean.startsWith(Prompts.CHILD_SAFETY))
        assertTrue(clean.contains("школьный конспект"))
        assertTrue(clean.contains("ученика 6 класса"))
        assertFalse(clean.contains("студента 1 курса ИТ-специальности"))
    }

    @Test
    fun photoConditionRuleAppearsOnlyWhenPhotoAttached() {
        val withoutPhoto = CoachPrompt.buildSystemPrompt(
            learnerPhrase = Prompts.massLearnerPhrase(8),
            subject = SchoolSubject.ALGEBRA,
            grade = 8,
            programLines = emptyList(),
            learnerLines = emptyList(),
            hasPhoto = false,
        )
        assertFalse("УСЛОВИЕ rule must not appear without photo", withoutPhoto.contains("ОБЯЗАТЕЛЬНО ДЛЯ ФОТО"))

        val withPhoto = CoachPrompt.buildSystemPrompt(
            learnerPhrase = Prompts.massLearnerPhrase(8),
            subject = SchoolSubject.ALGEBRA,
            grade = 8,
            programLines = emptyList(),
            learnerLines = emptyList(),
            hasPhoto = true,
        )
        assertTrue("УСЛОВИЕ rule must appear with photo", withPhoto.contains("ОБЯЗАТЕЛЬНО ДЛЯ ФОТО"))
        assertTrue(withPhoto.contains(CoachPrompt.CONDITION_PREFIX))
    }

    @Test
    fun learnerLinesIncludedOnlyForMathAndNonMathAllowsTheory() {
        val mathPrompt = CoachPrompt.buildSystemPrompt(
            learnerPhrase = Prompts.massLearnerPhrase(7),
            subject = SchoolSubject.ALGEBRA,
            grade = 7,
            programLines = emptyList(),
            learnerLines = listOf("Ошибки со знаком при раскрытии скобок"),
            hasPhoto = false,
        )
        assertTrue(mathPrompt.contains("Ошибки со знаком при раскрытии скобок"))
        assertTrue(mathPrompt.contains("без вложенных дробей"))

        val historyPrompt = CoachPrompt.buildSystemPrompt(
            learnerPhrase = Prompts.massLearnerPhrase(7),
            subject = SchoolSubject.HISTORY,
            grade = 7,
            programLines = emptyList(),
            learnerLines = listOf("Ошибки со знаком при раскрытии скобок"),
            hasPhoto = false,
        )
        assertFalse("Math learner lines must not leak into History", historyPrompt.contains("Ошибки со знаком"))
        assertTrue("Non-math should allow direct explanation of theory/facts", historyPrompt.contains("объяснить теорию"))
    }

    @Test
    fun parsesAndStripsConditionAndDoneMarker() {
        val raw = """
            УСЛОВИЕ: Решите уравнение 2x + 5 = 13.

            Хорошее уравнение! Давай начнём с первого шага: какое число нужно перенести в правую часть?
        """.trimIndent()

        val parsed = CoachPrompt.parseReply(raw)
        assertEquals("Решите уравнение 2x + 5 = 13.", parsed.condition)
        assertFalse(parsed.body.contains("УСЛОВИЕ:"))
        assertTrue(parsed.body.startsWith("Хорошее уравнение!"))
        assertFalse(parsed.solved)

        val solvedRaw = "Молодец, x = 4 — это правильный ответ!\n[[ГОТОВО]]"
        val solvedParsed = CoachPrompt.parseReply(solvedRaw)
        assertNull(solvedParsed.condition)
        assertTrue(solvedParsed.solved)
        assertEquals("Молодец, x = 4 — это правильный ответ!", solvedParsed.body)
    }

    @Test
    fun encodesAndDecodesStoredUserMessageLosslessly() {
        val encoded = CoachPrompt.encodeStoredUserMessage("Посмотри на фото", "Найдите площадь треугольника со сторонами 3 и 4")
        assertTrue(encoded.contains(CoachPrompt.HIDDEN_CONDITION_MARKER))

        val (visible, cond) = CoachPrompt.decodeStoredUserMessage(encoded)
        assertEquals("Посмотри на фото", visible)
        assertEquals("Найдите площадь треугольника со сторонами 3 и 4", cond)

        val (plainVis, plainCond) = CoachPrompt.decodeStoredUserMessage("Обычный вопрос")
        assertEquals("Обычный вопрос", plainVis)
        assertNull(plainCond)

        val formatted = CoachPrompt.formatTurnTextWithCondition(visible, cond)
        assertTrue(formatted.contains("Условие с фото: Найдите площадь треугольника"))
    }

    @Test
    fun defaultMassGradeIsSeven() {
        assertEquals(7, Prompts.MASS_DEFAULT_GRADE)
        assertEquals(7, Prompts.effectiveMassGrade(0))
        assertEquals(7, Prompts.effectiveMassGrade(-1))
        assertEquals(5, Prompts.effectiveMassGrade(5))
        assertTrue(Prompts.massLearnerPhrase(0).contains("7 класса"))
    }

    @Test
    fun autoSubjectModeDoesNotForceAlgebraTextbook() {
        val autoPrompt = CoachPrompt.buildSystemPrompt(
            learnerPhrase = Prompts.massLearnerPhrase(8),
            subject = null,
            grade = 8,
            programLines = listOf("Учебник: Макарычев"),
            learnerLines = listOf("Слабая тема: квадратные уравнения"),
            hasPhoto = true,
        )
        assertTrue(autoPrompt.startsWith(Prompts.CHILD_SAFETY))
        assertTrue(autoPrompt.contains("Автоматически определи школьный предмет"))
        assertFalse("Auto mode must not inject fixed textbook lines", autoPrompt.contains("Макарычев"))
        assertFalse("Auto mode must not hardcode a subject title", autoPrompt.contains("по предмету «Алгебра»"))
        assertTrue(autoPrompt.contains(CoachPrompt.CONDITION_PREFIX))
    }
}
