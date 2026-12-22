package app.nastavnik.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class MentorModelsTest {
    @Test fun mentorDefaultsAndProxyChoices() {
        assertEquals(setOf("gpt-6-luna", "gemini-4-hydrogen"),
            AiProvider.entries.flatMap { ModelPresets.mentor(it) }.map { it.id }.toSet())
        assertEquals("gemini-4-hydrogen", ModelPresets.defaultMentor(AiProvider.GEMINI))
        for (provider in listOf(AiProvider.OPENAI_COMPAT, AiProvider.ANTHROPIC_COMPAT)) {
            assertEquals(listOf("gpt-6-luna", "gemini-4-hydrogen"),
                ModelPresets.mentor(provider).map { it.id })
        }
        assertEquals("gpt-5-mini", ModelPresets.defaultClean(AiProvider.OPENAI_COMPAT))
        assertEquals("gemini-flash-latest", ModelPresets.defaultClean(AiProvider.GEMINI))
    }
}
