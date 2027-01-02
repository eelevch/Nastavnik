package app.nastavnik.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptsTextChatTest {

    @Test
    fun `text-only chat prompt omits screenshot coordinate rules and includes context`() {
        val prompt = Prompts.mentorTextChatSystem(
            strictness = Strictness.HINTS,
            mistakes = listOf("Путает знак при переносе через знак равенства"),
            learner = "ученика 9 класса",
            learnerContext = listOf("Тема: квадратные уравнения"),
            massEdition = true,
        )
        assertTrue(prompt.contains("БЕЗ снимка экрана"))
        assertTrue(prompt.contains("НЕ используй служебные метки"))
        assertTrue(prompt.contains("квадратные уравнения"))
        assertTrue(prompt.contains("Путает знак"))
        assertTrue(prompt.contains("школьника"))
        assertFalse(prompt.contains("@@ error стр"))
    }

    @Test fun customTemplateAppliesToTextWithoutScreenInstructions() {
        val template = "Объясняй через примеры для {LEARNER}. {STRICTNESS} {COORDS_RULE} {COORDS}"
        val prompt = Prompts.mentorTextChatSystem(
            Strictness.HINTS, learner = "студента", customTemplate = template,
            mistakes = listOf("Пропускает знак"), learnerContext = listOf("Изучает дроби"),
        )
        assertTrue(prompt.startsWith("Объясняй через примеры для студента. " + Strictness.HINTS.promptText))
        assertTrue(prompt.contains("БЕЗ снимка экрана"))
        assertTrue(prompt.contains("Пропускает знак"))
        assertTrue(prompt.contains("Изучает дроби"))
        assertFalse(prompt.contains("{COORDS"))
        assertFalse(prompt.contains("дружелюбный, точный"))
    }

    @Test fun blankTemplateKeepsDefault() {
        assertTrue(Prompts.mentorTextChatSystem(Strictness.HINTS, customTemplate = "  ") ==
            Prompts.mentorTextChatSystem(Strictness.HINTS))
    }
}
