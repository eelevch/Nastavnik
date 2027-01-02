package app.nastavnik.study

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.view.View
import android.widget.RemoteViews
import app.nastavnik.BuildConfig
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.ui.MainActivity
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicLong

/**
 * Центральный координатор всех 4 виджетов рабочего стола «Наставник · Сириус» в стандартном дизайне:
 * 1. [StudyWidget] — «Наставник · Сводка» (4×2 Bento: текущая пара + синяя KPI-плитка + 3 быстрых действия)
 * 2. [ScheduleWidget] — «Расписание дня» (4×2: текущая пара с прогрессом + таймлайн следующих пар)
 * 3. [NotebooksWidget] — «Конспекты» (4×2: полка тетрадей с синей карточкой «+ Новая» и 3 превью)
 * 4. [CompactLessonWidget] — «Следующая пара» (2×2: фирменная синяя карточка с крупным временем и прогрессом)
 */
object AppWidgets {
    const val ACTION_REFRESH = "app.nastavnik.widget.REFRESH"

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> },
    )

    fun hasAnyWidgets(context: Context): Boolean {
        if (BuildConfig.MASS) return false
        val mgr = AppWidgetManager.getInstance(context.applicationContext) ?: return false
        return listOf(
            StudyWidget::class.java,
            ScheduleWidget::class.java,
            NotebooksWidget::class.java,
            CompactLessonWidget::class.java,
        ).any { cls ->
            runCatching { mgr.getAppWidgetIds(ComponentName(context.applicationContext, cls)).isNotEmpty() }.getOrDefault(false)
        }
    }

    fun refreshAll(context: Context) {
        if (BuildConfig.MASS) return
        val appCtx = context.applicationContext
        val manager = AppWidgetManager.getInstance(appCtx) ?: return
        scope.launch {
            runCatching { updateStudy(appCtx, manager) }
            runCatching { updateSchedule(appCtx, manager) }
            runCatching { updateNotebooks(appCtx, manager) }
            runCatching { updateCompactLesson(appCtx, manager) }
            runCatching { Alarms.scheduleNextWidgetRefresh(appCtx) }
        }
    }

    private fun isNightMode(context: Context): Boolean {
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return uiMode == Configuration.UI_MODE_NIGHT_YES
    }

    internal suspend fun updateStudy(context: Context, manager: AppWidgetManager, explicitIds: IntArray? = null) {
        val ids = explicitIds ?: manager.getAppWidgetIds(ComponentName(context, StudyWidget::class.java))
        if (ids.isEmpty()) return
        manager.updateAppWidget(ids, buildStudyViews(context))
    }

    internal suspend fun updateSchedule(context: Context, manager: AppWidgetManager, explicitIds: IntArray? = null) {
        val ids = explicitIds ?: manager.getAppWidgetIds(ComponentName(context, ScheduleWidget::class.java))
        if (ids.isEmpty()) return
        manager.updateAppWidget(ids, buildScheduleViews(context))
    }

    internal suspend fun updateNotebooks(context: Context, manager: AppWidgetManager, explicitIds: IntArray? = null) {
        val ids = explicitIds ?: manager.getAppWidgetIds(ComponentName(context, NotebooksWidget::class.java))
        if (ids.isEmpty()) return
        manager.updateAppWidget(ids, buildNotebooksViews(context))
    }

    internal suspend fun updateCompactLesson(context: Context, manager: AppWidgetManager, explicitIds: IntArray? = null) {
        val ids = explicitIds ?: manager.getAppWidgetIds(ComponentName(context, CompactLessonWidget::class.java))
        if (ids.isEmpty()) return
        manager.updateAppWidget(ids, buildCompactLessonViews(context))
    }

    private suspend fun buildStudyViews(context: Context): RemoteViews {
        val a = context.app
        val now = LocalDateTime.now()
        val nowMs = System.currentTimeMillis()
        val group = a.settings.scheduleGroup()
        val today = if (group.isNotBlank()) runCatching { a.schedule.day(LocalDate.now()) }.getOrDefault(emptyList()) else emptyList()
        val tomorrow = if (group.isNotBlank()) runCatching { a.schedule.day(LocalDate.now().plusDays(1)) }.getOrDefault(emptyList()) else emptyList()
        val exam = runCatching { a.study.nextExam(nowMs) }.getOrNull()
        val avgGrade = runCatching { a.grades.journal.value?.averageMark }.getOrNull()
        val nbCount = runCatching { a.notebooks.store.list().size }.getOrDefault(0)

        val st = WidgetModels.buildStudySummary(group, today, tomorrow, now, nowMs, exam, avgGrade, nbCount)
        val views = RemoteViews(context.packageName, R.layout.widget_study)
        views.setTextViewText(R.id.widget_badge, st.badge)
        views.setInt(R.id.widget_left_dot, "setColorFilter", st.leftDotColorArgb)
        views.setTextViewText(R.id.widget_left_time, st.leftTime)
        views.setTextViewText(R.id.widget_due, st.leftTitle)
        views.setTextViewText(R.id.widget_exam, st.leftSub)
        views.setTextViewText(R.id.widget_metric_label, st.rightLabel)
        views.setTextViewText(R.id.widget_metric_big, st.rightBig)
        views.setTextViewText(R.id.widget_metric_sub, st.rightSub)

        val prog = st.progress
        if (prog != null) {
            views.setViewVisibility(R.id.widget_left_progress, View.VISIBLE)
            views.setImageViewBitmap(R.id.widget_left_progress, WidgetArt.progressBarBitmap(280, 10, prog, st.leftDotColorArgb))
        } else {
            views.setViewVisibility(R.id.widget_left_progress, View.GONE)
        }

        val rightScreen = when (st.rightTarget) {
            StudySummaryState.RightTarget.EXAMS -> MainActivity.SCREEN_EXAMS
            StudySummaryState.RightTarget.GRADES -> MainActivity.SCREEN_GRADES
            StudySummaryState.RightTarget.NOTEBOOKS -> MainActivity.SCREEN_NOTEBOOKS
        }
        views.setOnClickPendingIntent(R.id.widget_left_tile, openScreen(context, MainActivity.SCREEN_SCHEDULE, 101))
        views.setOnClickPendingIntent(R.id.widget_right_tile, openScreen(context, rightScreen, 102))
        views.setOnClickPendingIntent(R.id.widget_review, openScreen(context, MainActivity.SCREEN_SCHEDULE, 103))
        views.setOnClickPendingIntent(R.id.widget_notebook, openScreen(context, MainActivity.SCREEN_NOTEBOOKS, 104))
        views.setOnClickPendingIntent(R.id.widget_new_note, openScreen(context, MainActivity.ACTION_NEW_NOTEBOOK, 106))
        views.setOnClickPendingIntent(R.id.widget_root, openScreen(context, MainActivity.SCREEN_HOME, 105))
        return views
    }

    private suspend fun buildScheduleViews(context: Context): RemoteViews {
        val a = context.app
        val now = LocalDateTime.now()
        val group = a.settings.scheduleGroup()
        val today = if (group.isNotBlank()) runCatching { a.schedule.day(LocalDate.now()) }.getOrDefault(emptyList()) else emptyList()
        val tomorrow = if (group.isNotBlank()) runCatching { a.schedule.day(LocalDate.now().plusDays(1)) }.getOrDefault(emptyList()) else emptyList()

        val st = WidgetModels.buildSchedule(group, today, tomorrow, now)
        val views = RemoteViews(context.packageName, R.layout.widget_schedule)
        views.setTextViewText(R.id.ws_day_label, st.dayLabel)
        if (st.status.isNotBlank()) {
            views.setViewVisibility(R.id.ws_status, View.VISIBLE)
            views.setTextViewText(R.id.ws_status, st.status)
        } else {
            views.setViewVisibility(R.id.ws_status, View.GONE)
        }
        if (st.groupLabel.isNotBlank()) {
            views.setViewVisibility(R.id.ws_group, View.VISIBLE)
            views.setTextViewText(R.id.ws_group, st.groupLabel)
        } else {
            views.setViewVisibility(R.id.ws_group, View.GONE)
        }

        val night = isNightMode(context)
        val accentColor = WidgetModels.lessonAccentArgb(st.type, night)
        views.setViewVisibility(R.id.ws_time_col, if (st.hasLesson) View.VISIBLE else View.GONE)
        views.setTextViewText(R.id.ws_start, st.start)
        views.setTextViewText(R.id.ws_end, st.end)
        views.setInt(R.id.ws_stripe, "setColorFilter", accentColor)
        views.setTextViewText(R.id.ws_title, st.title)
        views.setTextViewText(R.id.ws_type, st.type)
        if (st.hasLesson) {
            views.setTextColor(R.id.ws_type, accentColor)
        }
        if (st.room.isNotBlank()) {
            views.setViewVisibility(R.id.ws_room, View.VISIBLE)
            views.setTextViewText(R.id.ws_room, st.room)
        } else {
            views.setViewVisibility(R.id.ws_room, View.GONE)
        }

        val prog = st.progress
        if (prog != null) {
            views.setViewVisibility(R.id.ws_progress, View.VISIBLE)
            views.setImageViewBitmap(R.id.ws_progress, WidgetArt.progressBarBitmap(420, 11, prog, accentColor))
        } else {
            views.setViewVisibility(R.id.ws_progress, View.GONE)
        }

        val u0 = st.upcoming.getOrNull(0)
        val u1 = st.upcoming.getOrNull(1)
        if (u0 != null) {
            views.setViewVisibility(R.id.ws_next_row_1, View.VISIBLE)
            views.setTextViewText(R.id.ws_next_time_1, u0.time)
            views.setInt(R.id.ws_next_dot_1, "setColorFilter", u0.dotColorArgb)
            views.setTextViewText(R.id.ws_next_title_1, u0.title)
            views.setTextViewText(R.id.ws_next_room_1, u0.room)
            views.setViewVisibility(R.id.ws_footer, View.GONE)
        } else {
            views.setViewVisibility(R.id.ws_next_row_1, View.GONE)
            views.setViewVisibility(R.id.ws_footer, View.VISIBLE)
            views.setTextViewText(R.id.ws_footer, st.footer)
        }
        if (u1 != null) {
            views.setViewVisibility(R.id.ws_next_divider, View.VISIBLE)
            views.setViewVisibility(R.id.ws_next_row_2, View.VISIBLE)
            views.setTextViewText(R.id.ws_next_time_2, u1.time)
            views.setInt(R.id.ws_next_dot_2, "setColorFilter", u1.dotColorArgb)
            views.setTextViewText(R.id.ws_next_title_2, u1.title)
            views.setTextViewText(R.id.ws_next_room_2, u1.room)
        } else {
            views.setViewVisibility(R.id.ws_next_divider, View.GONE)
            views.setViewVisibility(R.id.ws_next_row_2, View.GONE)
        }

        views.setOnClickPendingIntent(R.id.ws_root, openScreen(context, MainActivity.SCREEN_SCHEDULE, 201))
        views.setOnClickPendingIntent(R.id.ws_refresh, refreshBroadcast(context, ScheduleWidget::class.java, 202))
        return views
    }

    private suspend fun buildNotebooksViews(context: Context): RemoteViews {
        val a = context.app
        val store = a.notebooks.store
        val all = runCatching { store.list() }.getOrDefault(emptyList())
        val st = WidgetModels.buildNotebooks(all)
        val night = isNightMode(context)
        val views = RemoteViews(context.packageName, R.layout.widget_notebooks)
        views.setTextViewText(R.id.wn_count, st.countLabel)

        val itemIds = intArrayOf(R.id.wn_item_0, R.id.wn_item_1, R.id.wn_item_2)
        val thumbIds = intArrayOf(R.id.wn_thumb_0, R.id.wn_thumb_1, R.id.wn_thumb_2)
        val titleIds = intArrayOf(R.id.wn_title_0, R.id.wn_title_1, R.id.wn_title_2)
        val metaIds = intArrayOf(R.id.wn_meta_0, R.id.wn_meta_1, R.id.wn_meta_2)

        if (st.items.isEmpty()) {
            views.setViewVisibility(R.id.wn_empty, View.VISIBLE)
            views.setViewVisibility(R.id.wn_grid, View.GONE)
        } else {
            views.setViewVisibility(R.id.wn_empty, View.GONE)
            views.setViewVisibility(R.id.wn_grid, View.VISIBLE)
            for (i in 0 until 3) {
                val item = st.items.getOrNull(i)
                if (item == null) {
                    views.setViewVisibility(itemIds[i], View.INVISIBLE)
                } else {
                    views.setViewVisibility(itemIds[i], View.VISIBLE)
                    views.setTextViewText(titleIds[i], item.title)
                    views.setTextViewText(metaIds[i], item.metaLabel)
                    val thumb = WidgetArt.notebookThumbBitmap(
                        file = store.thumb(item.id),
                        widthPx = 176,
                        heightPx = 204,
                        radiusPx = 26f,
                        hasAudio = item.hasAudio,
                        isNight = night,
                    )
                    views.setImageViewBitmap(thumbIds[i], thumb)
                    views.setOnClickPendingIntent(itemIds[i], openNotebook(context, item.id, 310 + i))
                }
            }
        }
        views.setOnClickPendingIntent(R.id.wn_new_btn, openScreen(context, MainActivity.ACTION_NEW_NOTEBOOK, 301))
        views.setOnClickPendingIntent(R.id.wn_empty, openScreen(context, MainActivity.ACTION_NEW_NOTEBOOK, 302))
        views.setOnClickPendingIntent(R.id.wn_all_btn, openScreen(context, MainActivity.SCREEN_NOTEBOOKS, 304))
        views.setOnClickPendingIntent(R.id.wn_root, openScreen(context, MainActivity.SCREEN_NOTEBOOKS, 303))
        return views
    }

    private suspend fun buildCompactLessonViews(context: Context): RemoteViews {
        val a = context.app
        val now = LocalDateTime.now()
        val group = a.settings.scheduleGroup()
        val today = if (group.isNotBlank()) runCatching { a.schedule.day(LocalDate.now()) }.getOrDefault(emptyList()) else emptyList()
        val tomorrow = if (group.isNotBlank()) runCatching { a.schedule.day(LocalDate.now().plusDays(1)) }.getOrDefault(emptyList()) else emptyList()

        val st = WidgetModels.buildCompactLesson(group, today, tomorrow, now)
        val views = RemoteViews(context.packageName, R.layout.widget_compact_lesson)
        views.setTextViewText(R.id.wc_badge, st.badge)
        if (st.room.isNotBlank()) {
            views.setViewVisibility(R.id.wc_room, View.VISIBLE)
            views.setTextViewText(R.id.wc_room, st.room)
        } else {
            views.setViewVisibility(R.id.wc_room, View.GONE)
        }
        if (st.time.isNotBlank()) {
            views.setViewVisibility(R.id.wc_time_row, View.VISIBLE)
            views.setTextViewText(R.id.wc_time, st.time)
            views.setTextViewText(R.id.wc_end, st.endTime)
        } else {
            views.setViewVisibility(R.id.wc_time_row, View.GONE)
        }
        views.setTextViewText(R.id.wc_title, st.title)
        views.setTextViewText(R.id.wc_sub, st.subtitle)
        views.setTextViewText(R.id.wc_footer, st.footer)
        if (st.counter.isNotBlank()) {
            views.setViewVisibility(R.id.wc_counter, View.VISIBLE)
            views.setTextViewText(R.id.wc_counter, st.counter)
        } else {
            views.setViewVisibility(R.id.wc_counter, View.GONE)
        }

        val prog = st.progress
        if (prog != null) {
            views.setViewVisibility(R.id.wc_progress, View.VISIBLE)
            views.setImageViewBitmap(R.id.wc_progress, WidgetArt.progressBarOnBlueBitmap(240, 10, prog))
        } else {
            views.setViewVisibility(R.id.wc_progress, View.GONE)
        }
        views.setOnClickPendingIntent(R.id.wc_root, openScreen(context, MainActivity.SCREEN_SCHEDULE, 401))
        return views
    }

    internal fun openScreen(context: Context, screen: String, code: Int): PendingIntent = PendingIntent.getActivity(
        context,
        code,
        Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_SCREEN, screen)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    internal fun openNotebook(context: Context, notebookId: Long, code: Int): PendingIntent = PendingIntent.getActivity(
        context,
        code,
        Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_NOTEBOOK)
            .putExtra(MainActivity.EXTRA_NOTEBOOK, notebookId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun refreshBroadcast(context: Context, cls: Class<*>, code: Int): PendingIntent = PendingIntent.getBroadcast(
        context,
        code,
        Intent(context, cls).setAction(ACTION_REFRESH),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    internal fun runAsync(receiver: AppWidgetProvider, timeoutMs: Long = 7_500L, block: suspend () -> Unit) {
        val pending = receiver.goAsync()
        scope.launch {
            try {
                withTimeoutOrNull(timeoutMs) {
                    runCatching { block() }
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** Виджет «Наставник · Сводка» (4×2). */
class StudyWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        AppWidgets.runAsync(this) { AppWidgets.updateStudy(context.applicationContext, manager, ids) }
    }

    companion object {
        /** Перерисовать все виджеты приложения. */
        fun refresh(context: Context) = AppWidgets.refreshAll(context)
    }
}

/** Виджет «Расписание дня» (4×2). */
class ScheduleWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        AppWidgets.runAsync(this) { AppWidgets.updateSchedule(context.applicationContext, manager, ids) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == AppWidgets.ACTION_REFRESH) {
            AppWidgets.runAsync(this) {
                val appCtx = context.applicationContext
                val sched = appCtx.app.schedule
                val mon = app.nastavnik.schedule.ScheduleText.monday(LocalDate.now())
                val nowMs = System.currentTimeMillis()
                val prev = lastManualRefreshAt.get()
                if (sched.group.isNotBlank() && sched.stale(mon) &&
                    nowMs - prev >= REFRESH_COOLDOWN_MS &&
                    lastManualRefreshAt.compareAndSet(prev, nowMs)
                ) {
                    withTimeoutOrNull(5_500L) {
                        runCatching { sched.refresh(mon, 2) }
                    }
                }
                val mgr = AppWidgetManager.getInstance(appCtx) ?: return@runAsync
                AppWidgets.updateSchedule(appCtx, mgr)
                AppWidgets.updateCompactLesson(appCtx, mgr)
                AppWidgets.updateStudy(appCtx, mgr)
            }
        }
    }

    companion object {
        private const val REFRESH_COOLDOWN_MS = 15_000L
        private val lastManualRefreshAt = AtomicLong(0L)
    }
}

/** Виджет «Конспекты» (4×2). */
class NotebooksWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        AppWidgets.runAsync(this) { AppWidgets.updateNotebooks(context.applicationContext, manager, ids) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == AppWidgets.ACTION_REFRESH) {
            AppWidgets.runAsync(this) {
                val mgr = AppWidgetManager.getInstance(context.applicationContext) ?: return@runAsync
                AppWidgets.updateNotebooks(context.applicationContext, mgr)
            }
        }
    }
}

/** Компактный виджет «Следующая пара» (2×2). */
class CompactLessonWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        AppWidgets.runAsync(this) { AppWidgets.updateCompactLesson(context.applicationContext, manager, ids) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == AppWidgets.ACTION_REFRESH) {
            AppWidgets.runAsync(this) {
                val mgr = AppWidgetManager.getInstance(context.applicationContext) ?: return@runAsync
                AppWidgets.updateCompactLesson(context.applicationContext, mgr)
            }
        }
    }
}
