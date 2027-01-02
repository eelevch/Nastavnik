package app.nastavnik.study

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusTimerTest {

    @Test
    fun startTickPauseAndPhaseTransitionsWork() {
        val initial = FocusTimerState()
        assertFalse(initial.active)
        assertEquals("25:00", initial.label)

        val started = initial.start(workMin = 25, breakMin = 5)
        assertTrue(started.active)
        assertTrue(started.running)
        assertFalse(started.isBreak)
        assertEquals(1500, started.remainingSec)

        val ticked = started.tick(65)
        assertEquals("23:55", ticked.label)

        val paused = ticked.togglePause()
        assertFalse(paused.running)
        assertEquals(paused, paused.tick(10))

        // Завершение рабочей сессии автоматически переводит в перерыв и увеличивает счётчик.
        val toBreak = paused.togglePause().tick(paused.remainingSec)
        assertTrue(toBreak.isBreak)
        assertEquals(1, toBreak.completedSessions)
        assertEquals("5:00", toBreak.label)

        // Завершение перерыва возвращает в рабочую фазу.
        val backToWork = toBreak.tick(300)
        assertFalse(backToWork.isBreak)
        assertEquals(1, backToWork.completedSessions)
        assertEquals("25:00", backToWork.label)

        val stopped = backToWork.stop()
        assertFalse(stopped.active)
        assertFalse(stopped.running)
        assertEquals(1, stopped.completedSessions)
    }

    @Test
    fun clampsOutOfRangePresetsSafely() {
        val s = FocusTimerState().start(workMin = 0, breakMin = 99)
        assertEquals(1, s.workMinutes)
        assertEquals(30, s.breakMinutes)
        assertEquals("1:00", s.label)
    }
}
