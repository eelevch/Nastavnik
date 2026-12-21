package app.nastavnik.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class MentorModelsTest {
    @Test fun mentorDefaultsAndProxyChoices() {
        assertEquals("gemini-4-hydrogen", ModelPresets.defaultMentor(AiProvider.GEMINI))
        for (provider in listOf(AiProvider.OPENAI_COMPAT, AiProvider.ANTHROPIC_COMPAT)) {
            assertEquals(listOf("gpt-6-luna", "gemini-4-hydrogen"),
                ModelPresets.mentor(provider).take(2).map { it.id })
        }
        assertEquals("gpt-5-mini", ModelPresets.defaultClean(AiProvider.OPENAI_COMPAT))
        assertEquals("gemini-flash-latest", ModelPresets.defaultClean(AiProvider.GEMINI))
    }
}
