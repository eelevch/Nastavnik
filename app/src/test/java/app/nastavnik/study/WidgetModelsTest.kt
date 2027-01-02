package app.nastavnik.study

import app.nastavnik.ink.LectureAudioTrack
import app.nastavnik.ink.NotebookMeta
import app.nastavnik.schedule.Lesson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class WidgetModelsTest {

    private fun lesson(
        id: Long,
        date: String,
        start: String,
        end: String,
        discipline: String,
        type: String = "Лекция",
        room: String? = "К-304",
        online: String? = null,
    ) = Lesson(
        id = id.toString(),
        date = date,
        start = start,
        end = end,
        discipline = discipline,
        type = type,
        classroom = room,
        online = online,
    )

    @Test
    fun scheduleWidgetHandlesNoGroupAndEmptyDay() {
        val now = LocalDateTime.of(2026, 12, 23, 10, 0)
        val noGroup = WidgetModels.buildSchedule("", emptyList(), emptyList(), now)
        assertFalse(noGroup.hasLesson)
        assertEquals("Выбери учебную группу", noGroup.title)
        assertTrue(noGroup.upcoming.isEmpty())

        val empty = WidgetModels.buildSchedule("ИОП-ИТ-24", emptyList(), emptyList(), now)
        assertFalse(empty.hasLesson)
        assertEquals("Сегодня пар нет", empty.title)
        assertEquals("ИОП-ИТ-24", empty.groupLabel)
        assertEquals("Среда, 23 дек", empty.dayLabel)
    }

    @Test
    fun scheduleWidgetLiveLessonShowsProgressAndUpcomingTimeline() {
        val today = listOf(
            lesson(1, "2026-12-23", "09:00", "10:30", "Математический анализ", "Лекция", "К-304"),
            lesson(2, "2026-12-23", "10:45", "12:15", "Линейная алгебра", "Практика", "К-212"),
            lesson(3, "2026-12-23", "13:00", "14:30", "Общая физика", "Семинар", "К-108"),
        )
        val now = LocalDateTime.of(2026, 12, 23, 9, 45)
        val st = WidgetModels.buildSchedule("ИОП-ИТ-24", today, emptyList(), now)

        assertTrue(st.hasLesson)
        assertTrue(st.isLive)
        assertEquals("· Сейчас, ещё 45 мин", st.status)
        assertEquals("Математический анализ", st.title)
        assertEquals("К-304", st.room)
        assertNotNull(st.progress)
        assertEquals(0.5f, st.progress!!, 0.02f)
        assertEquals(0xFF2563EB.toInt(), st.stripeColorArgb)
        assertEquals(2, st.upcoming.size)
        assertEquals("10:45", st.upcoming[0].time)
        assertEquals("Линейная алгебра", st.upcoming[0].title)
        assertEquals("К-212", st.upcoming[0].room)
        assertEquals("13:00", st.upcoming[1].time)
        assertEquals("Общая физика", st.upcoming[1].title)

        val compact = WidgetModels.buildCompactLesson("ИОП-ИТ-24", today, emptyList(), now)
        assertEquals("● СЕЙЧАС", compact.badge)
        assertEquals("09:00", compact.time)
        assertEquals("– 10:30", compact.endTime)
        assertEquals("К-304", compact.room)
        assertEquals("Лекция", compact.subtitle)
        assertEquals("1 / 3", compact.counter)
        assertEquals(0.5f, compact.progress!!, 0.02f)
    }

    @Test
    fun scheduleWidgetFallsBackToTomorrowAfterLastLesson() {
        val today = listOf(
            lesson(1, "2026-12-23", "09:00", "10:30", "Матанализ", "Лекция", "К-304"),
        )
        val tomorrow = listOf(
            lesson(2, "2026-12-24", "10:45", "12:15", "Физика", "Лабораторная", null, online = "https://meet"),
        )
        val now = LocalDateTime.of(2026, 12, 23, 18, 0)
        val st = WidgetModels.buildSchedule("ИОП-ИТ-24", today, tomorrow, now)

        assertTrue(st.hasLesson)
        assertFalse(st.isLive)
        assertNull(st.progress)
        assertEquals("Завтра", st.dayLabel)
        assertEquals("· Завтра в 10:45", st.status)
        assertEquals("Физика", st.title)
        assertEquals("Онлайн", st.room)
        assertEquals(0xFF8B5DE5.toInt(), st.stripeColorArgb)

        val compact = WidgetModels.buildCompactLesson("ИОП-ИТ-24", today, tomorrow, now)
        assertEquals("ЗАВТРА", compact.badge)
        assertEquals("Онлайн", compact.room)
        assertEquals("Лабораторная", compact.subtitle)
    }

    @Test
    fun studySummaryPrioritizesExamThenGradesThenNotebooks() {
        val now = LocalDateTime.of(2026, 12, 23, 12, 0)
        val nowMs = 1_798_000_000_000L
        val exam = Exam(subject = "Матанализ", at = nowMs + 3L * 24 * 3600 * 1000)

        val withExam = WidgetModels.buildStudySummary("ИОП-ИТ-24", emptyList(), emptyList(), now, nowMs, exam, 4.85, 5)
        assertEquals(StudySummaryState.RightTarget.EXAMS, withExam.rightTarget)
        assertEquals("ДО ЭКЗАМЕНА", withExam.rightLabel)
        assertEquals("Матанализ", withExam.rightSub)

        val withGrade = WidgetModels.buildStudySummary("ИОП-ИТ-24", emptyList(), emptyList(), now, nowMs, null, 4.85, 5)
        assertEquals(StudySummaryState.RightTarget.GRADES, withGrade.rightTarget)
        assertEquals("СРЕДНИЙ БАЛЛ", withGrade.rightLabel)
        assertEquals("4,85", withGrade.rightBig)

        val withBooks = WidgetModels.buildStudySummary("ИОП-ИТ-24", emptyList(), emptyList(), now, nowMs, null, null, 3)
        assertEquals(StudySummaryState.RightTarget.NOTEBOOKS, withBooks.rightTarget)
        assertEquals("КОНСПЕКТЫ", withBooks.rightLabel)
        assertEquals("3", withBooks.rightBig)
        assertEquals("тетради", withBooks.rightSub)
    }

    @Test
    fun notebooksWidgetFormatsCountsAudioAndLimitsToThree() {
        val books = (1..5).map { i ->
            NotebookMeta(
                id = i.toLong(),
                title = "Конспект $i",
                createdAt = 100L,
                updatedAt = 200L,
                pages = List(i) { it.toLong() },
                audioTracks = if (i == 2) listOf(LectureAudioTrack(10L, "Лекция 1", 60_000L, 100L)) else emptyList(),
            )
        }
        val st = WidgetModels.buildNotebooks(books)
        assertEquals("· 5 тетрадей", st.countLabel)
        assertEquals(3, st.items.size)
        assertEquals("1 стр.", st.items[0].metaLabel)
        assertFalse(st.items[0].hasAudio)
        assertEquals("2 стр. · аудио", st.items[1].metaLabel)
        assertTrue(st.items[1].hasAudio)
    }

    @Test
    fun nextRefreshAtTargetsLiveTickLessonStartAndMidnightRollover() {
        val today = listOf(
            lesson(1, "2026-12-23", "09:00", "10:30", "Матанализ"),
            lesson(2, "2026-12-23", "10:45", "12:15", "Физика"),
        )
        val tomorrow = listOf(
            lesson(3, "2026-12-24", "09:00", "10:30", "Линал"),
        )

        val beforeFirst = WidgetModels.nextRefreshAt(today, tomorrow, LocalDateTime.of(2026, 12, 23, 8, 10))
        assertEquals(LocalDateTime.of(2026, 12, 23, 9, 0, 5), beforeFirst)

        val midLesson = WidgetModels.nextRefreshAt(today, tomorrow, LocalDateTime.of(2026, 12, 23, 9, 30))
        assertEquals(LocalDateTime.of(2026, 12, 23, 9, 45), midLesson)

        val nearEnd = WidgetModels.nextRefreshAt(today, tomorrow, LocalDateTime.of(2026, 12, 23, 10, 25))
        assertEquals(LocalDateTime.of(2026, 12, 23, 10, 30, 5), nearEnd)

        val evening = WidgetModels.nextRefreshAt(today, tomorrow, LocalDateTime.of(2026, 12, 23, 18, 0))
        assertEquals(LocalDateTime.of(2026, 12, 24, 0, 1), evening)

        assertNull(WidgetModels.nextRefreshAt(emptyList(), emptyList(), LocalDateTime.of(2026, 12, 23, 12, 0)))
    }
}
