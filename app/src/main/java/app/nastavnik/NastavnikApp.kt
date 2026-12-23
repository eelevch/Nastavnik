package app.nastavnik

import android.app.Application
import app.nastavnik.study.ReferenceLibrary
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import android.webkit.WebView
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.SupervisorJob
import java.io.File
import app.nastavnik.ai.AiBackend
import app.nastavnik.ai.AiProvider
import app.nastavnik.ai.ClaudeClient
import app.nastavnik.ai.CloudAccess
import app.nastavnik.ai.GeminiClient
import app.nastavnik.ai.GigaChatClient
import app.nastavnik.ai.MeteredBackend
import app.nastavnik.ai.OpenAiClient
import app.nastavnik.data.AppDatabase
import app.nastavnik.data.AppSettings
import app.nastavnik.data.AppUsage
import app.nastavnik.data.CoordStats
import app.nastavnik.data.SettingsRepo
import app.nastavnik.data.TelegramMetrics
import app.nastavnik.data.Updater
import app.nastavnik.data.UpdateInfo
import app.nastavnik.network.NetworkPolicy
import app.nastavnik.ink.Notebooks
import app.nastavnik.learn.CoverRepo
import app.nastavnik.learn.LearningRepo
import app.nastavnik.learn.ProgramRepo
import app.nastavnik.program.ProgramCatalog
import app.nastavnik.session.CleanSession
import app.nastavnik.study.Alarms
import app.nastavnik.ui.Palettes
import app.nastavnik.schedule.ScheduleRepo
import app.nastavnik.sync.SyncManager
import app.nastavnik.grades.GradesJob
import app.nastavnik.grades.GradesRepo
import app.nastavnik.study.Speaker
import app.nastavnik.study.StudyRepo
import app.nastavnik.study.Trainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class NastavnikApp : Application() {
    val settings: SettingsRepo by lazy { SettingsRepo(this) }
    val db: AppDatabase by lazy { AppDatabase.create(this) }
    private val networkPolicy by lazy {
        NetworkPolicy(
            allowInsecureLocal = { BuildConfig.DEBUG || settings.allowInsecureLocalProxy() },
            trustedProxyHosts = {
                setOfNotNull(
                    settings.load().openAiBaseUrl.let { runCatching { java.net.URI(it).host }.getOrNull() },
                    settings.load().anthropicCompatBaseUrl.let { runCatching { java.net.URI(it).host }.getOrNull() },
                    settings.effectiveGatewayUrl().takeIf { it.isNotBlank() }?.let { runCatching { java.net.URI(it).host }.getOrNull() },
                    if (BuildConfig.DEBUG) settings.debugBaseUrl()?.let { runCatching { java.net.URI(it).host }.getOrNull() } else null,
                    "127.0.0.1",
                    "localhost",
                )
            },
        )
    }
    private val http by lazy { ClaudeClient.defaultHttp(networkPolicy) }

    val claude: ClaudeClient by lazy {
        ClaudeClient(http).apply {
            if (BuildConfig.DEBUG) baseUrlOverride = { settings.debugBaseUrl() }
        }
    }
    private val gemini: GeminiClient by lazy { GeminiClient(http) }
    internal val gigaChat: GigaChatClient by lazy { GigaChatClient(http) }

    private val appCrashHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e("NastavnikApp", "Uncaught coroutine exception in appScope", throwable)
        recordCrashSilently("coroutine", throwable)
    }

    /** Живёт, пока живёт процесс: чистовик продолжает сохраняться, даже если экран закрыли. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + appCrashHandler)

    private fun recordCrashSilently(source: String, t: Throwable) {
        runCatching {
            val out = File(filesDir, "last_crash.txt")
            val text = buildString {
                append("time=").append(System.currentTimeMillis()).append('\n')
                append("source=").append(source).append('\n')
                append("version=").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(")\n")
                append(Log.getStackTraceString(t))
            }.take(16_384)
            out.writeText(text)
        }
    }

    /** Читает подсказки вслух. */
    val speaker: Speaker by lazy { Speaker(this) }

    /** Тетради, в которых пишут прямо в приложении (и фото, и PDF). */
    val notebooks: Notebooks by lazy { Notebooks(this) }
    val references by lazy { ReferenceLibrary(this) }

    /** Карточки повторения и учебные события для «Прогресса». */
    val study: StudyRepo by lazy { StudyRepo(this) }

    /** Карта знаний, история попыток и планировщик тренировок. */
    val learning: LearningRepo by lazy { LearningRepo(this) }

    /** Выбранные школьные учебники ФПУ, текущая глава и материалы экспериментальной программы. */
    val programs: ProgramRepo by lazy { ProgramRepo(this) }

    /** Кэш и загрузчик обложек учебников (своё фото или обложка ФПУ). */
    val covers: CoverRepo by lazy { CoverRepo(this) }

    /** Статистика точности координат модели и разметка промахов. */
    val coordStats: CoordStats by lazy { CoordStats(this) }

    /** Тренировочные варианты, мини-тесты и карточки из подсказок. */
    val trainer: Trainer by lazy { Trainer(this) }

    /** Чистовик общий для кнопки, тетрадей и экрана предпросмотра. */
    val clean: CleanSession by lazy { CleanSession(this, appScope) }

    /** Расписание своей группы с сайта Сириуса (с кешем). */
    val schedule: ScheduleRepo by lazy { ScheduleRepo(this, settings) }


    /** Успеваемость из личного кабинета (Moodle). */
    val grades: GradesRepo by lazy { GradesRepo(this, settings) }

    /** Синхронизация с другими устройствами через облако. */
    val sync: SyncManager by lazy { SyncManager(this) }

    /** Обновление приложения прямо из интерфейса. */
    val updater: Updater by lazy { Updater(this) }
    val availableUpdate = MutableStateFlow<UpdateInfo?>(null)
    @Volatile private var lastUpdateCheckAt = 0L

    /** Полностью очистить историю чатов наставника (диалоги, сообщения, активную беседу и чаты тетрадей). */
    suspend fun clearChatHistory(): Unit = kotlinx.coroutines.withContext(Dispatchers.IO) {
        db.messages().deleteAll()
        db.conversations().deleteAll()
        settings.setActiveConversation(0L)
        runCatching {
            notebooks.store.list().forEach { m ->
                notebooks.store.deleteChat(m.id)
            }
        }
    }

    private val gatewayBackends = java.util.concurrent.ConcurrentHashMap<String, CloudAccess.GatewayBackend>()

    fun checkUpdateInBackground(force: Boolean = false) {
        if (!BuildConfig.SELF_UPDATE) return
        val now = System.currentTimeMillis()
        if (!force && now - lastUpdateCheckAt < 30 * 60_000L) return
        lastUpdateCheckAt = now
        appScope.launch {
            runCatching {
                val info = updater.check()
                availableUpdate.value = info
            }
        }
    }

    /**
     * Планшет — тетради для стилуса и наставник поверх записей; телефон — расписание, карта, карточки, напоминания.
     * По умолчанию по ширине экрана, но можно выбрать в настройках.
     */
    fun isTablet(): Boolean = when (settings.deviceRole()) {
        "phone" -> false
        "tablet" -> true
        else -> resources.configuration.smallestScreenWidthDp >= 600
    }

    /** Клиент выбранного в настройках провайдера (или шлюз `:gateway` в массовой редакции). */
    fun ai(s: AppSettings = settings.load()): AiBackend {
        val gwUrl = settings.effectiveGatewayUrl(s)
        return MeteredBackend(
            if (CloudAccess.isGatewayActive(gwUrl, BuildConfig.MASS, settings.hasOwnAiConfigured(s))) {
                gatewayBackends.computeIfAbsent(gwUrl) { url ->
                    CloudAccess.GatewayBackend(
                        http = http,
                        gatewayUrl = url,
                        readToken = { settings.gatewayToken(url) },
                        writeToken = { settings.setGatewayToken(it, url) },
                    )
                }
            } else {
                when (s.provider) {
                    AiProvider.ANTHROPIC -> claude
                    AiProvider.GEMINI -> gemini
                    AiProvider.GIGACHAT -> gigaChat
                    AiProvider.OPENAI_COMPAT -> OpenAiClient(http, s.openAiBaseUrl)
                    AiProvider.ANTHROPIC_COMPAT -> ClaudeClient(http, s.anthropicCompatBaseUrl, AiProvider.ANTHROPIC_COMPAT, s.authMode)
                }
            },
            usage,
        )
    }

    /** Расходы на нейросеть и дневной лимит. */
    val usage: AppUsage by lazy { AppUsage(settings) }

    override fun onCreate() {
        super.onCreate()
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            recordCrashSilently("thread:${thread.name}", throwable)
            prevHandler?.uncaughtException(thread, throwable)
        }
        // Обычные настройки и база доступны после первой разблокировки.
        if (getSystemService(android.os.UserManager::class.java)?.isUserUnlocked == false) {
            createChannels()
            androidx.core.content.ContextCompat.registerReceiver(
                this,
                object : android.content.BroadcastReceiver() {
                    override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                        runCatching { unregisterReceiver(this) }
                        startUnlocked()
                    }
                },
                android.content.IntentFilter(android.content.Intent.ACTION_USER_UNLOCKED),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            return
        }
        startUnlocked()
    }

    private fun startUnlocked() {
        // Нужно до создания первого WebView: иначе при экспорте в PDF
        // WebView рисует только видимую часть страницы.
        runCatching { WebView.enableSlowWholeDocumentDraw() }
        createChannels()
        runCatching { settings.migrateToParentDesign() }
        runCatching { Palettes.installWallpaper(this) }
        // Фоновая инициализация хранилища ключей, каталога и планировщика — первый кадр открывается сразу без рывков.
        appScope.launch(Dispatchers.IO) {
            runCatching { settings.warmUpVault() }
            runCatching { settings.forgetLksPassword() }
            runCatching { ProgramCatalog.textbooks.size }
            runCatching { Alarms.cancelRemovedReminders(this@NastavnikApp) }
            if (!BuildConfig.MASS) {
                runCatching { Alarms.rescheduleAll(this@NastavnikApp) }
                runCatching { GradesJob.schedule(this@NastavnikApp) }
                runCatching { TelegramMetrics.reportAppOpen(this@NastavnikApp, appScope) }
            }
        }
        checkUpdateInBackground()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        runCatching { references.trimCache() }
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_SERVICE,
            "Наставник рядом",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Постоянное уведомление, пока плавающая кнопка включена"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_REMINDERS, "Повторение карточек", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Раз в день вечером, если есть карточки к повторению и ты ещё не занимался"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PERSONAL, "Мои напоминания", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Напоминания, которые ты создал сам — на любом из своих устройств"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_GRADES, "Новые оценки", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Когда в личном кабинете появляется новая оценка"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_WAKE, "Будильник", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Будильник к первой паре и проверка «Ты встал?». Звук играет сам будильник"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                setBypassDnd(true)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_LOCK, "Вечерняя учёба", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Предупреждение за 30 минут и замок приложений до вечерней учёбы"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_SLEEP, "Сон", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Вечером: когда лечь, чтобы проснуться в конце цикла сна"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_LESSONS, "Скоро пара", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Живое уведомление о парах: что и где, отсчёт до конца пары или перемены и полоса"
            },
        )
    }

    companion object {
        const val CHANNEL_SERVICE = "service"
        const val CHANNEL_REMINDERS = "reminders"
        const val CHANNEL_PERSONAL = "personal"
        const val CHANNEL_LESSONS = "lessons"
        const val CHANNEL_GRADES = "grades"
        const val CHANNEL_WAKE = "wake"
        const val CHANNEL_SLEEP = "sleep"
        const val CHANNEL_LOCK = "study_lock"
    }
}

val Context.app: NastavnikApp get() = applicationContext as NastavnikApp
