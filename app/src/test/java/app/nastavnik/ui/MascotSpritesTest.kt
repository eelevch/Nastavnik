package app.nastavnik.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MascotSpritesTest {

    @Test
    fun `resolveState prioritizes listening then thinking then speaking then alert then happy then writing`() {
        assertEquals(MascotEmotion.IDLE, MascotEmotion.resolveState())
        assertEquals(MascotEmotion.WRITING, MascotEmotion.resolveState(writing = true))
        assertEquals(MascotEmotion.SUCCESS, MascotEmotion.resolveState(writing = true, happy = true))
        assertEquals(MascotEmotion.ALERT, MascotEmotion.resolveState(happy = true, alert = true))
        assertEquals(MascotEmotion.SPEAKING, MascotEmotion.resolveState(alert = true, speaking = true))
        assertEquals(MascotEmotion.THINKING, MascotEmotion.resolveState(speaking = true, thinking = true))
        assertEquals(MascotEmotion.LISTENING, MascotEmotion.resolveState(thinking = true, listening = true))
    }

    @Test
    fun `resolveFallback returns exact emotion when available`() {
        val avail = setOf(MascotEmotion.IDLE, MascotEmotion.THINKING, MascotEmotion.SUCCESS)
        assertEquals(MascotEmotion.THINKING, MascotEmotion.resolveFallback(MascotEmotion.THINKING, avail))
        assertEquals(MascotEmotion.SUCCESS, MascotEmotion.resolveFallback(MascotEmotion.SUCCESS, avail))
    }

    @Test
    fun `resolveFallback falls back to IDLE then first available then null`() {
        val withIdle = setOf(MascotEmotion.IDLE, MascotEmotion.ALERT)
        assertEquals(MascotEmotion.IDLE, MascotEmotion.resolveFallback(MascotEmotion.WRITING, withIdle))

        val withoutIdle = setOf(MascotEmotion.SPEAKING, MascotEmotion.SUCCESS)
        assertEquals(MascotEmotion.SPEAKING, MascotEmotion.resolveFallback(MascotEmotion.IDLE, withoutIdle))

        assertNull(MascotEmotion.resolveFallback(MascotEmotion.IDLE, emptySet()))
    }
}
