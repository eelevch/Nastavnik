package app.nastavnik.study

import app.nastavnik.schedule.Lesson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class LessonQuietSkipTest {

    private val zone = ZoneId.of("Europe/Moscow")
    private val today = LocalDate.of(2026, 12, 21)
    private val tomorrow = today.plusDays(1)

    private fun lesson(date: LocalDate, start: String, end: String, name: String) = Lesson(
        id = "$date-$start",
        date = date.toString(),
        start = start,
        end = end,
        discipline = name,
        type = "Лекция",
    )

    private fun daySchedule() = listOf(
        today to listOf(
            lesson(today, "09:50", "11:20", "Физика"),
            lesson(today, "11:30", "13:00", "Математический анализ"),
        ),
        tomorrow to listOf(
            lesson(tomorrow, "09:50", "11:20", "Линейная алгебра"),
        ),
    )

    @Test
    fun `active lesson without skip keeps quiet enabled until lesson end`() {
        val now = LocalDateTime.of(2026, 12, 21, 10, 15)
        val (current, next) = LessonQuiet.computeQuietWindow(
            lessonsByDay = daySchedule(),
            now = now,
            skipUntilMs = 0L,
            skipTodayDate = "",
            zone = zone,
        )
        assertEquals(LocalDateTime.of(2026, 12, 21, 11, 20), current)
        assertEquals(LocalDateTime.of(2026, 12, 21, 11, 30), next)
    }

    @Test
    fun `skip this lesson disables quiet now and schedules next lesson`() {
        val now = LocalDateTime.of(2026, 12, 21, 10, 15)
        val skipEndMs = LocalDateTime.of(2026, 12, 21, 11, 20).atZone(zone).toInstant().toEpochMilli()
        val (current, next) = LessonQuiet.computeQuietWindow(
            lessonsByDay = daySchedule(),
            now = now,
            skipUntilMs = skipEndMs,
            skipTodayDate = "",
            zone = zone,
        )
        assertNull(current)
        assertEquals(LocalDateTime.of(2026, 12, 21, 11, 30), next)
    }

    @Test
    fun `skip upcoming lesson before it starts skips that lesson and schedules the following one`() {
        val now = LocalDateTime.of(2026, 12, 21, 9, 42)
        val skipEndMs = LocalDateTime.of(2026, 12, 21, 11, 20).atZone(zone).toInstant().toEpochMilli()
        val (current, next) = LessonQuiet.computeQuietWindow(
            lessonsByDay = daySchedule(),
            now = now,
            skipUntilMs = skipEndMs,
            skipTodayDate = "",
            zone = zone,
        )
        assertNull(current)
        assertEquals(LocalDateTime.of(2026, 12, 21, 11, 30), next)
    }

    @Test
    fun `skip all today disables quiet for whole day and schedules tomorrow`() {
        val now = LocalDateTime.of(2026, 12, 21, 10, 15)
        val (current, next) = LessonQuiet.computeQuietWindow(
            lessonsByDay = daySchedule(),
            now = now,
            skipUntilMs = 0L,
            skipTodayDate = today.toString(),
            zone = zone,
        )
        assertNull(current)
        assertNotNull(next)
        assertEquals(LocalDateTime.of(2026, 12, 22, 9, 50), next)
    }
}
