package app.nastavnik.study

/**
 * Компактный таймер фокуса (Помодоро) для самостоятельной работы в тетради.
 * Чистая модель состояния — полностью покрыта юнит-тестами.
 */
data class FocusTimerState(
    val active: Boolean = false,
    val running: Boolean = false,
    val isBreak: Boolean = false,
    val workMinutes: Int = 25,
    val breakMinutes: Int = 5,
    val remainingSec: Int = 25 * 60,
    val completedSessions: Int = 0,
) {
    val label: String
        get() {
            val m = (remainingSec / 60).coerceAtLeast(0)
            val s = (remainingSec % 60).coerceAtLeast(0)
            return "%d:%02d".format(m, s)
        }

    fun start(workMin: Int = workMinutes, breakMin: Int = breakMinutes): FocusTimerState {
        val w = workMin.coerceIn(1, 120)
        val b = breakMin.coerceIn(1, 30)
        return copy(
            active = true,
            running = true,
            isBreak = false,
            workMinutes = w,
            breakMinutes = b,
            remainingSec = w * 60,
        )
    }

    fun togglePause(): FocusTimerState = if (!active) this else copy(running = !running)

    fun skipPhase(): FocusTimerState {
        if (!active) return this
        return if (!isBreak) {
            copy(
                isBreak = true,
                remainingSec = breakMinutes * 60,
                completedSessions = completedSessions + 1,
            )
        } else {
            copy(
                isBreak = false,
                remainingSec = workMinutes * 60,
            )
        }
    }

    fun tick(deltaSec: Int = 1): FocusTimerState {
        if (!active || !running || deltaSec <= 0) return this
        val next = remainingSec - deltaSec
        return if (next > 0) {
            copy(remainingSec = next)
        } else {
            skipPhase()
        }
    }

    fun stop(): FocusTimerState = FocusTimerState(
        workMinutes = workMinutes,
        breakMinutes = breakMinutes,
        remainingSec = workMinutes * 60,
        completedSessions = completedSessions,
    )
}
