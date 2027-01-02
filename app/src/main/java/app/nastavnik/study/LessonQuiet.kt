package app.nastavnik.study

import android.app.AlarmManager
import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.service.notification.Condition
import android.service.notification.ZenPolicy
import app.nastavnik.app
import app.nastavnik.schedule.Lesson
import app.nastavnik.ui.MainActivity
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * «Тихо на парах»: на время пары телефон сам уходит в «Не беспокоить» и сам выходит после неё.
 *
 * Сделано системным режимом (AutomaticZenRule), а не прямым переключением «Не беспокоить»: система сама
 * совмещает его с режимами человека — если он уже включил «Не беспокоить» вручную, конец пары его не выключит.
 * В Android 15+ режим виден в настройках как «Пара» (тип «по расписанию»), его можно донастроить там.
 * Повторные звонки проходят — чтобы не пропустить важное.
 */
object LessonQuiet {
    const val ACTION = "app.nastavnik.QUIET"
    private const val REQUEST = 7701
    private const val CONDITION_URI = "condition://app.nastavnik/lesson"
    private fun conditionUri(): Uri = Uri.parse(CONDITION_URI)

    private fun nm(context: Context) = context.getSystemService(NotificationManager::class.java)

    /** Есть ли у приложения доступ к «Не беспокоить» (выдаётся человеком в настройках системы). */
    fun hasAccess(context: Context): Boolean = runCatching { nm(context)!!.isNotificationPolicyAccessGranted }.getOrDefault(false)

    fun accessIntent(): Intent = Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)

    private fun pending(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, REQUEST, Intent(context, AlarmReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun ruleId(context: Context): String? {
        val nm = nm(context) ?: return null
        val saved = context.app.settings.quietRuleId()
        if (saved.isNotEmpty() && runCatching { nm.getAutomaticZenRule(saved) }.getOrNull() != null) return saved
        val policy = ZenPolicy.Builder()
            .disallowAllSounds()
            .allowAlarms(true)
            .allowRepeatCallers(true)
            .allowCalls(ZenPolicy.PEOPLE_TYPE_STARRED)
            .build()
        val activity = ComponentName(context, MainActivity::class.java)
        val rule = if (Build.VERSION.SDK_INT >= 35) {
            AutomaticZenRule.Builder("Пара", conditionUri())
                .setType(AutomaticZenRule.TYPE_SCHEDULE_TIME)
                .setConfigurationActivity(activity)
                .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                .setZenPolicy(policy)
                .setTriggerDescription("Во время пар по расписанию")
                .setManualInvocationAllowed(false)
                .build()
        } else {
            AutomaticZenRule("Пара", null, activity, conditionUri(), policy, NotificationManager.INTERRUPTION_FILTER_PRIORITY, true)
        }
        val id = nm.addAutomaticZenRule(rule) ?: return null
        context.app.settings.setQuietRuleId(id)
        return id
    }

    /**
     * Вычисляет текущее и ближайшее окно тишины с учётом паузы «Я не на паре»
     * (только текущая пара до [skipUntilMs] или весь день [skipTodayDate]).
     */
    internal fun computeQuietWindow(
        lessonsByDay: List<Pair<LocalDate, List<Lesson>>>,
        now: LocalDateTime,
        skipUntilMs: Long,
        skipTodayDate: String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Pair<LocalDateTime?, LocalDateTime?> {
        var current: LocalDateTime? = null
        var next: LocalDateTime? = null
        for ((date, lessons) in lessonsByDay) {
            if (skipTodayDate.isNotEmpty() && date.toString() == skipTodayDate) continue
            for (l in lessons) {
                val s = l.startsAt() ?: continue
                val e = l.endsAt() ?: s.plusMinutes(90)
                val endMs = e.atZone(zone).toInstant().toEpochMilli()
                if (skipUntilMs > 0L && endMs <= skipUntilMs + 1_000L) continue
                if (!now.isBefore(s) && now.isBefore(e)) {
                    if (current == null || e.isAfter(current)) current = e
                } else if (s.isAfter(now) && (next == null || s.isBefore(next))) {
                    next = s
                }
            }
            if (next != null) break
        }
        return current to next
    }

    /** Включить или выключить тишину по текущему времени и запланировать следующую смену. */
    suspend fun update(context: Context) {
        val app = context.app
        val nm = nm(context) ?: return
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = pending(context)
        am?.cancel(pi)
        if (!app.settings.quietLessons() || !hasAccess(context)) {
            disable(context)
            return
        }
        val id = runCatching { ruleId(context) }.getOrNull() ?: return
        val now = LocalDateTime.now()
        val today = LocalDate.now()
        val lessonsByDay = (0L..7L).map { d ->
            val date = today.plusDays(d)
            date to app.schedule.day(date)
        }
        val (current, next) = computeQuietWindow(
            lessonsByDay = lessonsByDay,
            now = now,
            skipUntilMs = app.settings.quietSkipUntilMs(),
            skipTodayDate = app.settings.quietSkipTodayDate(),
        )
        val quiet = current != null
        runCatching {
            nm.setAutomaticZenRuleState(
                id,
                Condition(conditionUri(), if (quiet) "Идёт пара" else "Перемена", if (quiet) Condition.STATE_TRUE else Condition.STATE_FALSE),
            )
        }
        val at = (current ?: next) ?: return
        val ms = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        runCatching {
            val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am!!.canScheduleExactAlarms()
            if (exact) am!!.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
            else am!!.setWindow(AlarmManager.RTC_WAKEUP, ms, 60_000L, pi)
        }
    }

    /** Пауза «Тихо на парах» только на этой паре — до её конца. */
    suspend fun skipLesson(context: Context, lessonEndMs: Long, isPreview: Boolean = false) {
        val app = context.app
        val until = lessonEndMs.coerceAtLeast(System.currentTimeMillis() + 5 * 60_000L)
        app.settings.setQuietSkipTodayDate("")
        app.settings.setQuietSkipUntilMs(until)
        runCatching { update(context) }
        if (isPreview) {
            runCatching { LiveNotifications.preview(context) }
        } else {
            runCatching { LiveNotifications.updateLesson(context) }
        }
    }

    /** «Вообще сегодня нету»: выключает тишину и живое уведомление до завтра. */
    suspend fun skipAllToday(context: Context) {
        val app = context.app
        val today = LocalDate.now()
        val tomorrowMs = today.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        app.settings.setQuietSkipTodayDate(today.toString())
        app.settings.setQuietSkipUntilMs(tomorrowMs)
        runCatching { update(context) }
        runCatching { LiveNotifications.cancel(context) }
    }

    /** Вернуть обычный режим «Тихо на парах». */
    suspend fun restore(context: Context, isPreview: Boolean = false) {
        context.app.settings.clearQuietSkip()
        runCatching { update(context) }
        if (isPreview) {
            runCatching { LiveNotifications.preview(context) }
        } else {
            runCatching { LiveNotifications.updateLesson(context) }
        }
    }

    /** Убрать режим совсем — «Не беспокоить» от пары сразу выключится. */
    fun disable(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(pending(context))
        val id = context.app.settings.quietRuleId()
        if (id.isEmpty()) return
        runCatching { nm(context)?.removeAutomaticZenRule(id) }
        context.app.settings.setQuietRuleId("")
    }
}
