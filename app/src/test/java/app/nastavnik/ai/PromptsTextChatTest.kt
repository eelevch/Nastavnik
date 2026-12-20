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
}
