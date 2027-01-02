package app.nastavnik.study

import app.nastavnik.ink.NotebookMeta
import app.nastavnik.schedule.Lesson
import app.nastavnik.schedule.ScheduleNow
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

data class UpcomingLessonRow(
    val time: String,
    val title: String,
    val room: String,
    val dotColorArgb: Int,
)

data class ScheduleWidgetState(
    val dayLabel: String,
    val status: String,
    val groupLabel: String,
    val hasLesson: Boolean,
    val isLive: Boolean,
    val start: String,
    val end: String,
    val title: String,
    val type: String,
    val room: String,
    val stripeColorArgb: Int,
    val progress: Float?,
    val upcoming: List<UpcomingLessonRow>,
    val footer: String,
    val remainingLabel: String,
)

data class CompactLessonState(
    val badge: String,
    val room: String,
    val time: String,
    val endTime: String,
    val title: String,
    val subtitle: String,
    val stripeColorArgb: Int,
    val progress: Float?,
    val footer: String,
    val counter: String,
)

data class StudySummaryState(
    val badge: String,
    val leftTime: String,
    val leftTitle: String,
    val leftSub: String,
    val leftDotColorArgb: Int,
    val progress: Float?,
    val rightLabel: String,
    val rightBig: String,
    val rightSub: String,
    val rightTarget: RightTarget,
) {
    enum class RightTarget { EXAMS, GRADES, NOTEBOOKS }
}

data class NotebookWidgetItem(
    val id: Long,
    val title: String,
    val metaLabel: String,
    val hasAudio: Boolean,
)

data class NotebooksWidgetState(
    val countLabel: String,
    val items: List<NotebookWidgetItem>,
)

/**
 * Чистая логика форматирования и выбора данных для всех 4 виджетов «Наставник · Сириус».
 * Покрыта JVM-тестами без зависимости от Android Framework.
 */
object WidgetModels {
    private val ru = Locale.forLanguageTag("ru")

    /** Цвет акцента по типу пары — стандартная палитра Сириуса (светлая и тёмная темы). */
    fun lessonAccentArgb(type: String, isNight: Boolean = false): Int = if (isNight) {
        when (type) {
            "Лекция" -> 0xFF639BFF.toInt()
            "Практика" -> 0xFF34D399.toInt()
            "Семинар" -> 0xFFFBBF24.toInt()
            "Лабораторная" -> 0xFFA78BFA.toInt()
            else -> 0xFF94A3B8.toInt()
        }
    } else {
        when (type) {
            "Лекция" -> 0xFF2563EB.toInt()
            "Практика" -> 0xFF10B981.toInt()
            "Семинар" -> 0xFFF59E0B.toInt()
            "Лабораторная" -> 0xFF8B5DE5.toInt()
            else -> 0xFF64748B.toInt()
        }
    }

    fun formatDuration(min: Long): String {
        val m = min.coerceAtLeast(0L)
        return when {
            m < 60 -> "$m мин"
            m % 60 == 0L -> "${m / 60} ч"
            else -> "${m / 60} ч ${m % 60} мин"
        }
    }

    fun formatDayHeader(date: LocalDate): String {
        val dow = when (date.dayOfWeek) {
            DayOfWeek.MONDAY -> "Понедельник"
            DayOfWeek.TUESDAY -> "Вторник"
            DayOfWeek.WEDNESDAY -> "Среда"
            DayOfWeek.THURSDAY -> "Четверг"
            DayOfWeek.FRIDAY -> "Пятница"
            DayOfWeek.SATURDAY -> "Суббота"
            DayOfWeek.SUNDAY -> "Воскресенье"
        }
        val month = when (date.monthValue) {
            1 -> "янв"
            2 -> "фев"
            3 -> "мар"
            4 -> "апр"
            5 -> "мая"
            6 -> "июн"
            7 -> "июл"
            8 -> "авг"
            9 -> "сен"
            10 -> "окт"
            11 -> "ноя"
            else -> "дек"
        }
        return "$dow, ${date.dayOfMonth} $month"
    }

    fun roomOf(l: Lesson): String =
        l.classroom?.takeIf { it.isNotBlank() } ?: if (!l.online.isNullOrBlank()) "Онлайн" else ""

    fun lessonProgress(l: Lesson, now: LocalDateTime): Float? {
        val s = l.startsAt() ?: return null
        val e = l.endsAt() ?: s.plusMinutes(90)
        if (now.isBefore(s) || !now.isBefore(e)) return null
        val total = Duration.between(s, e).toMinutes().coerceAtLeast(1L)
        val passed = Duration.between(s, now).toMinutes().coerceIn(0L, total)
        return (passed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    fun buildSchedule(
        group: String,
        today: List<Lesson>,
        tomorrow: List<Lesson>,
        now: LocalDateTime,
    ): ScheduleWidgetState {
        val dayHeader = formatDayHeader(now.toLocalDate())
        if (group.isBlank()) {
            return ScheduleWidgetState(
                dayLabel = dayHeader,
                status = "",
                groupLabel = "",
                hasLesson = false,
                isLive = false,
                start = "",
                end = "",
                title = "Выбери учебную группу",
                type = "Пары и аудитории появятся здесь",
                room = "",
                stripeColorArgb = 0xFF2563EB.toInt(),
                progress = null,
                upcoming = emptyList(),
                footer = "Нажми, чтобы указать группу Сириуса",
                remainingLabel = "",
            )
        }
        val day = today.filter { it.startsAt() != null }.sortedBy { it.start }
        val tom = tomorrow.filter { it.startsAt() != null }.sortedBy { it.start }
        val snap = ScheduleNow.at(day, now)
        val current = snap.current
        val next = snap.next

        val focus = current ?: next ?: tom.firstOrNull()
        val isTomorrow = current == null && next == null && focus != null

        if (focus == null) {
            return ScheduleWidgetState(
                dayLabel = dayHeader,
                status = if (day.isEmpty()) "· Свободно" else "· На сегодня всё",
                groupLabel = group,
                hasLesson = false,
                isLive = false,
                start = "",
                end = "",
                title = if (day.isEmpty()) "Сегодня пар нет" else "Пары на сегодня закончились",
                type = "Отличное время разобрать конспекты",
                room = "",
                stripeColorArgb = 0xFF10B981.toInt(),
                progress = null,
                upcoming = emptyList(),
                footer = "Открой расписание на неделю",
                remainingLabel = "",
            )
        }

        val status = when {
            current != null -> "· Сейчас, ещё ${formatDuration(snap.minutesLeft ?: 0)}"
            next != null && (snap.minutesToNext ?: 999) <= 180 -> "· Через ${formatDuration(snap.minutesToNext ?: 0)}"
            next != null -> "· Сегодня в ${next.start}"
            else -> "· Завтра в ${focus.start}"
        }

        val remainingToday = day.count { l ->
            val e = l.endsAt() ?: l.startsAt()?.plusMinutes(90)
            e != null && now.isBefore(e)
        }

        val sourceList = if (isTomorrow) tom else day
        val focusIdx = sourceList.indexOfFirst { it === focus }.takeIf { it >= 0 } ?: 0
        val upcoming = sourceList.drop(focusIdx + 1).take(2).map { l ->
            UpcomingLessonRow(
                time = l.start,
                title = l.discipline,
                room = roomOf(l),
                dotColorArgb = lessonAccentArgb(l.type),
            )
        }

        val footer = when {
            upcoming.isNotEmpty() -> {
                val first = upcoming.first()
                val r = if (first.room.isNotEmpty()) " · ${first.room}" else ""
                "Дальше · ${first.time} ${first.title}$r"
            }
            isTomorrow -> "Завтра ${tom.size} ${ruPlural(tom.size, "пара", "пары", "пар")} · до ${tom.last().end}"
            day.isNotEmpty() -> "Последняя пара на сегодня · до ${day.last().end}"
            else -> "Открой расписание на неделю"
        }

        val remainingLabel = when {
            isTomorrow -> "${tom.size} ${ruPlural(tom.size, "пара", "пары", "пар")}"
            remainingToday > 1 -> "ещё $remainingToday ${ruPlural(remainingToday, "пара", "пары", "пар")}"
            remainingToday == 1 -> "финальная"
            else -> ""
        }

        return ScheduleWidgetState(
            dayLabel = if (isTomorrow) "Завтра" else dayHeader,
            status = status,
            groupLabel = group,
            hasLesson = true,
            isLive = current != null,
            start = focus.start,
            end = focus.end,
            title = focus.discipline,
            type = focus.type.ifBlank { "Занятие" },
            room = roomOf(focus),
            stripeColorArgb = lessonAccentArgb(focus.type),
            progress = if (current != null) lessonProgress(current, now) else null,
            upcoming = upcoming,
            footer = footer,
            remainingLabel = remainingLabel,
        )
    }

    fun buildCompactLesson(
        group: String,
        today: List<Lesson>,
        tomorrow: List<Lesson>,
        now: LocalDateTime,
    ): CompactLessonState {
        if (group.isBlank()) {
            return CompactLessonState(
                badge = "СИРИУС",
                room = "",
                time = "",
                endTime = "",
                title = "Выбери группу",
                subtitle = "Расписание появится здесь",
                stripeColorArgb = 0xFF2563EB.toInt(),
                progress = null,
                footer = "Нажми для настройки",
                counter = "",
            )
        }
        val day = today.filter { it.startsAt() != null }.sortedBy { it.start }
        val tom = tomorrow.filter { it.startsAt() != null }.sortedBy { it.start }
        val snap = ScheduleNow.at(day, now)
        val current = snap.current
        val next = snap.next
        val focus = current ?: next ?: tom.firstOrNull()

        if (focus == null) {
            return CompactLessonState(
                badge = "СВОБОДНО",
                room = "",
                time = "",
                endTime = "",
                title = if (day.isEmpty()) "Сегодня пар нет" else "На сегодня всё",
                subtitle = group,
                stripeColorArgb = 0xFF10B981.toInt(),
                progress = null,
                footer = "Открой расписание",
                counter = "",
            )
        }

        val isTomorrow = current == null && next == null
        val badge = when {
            current != null -> "● СЕЙЧАС"
            next != null && (snap.minutesToNext ?: 999) <= 60 -> "СКОРО"
            next != null -> "ДАЛЬШЕ"
            else -> "ЗАВТРА"
        }
        val room = roomOf(focus)
        val sourceList = if (isTomorrow) tom else day
        val idx = (sourceList.indexOfFirst { it === focus } + 1).coerceAtLeast(1)
        val counter = if (sourceList.isNotEmpty()) "$idx / ${sourceList.size}" else ""
        val subtitle = focus.type.ifBlank { group }
        val footer = when {
            current != null -> "Ещё ${formatDuration(snap.minutesLeft ?: 0)}"
            next != null && (snap.minutesToNext ?: 999) <= 180 -> "Через ${formatDuration(snap.minutesToNext ?: 0)}"
            isTomorrow -> "Завтра · ${tom.size} ${ruPlural(tom.size, "пара", "пары", "пар")}"
            else -> "Сегодня · ${day.size} ${ruPlural(day.size, "пара", "пары", "пар")}"
        }
        return CompactLessonState(
            badge = badge,
            room = room,
            time = focus.start,
            endTime = if (focus.end.isNotBlank()) "– ${focus.end}" else "",
            title = focus.discipline,
            subtitle = subtitle,
            stripeColorArgb = lessonAccentArgb(focus.type),
            progress = if (current != null) lessonProgress(current, now) else null,
            footer = footer,
            counter = counter,
        )
    }

    fun buildStudySummary(
        group: String,
        today: List<Lesson>,
        tomorrow: List<Lesson>,
        now: LocalDateTime,
        nowMillis: Long,
        nextExam: Exam?,
        avgGrade: Double?,
        notebooksCount: Int,
    ): StudySummaryState {
        val sched = buildSchedule(group, today, tomorrow, now)
        val badge = when {
            sched.isLive -> "Идёт пара"
            sched.hasLesson && sched.status.contains("Через") -> sched.status.removePrefix("· ")
            group.isNotBlank() -> group
            else -> "Сегодня"
        }
        val leftTime = when {
            sched.hasLesson && sched.end.isNotBlank() -> "${sched.start} – ${sched.end}"
            sched.hasLesson -> sched.start
            else -> "Расписание"
        }
        val leftTitle = sched.title
        val leftSub = if (sched.hasLesson) {
            listOf(sched.type, sched.room).filter { it.isNotBlank() }.joinToString(" · ")
        } else {
            sched.type
        }

        val (rightLabel, rightBig, rightSub, target) = when {
            nextExam != null -> {
                val days = ExamPlan.daysLeft(nextExam.at, nowMillis)
                val big = if (days == 0) "Сегодня" else "$days ${ruPlural(days, "дн", "дн", "дн")}"
                Quad("ДО ЭКЗАМЕНА", big, nextExam.subject, StudySummaryState.RightTarget.EXAMS)
            }
            avgGrade != null -> {
                Quad("СРЕДНИЙ БАЛЛ", "%.2f".format(ru, avgGrade), "ЛКС · Сириус", StudySummaryState.RightTarget.GRADES)
            }
            else -> {
                Quad(
                    "КОНСПЕКТЫ",
                    notebooksCount.toString(),
                    ruPlural(notebooksCount, "тетрадь", "тетради", "тетрадей"),
                    StudySummaryState.RightTarget.NOTEBOOKS,
                )
            }
        }
        return StudySummaryState(
            badge = badge,
            leftTime = leftTime,
            leftTitle = leftTitle,
            leftSub = leftSub,
            leftDotColorArgb = sched.stripeColorArgb,
            progress = sched.progress,
            rightLabel = rightLabel,
            rightBig = rightBig,
            rightSub = rightSub,
            rightTarget = target,
        )
    }

    fun buildNotebooks(all: List<NotebookMeta>): NotebooksWidgetState {
        val countLabel = if (all.isEmpty()) {
            "· пока пусто"
        } else {
            "· ${all.size} ${ruPlural(all.size, "тетрадь", "тетради", "тетрадей")}"
        }
        val items = all.take(3).map { m ->
            val pages = "${m.pages.size} стр."
            val meta = if (m.audioTracks.isNotEmpty()) "$pages · аудио" else pages
            NotebookWidgetItem(
                id = m.id,
                title = m.title.ifBlank { "Тетрадь" },
                metaLabel = meta,
                hasAudio = m.audioTracks.isNotEmpty(),
            )
        }
        return NotebooksWidgetState(countLabel = countLabel, items = items)
    }

    /**
     * Ближайший момент времени, когда содержимое виджетов расписания устареет:
     * - во время идущей пары — через 15 минут (чтобы обновлялась полоса прогресса) или в момент конца пары;
     * - до следующей пары сегодня — за 1 минуту после её начала (или в момент начала);
     * - если пары на сегодня закончились — в 00:01 следующих суток (смена «Завтра» → «Сегодня»).
     */
    fun nextRefreshAt(today: List<Lesson>, tomorrow: List<Lesson>, now: LocalDateTime): LocalDateTime? {
        val day = today.filter { it.startsAt() != null }.sortedBy { it.startsAt() }
        val tom = tomorrow.filter { it.startsAt() != null }.sortedBy { it.startsAt() }
        if (day.isEmpty() && tom.isEmpty()) return null

        val snap = ScheduleNow.at(day, now)
        val current = snap.current
        if (current != null) {
            val end = current.endsAt() ?: current.startsAt()!!.plusMinutes(90)
            val tick = now.plusMinutes(15)
            return if (tick.isBefore(end)) tick else end.plusSeconds(5)
        }
        val next = snap.next
        if (next != null) {
            return next.startsAt()!!.plusSeconds(5)
        }
        val nextMidnight = now.toLocalDate().plusDays(1).atTime(0, 1)
        val firstTom = tom.firstOrNull()?.startsAt()?.plusSeconds(5)
        return when {
            firstTom != null && firstTom.isBefore(nextMidnight) -> firstTom
            tom.isNotEmpty() -> nextMidnight
            else -> null
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
