package app.nastavnik.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import app.nastavnik.BuildConfig
import app.nastavnik.ai.AiProvider
import app.nastavnik.ai.AuthMode
import app.nastavnik.ai.CloudAccess
import app.nastavnik.ai.ProxyConfig
import app.nastavnik.ai.ModelPresets
import app.nastavnik.ai.OpenAiClient
import app.nastavnik.ai.OpenAiCompatPresets
import app.nastavnik.ai.Strictness
import app.nastavnik.theme.MascotColor
import app.nastavnik.theme.MentorVisionStyle
import app.nastavnik.theme.TabBarPosition
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import java.io.File
import java.net.URI

enum class BubbleSide { LEFT, RIGHT }

/** Учебная цель ученика для персонализации плана и промта наставника. */
enum class LearnerGoal(val id: String, val label: String) {
    NONE("none", "Для школы и понимания"),
    OGE("oge", "Подготовка к ОГЭ"),
    EGE("ege", "Подготовка к ЕГЭ"),
    UNI("uni", "Учёба в вузе"),
    ;

    companion object {
        fun byId(id: String?): LearnerGoal = entries.firstOrNull { it.id == id } ?: NONE
    }
}

data class AppSettings(
    /** Какая нейросеть отвечает. */
    val provider: AiProvider,
    /** Модель наставника у выбранного провайдера. */
    val model: String,
    /** Модель для чистовика у выбранного провайдера. */
    val cleanModel: String,
    /** Адрес OpenAI-совместимого сервиса (для других провайдеров не используется). */
    val openAiBaseUrl: String,
    /** Адрес Claude-совместимого прокси (Claudex, CLIProxyAPI…), как ANTHROPIC_BASE_URL. */
    val anthropicCompatBaseUrl: String,
    /** Как передавать ключ Claude-совместимому прокси. */
    val authMode: AuthMode,
    /** Тихая проверка в фоне: через сколько секунд после того, как перестал писать (0 — выключена). */
    val watchPauseSec: Int,
    /** Насколько прозрачными становятся заметки, когда к ним подносят стилус (0.15…0.8). */
    val noteFadeAlpha: Float,
    /** Во сколько напомнить о карточках (час, -1 — не напоминать). */
    val reminderHour: Int,
    /** Наставник видит весь конспект: страницы, которые студент пролистал, уходят вместе с вопросом. */
    val seeNotebook: Boolean,
    val strictness: Strictness,
    val bubbleAlpha: Float,
    val bubbleSizeDp: Int,
    val bubbleSide: BubbleSide,
    val bubbleYFraction: Float,
    /** "auto" — приложение для записей, если найдено; "chooser" — всегда спрашивать; иначе "pkg/activity|action". */
    val sendTarget: String,
    val onboardingDone: Boolean,
    val projectionExplained: Boolean,
    val activeConversationId: Long,
    /** Тема: SYSTEM / LIGHT / DARK. Здесь, чтобы смена темы сразу доходила до экранов через [SettingsRepo.flow]. */
    val themeMode: String = "LIGHT",
    /** Быстрые ответы: меньше «размышлений» модели и меньше картинок в запросе. */
    val fastAnswers: Boolean = true,
    /** Оформление: светлая и тёмная тема, свой акцент (0 — как в теме), фон и размер текста. */
    val lightTheme: String = "paper",
    val darkTheme: String = "graphite",
    val accent: Int = 0,
    val backdrop: String = "PLAIN",
    val textScale: Float = 1f,
    /** Режим устройства (auto / phone / tablet) — здесь, чтобы смена сразу перестраивала экраны. */
    val deviceRole: String = "auto",
    /** Пользовательский системный промт наставника (пусто — стандартный шаблон). */
    val customSystemPrompt: String = "",
    /** Выбор голоса озвучки подсказок ("female", "male", "system"). */
    val ttsVoice: String = "female",
    /** Расположение панели вкладок на планшете ("BOTTOM" / "BOTTOM_CAPSULE" / "LEFT" / "RIGHT" / "BOTH"). */
    val tabletTabBar: String = TabBarPosition.BOTTOM.id,
    /** Расположение панели вкладок на телефоне ("BOTTOM" / "BOTTOM_CAPSULE" / "LEFT" / "RIGHT" / "BOTH"). */
    val phoneTabBar: String = TabBarPosition.BOTTOM.id,
    /** Вертикальная позиция боковой капсулы на телефоне (0.15..0.90). */
    val sideCapsuleBias: Float = 0.78f,
    /** Показывать текстовые подписи рядом со значками в боковой вылазке. */
    val sideCapsuleShowLabels: Boolean = true,
    /** Показывать названия вкладок в нижней панели (false — только значки, крупнее и ниже). */
    val bottomTabShowLabels: Boolean = true,
    /** Цвет сферы маскота-наставника. */
    val mascotColor: String = MascotColor.SUNSET.id,
    /** Стиль визуализации чтения и анализа страницы. */
    val mentorVisionStyle: String = MentorVisionStyle.AURORA_SCAN.id,
    /** Спрашивать разрешение перед тем, как наставник меняет лист или страницы. */
    val mentorRequirePermission: Boolean = true,
    /** Показывать живого наставника-компаньона прямо на листе тетради. */
    val showAmbientMentor: Boolean = true,
    /** Класс/уровень ученика: 0 не задан, 5..11 школа, 12 студент, 13 для себя. */
    val learnerGrade: Int = 0,
    /** Цель обучения: NONE / OGE / EGE / UNI. */
    val learnerGoal: LearnerGoal = LearnerGoal.NONE,
    /** Завершена ли стартовая настройка профиля ученика (для массовой редакции). */
    val profileDone: Boolean = false,
    /** Пользовательский адрес шлюза `:gateway` (перекрывает вшитый `BuildConfig.GATEWAY_URL`). */
    val customGatewayUrl: String = "",
    /** Настраиваемый порядок элементов верхней панели тетради (CSV из NotebookBarItem.id). */
    val notebookTopBarItems: String = "",
    /** Развёрнута ли полная строка кистей и инструментов под верхней панелью. */
    val toolBarExpanded: Boolean = true,
    /** Режим «без скриншота» в чате тетради (обычная текстовая переписка). */
    val notebookTextOnlyChat: Boolean = false,
    /** Свободная позиция кнопки наставника на листе тетради (нормированные 0..1). */
    val mentorDockX: Float = 0.94f,
    val mentorDockY: Float = 0.92f,
    /** Использовать пользовательский спрайт маскота с эмоциями вместо 3D-сферы. */
    val customMascotEnabled: Boolean = false,
    /** Стиль дизайна интерфейса: "standard" (Стандарт), "telegram" (Telegram) или "experimental" (Студия). */
    val siriusStyle: SiriusStyle = SiriusStyle(),
    val uiDesignStyle: String = "standard",
    /** Формат новых страниц/тетрадей по умолчанию: true — бесконечное полотно, false — лист A4. */
    val defaultInfiniteCanvas: Boolean = false,
)

/**
 * Настройки приложения. Ключ API лежит отдельно в EncryptedSharedPreferences,
 * всё остальное — в обычных SharedPreferences.
 */
class SettingsRepo(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val vault: KeyStoreVault by lazy { KeyStoreVault(context).also { migrateToVault(it) } }
    private val _aiReady = MutableStateFlow(false)
    /** Реактивный статус готовности ИИ (обновляется без синхронного IPC в Keystore на каждом кадре UI). */
    val aiReady: StateFlow<Boolean> = _aiReady.asStateFlow()

    /** Фоновый прогрев хранилища ключей на IO-потоке при старте приложения. */
    fun warmUpVault() {
        runCatching {
            val s = load()
            if (BuildConfig.MASS) {
                apiKey(s.provider)
                if (effectiveGatewayUrl(s).isNotBlank()) {
                    gatewayToken(effectiveGatewayUrl(s))
                }
            }
            refreshAiReady(s)
        }
    }

    private fun refreshAiReady(s: AppSettings = load()) {
        _aiReady.value = notReadyReason(s) == null
    }

    fun provider(): AiProvider = AiProvider.byName(prefs.getString(K_PROVIDER, null))

    fun modelFor(p: AiProvider): String =
        prefs.getString("${K_MODEL}_${p.name}", null)
            ?: (if (p == AiProvider.ANTHROPIC) prefs.getString(K_MODEL, null) else null)
            ?: ModelPresets.defaultMentor(p)

    fun cleanModelFor(p: AiProvider): String =
        prefs.getString("${K_CLEAN_MODEL}_${p.name}", null)
            ?: (if (p == AiProvider.ANTHROPIC) prefs.getString(K_CLEAN_MODEL, null) else null)
            ?: ModelPresets.defaultClean(p)

    fun load(): AppSettings = loadFor(provider())

    private fun loadFor(p: AiProvider) = AppSettings(
        provider = p,
        model = modelFor(p),
        cleanModel = cleanModelFor(p),
        openAiBaseUrl = prefs.getString(K_OPENAI_BASE, null) ?: OpenAiCompatPresets.OPENAI,
        anthropicCompatBaseUrl = prefs.getString(K_ANTHROPIC_COMPAT_BASE, null).orEmpty(),
        authMode = AuthMode.byName(prefs.getString(K_AUTH_MODE, null)),
        watchPauseSec = prefs.getInt(K_WATCH_PAUSE, 0).coerceAtLeast(0),
        noteFadeAlpha = prefs.getFloat(K_NOTE_FADE, 0.35f).coerceIn(0.15f, 0.8f),
        reminderHour = prefs.getInt(K_REMINDER, DEFAULT_REMINDER_HOUR).coerceIn(-1, 23),
        seeNotebook = prefs.getBoolean(K_NOTEBOOK, true),
        strictness = runCatching { Strictness.valueOf(prefs.getString(K_STRICTNESS, null)!!) }.getOrDefault(Strictness.HINTS),
        bubbleAlpha = prefs.getFloat(K_ALPHA, 0.7f).coerceIn(MIN_ALPHA, MAX_ALPHA),
        bubbleSizeDp = prefs.getInt(K_SIZE, 56).coerceIn(40, 72),
        bubbleSide = if (prefs.getString(K_SIDE, "RIGHT") == "LEFT") BubbleSide.LEFT else BubbleSide.RIGHT,
        bubbleYFraction = prefs.getFloat(K_Y, 0.35f).coerceIn(0f, 1f),
        sendTarget = prefs.getString(K_TARGET, TARGET_AUTO) ?: TARGET_AUTO,
        onboardingDone = prefs.getBoolean(K_ONBOARDING, false),
        projectionExplained = prefs.getBoolean(K_PROJ_EXPLAINED, false),
        activeConversationId = prefs.getLong(K_ACTIVE_CONV, 0L),
        themeMode = themeMode(),
        fastAnswers = prefs.getBoolean(K_FAST, true),
        lightTheme = prefs.getString(K_LIGHT, "paper").orEmpty(),
        darkTheme = prefs.getString(K_DARK, "graphite").orEmpty(),
        accent = prefs.getInt(K_ACCENT, 0),
        backdrop = prefs.getString(K_BACKDROP, "PLAIN").orEmpty(),
        textScale = prefs.getFloat(K_TEXT_SCALE, 1f),
        deviceRole = prefs.getString(K_ROLE, "auto").orEmpty(),
        customSystemPrompt = customSystemPrompt(),
        ttsVoice = ttsVoice(),
        tabletTabBar = tabletTabBar(),
        phoneTabBar = phoneTabBar(),
        sideCapsuleBias = sideCapsuleBias(),
        sideCapsuleShowLabels = sideCapsuleShowLabels(),
        bottomTabShowLabels = bottomTabShowLabels(),
        mascotColor = mascotColor(),
        mentorVisionStyle = mentorVisionStyle(),
        mentorRequirePermission = mentorRequirePermission(),
        showAmbientMentor = showAmbientMentor(),
        learnerGrade = learnerGrade(),
        learnerGoal = learnerGoal(),
        profileDone = profileDone(),
        customGatewayUrl = customGatewayUrl(),
        notebookTopBarItems = notebookTopBarItems(),
        toolBarExpanded = toolBarExpanded(),
        notebookTextOnlyChat = notebookTextOnlyChat(),
        mentorDockX = mentorDockX(),
        mentorDockY = mentorDockY(),
        customMascotEnabled = customMascotEnabled(),
        siriusStyle = if (BuildConfig.MASS) SiriusStyle() else SiriusStyle.decode(prefs.getString(K_SIRIUS_STYLE, null)),
        uiDesignStyle = uiDesignStyle(),
        defaultInfiniteCanvas = defaultInfiniteCanvas(),
    )

    /**
     * Один раз — на оформление как в приложении для родителя: светлая и тёмная темы по умолчанию, свой акцент
     * сброшен, ровный фон. Дальше выбор в «Оформлении» остаётся за студентом.
     */
    fun migrateToParentDesign() {
        if (prefs.getBoolean(K_DESIGN_PARENT, false)) return
        prefs.edit {
            putString(K_LIGHT, "paper"); putString(K_DARK, "graphite"); putInt(K_ACCENT, 0)
            putString(K_BACKDROP, "PLAIN"); putBoolean(K_DESIGN_PARENT, true)
        }
    }

    fun setLightTheme(id: String) = prefs.edit { putString(K_LIGHT, id) }
    fun setDarkTheme(id: String) = prefs.edit { putString(K_DARK, id) }
    fun setAccent(c: Int) = prefs.edit { putInt(K_ACCENT, c) }
    fun setBackdrop(name: String) = prefs.edit { putString(K_BACKDROP, name) }
    fun setTextScale(k: Float) = prefs.edit { putFloat(K_TEXT_SCALE, k.coerceIn(0.9f, 1.25f)) }
    fun setSiriusStyle(style: SiriusStyle) = prefs.edit {
        if (!BuildConfig.MASS) putString(K_SIRIUS_STYLE, style.encode())
    }
    fun uiDesignStyle(): String = prefs.getString(K_UI_DESIGN_STYLE, "standard") ?: "standard"
    fun setUiDesignStyle(id: String) = prefs.edit {
        putString(
            K_UI_DESIGN_STYLE,
            when (id) {
                "telegram", "compact" -> "telegram"
                "experimental" -> "experimental"
                else -> "standard"
            },
        )
    }
    fun defaultInfiniteCanvas(): Boolean = prefs.getBoolean(K_DEFAULT_INFINITE, false)
    fun setDefaultInfiniteCanvas(on: Boolean) = prefs.edit { putBoolean(K_DEFAULT_INFINITE, on) }

    /** Плашка инструментов в тетради: у какого края и на какой высоте. */
    fun railRight(): Boolean = prefs.getBoolean(K_RAIL_RIGHT, false)
    fun railY(): Float = prefs.getFloat(K_RAIL_Y, 0.15f)
    fun setRail(right: Boolean, y: Float) = prefs.edit { putBoolean(K_RAIL_RIGHT, right); putFloat(K_RAIL_Y, y.coerceIn(0f, 1f)) }
    fun toolBarTop(): Boolean = true
    fun setToolBarTop(top: Boolean) = prefs.edit { putBoolean(K_TOOLBAR_TOP, true) }
    fun toolBarExpanded(): Boolean = prefs.getBoolean(K_TOOLBAR_EXPANDED, true)
    fun setToolBarExpanded(expanded: Boolean) = prefs.edit { putBoolean(K_TOOLBAR_EXPANDED, expanded) }
    fun notebookTopBarItems(): String = prefs.getString(K_NOTEBOOK_TOP_BAR, "").orEmpty()
    fun setNotebookTopBarItems(encoded: String) = prefs.edit { putString(K_NOTEBOOK_TOP_BAR, encoded) }
    fun resetNotebookTopBarItems() = prefs.edit { remove(K_NOTEBOOK_TOP_BAR) }
    fun notebookTextOnlyChat(): Boolean = prefs.getBoolean(K_NOTEBOOK_TEXT_ONLY, false)
    fun setNotebookTextOnlyChat(on: Boolean) = prefs.edit { putBoolean(K_NOTEBOOK_TEXT_ONLY, on) }
    fun mentorDockScale(): Int = prefs.getInt("mentor_dock_scale", 100).coerceIn(100, 200)
    fun setMentorDockScale(percent: Int) = prefs.edit { putInt("mentor_dock_scale", percent.coerceIn(100, 200)) }

    fun mentorDockX(): Float = prefs.getFloat(K_MENTOR_DOCK_X, 0.94f).coerceIn(0f, 1f)
    fun mentorDockY(): Float = prefs.getFloat(K_MENTOR_DOCK_Y, 0.92f).coerceIn(0f, 1f)
    fun setMentorDockPosition(x: Float, y: Float) = prefs.edit {
        putFloat(K_MENTOR_DOCK_X, x.coerceIn(0f, 1f))
        putFloat(K_MENTOR_DOCK_Y, y.coerceIn(0f, 1f))
    }
    fun customMascotEnabled(): Boolean = prefs.getBoolean(K_CUSTOM_MASCOT_ENABLED, false)
    fun setCustomMascotEnabled(on: Boolean) = prefs.edit { putBoolean(K_CUSTOM_MASCOT_ENABLED, on) }

    /** Подсказки по жестам листа показаны (один раз). */
    fun editorTipsShown(): Boolean = prefs.getBoolean(K_TIPS, false)
    fun setEditorTipsShown() = prefs.edit { putBoolean(K_TIPS, true) }

    fun setFastAnswers(on: Boolean) = prefs.edit { putBoolean(K_FAST, on) }

    fun customSystemPrompt(): String = prefs.getString(K_SYSTEM_PROMPT, "").orEmpty()
    fun setCustomSystemPrompt(prompt: String) = prefs.edit {
        val clean = prompt.trim()
        if (clean.isEmpty()) remove(K_SYSTEM_PROMPT) else putString(K_SYSTEM_PROMPT, clean)
    }

    fun clearChatOnPromptChange(): Boolean = prefs.getBoolean(K_CLEAR_CHAT_ON_PROMPT, true)
    fun setClearChatOnPromptChange(on: Boolean) = prefs.edit { putBoolean(K_CLEAR_CHAT_ON_PROMPT, on) }

    fun ttsVoice(): String = prefs.getString(K_TTS_VOICE, "female") ?: "female"
    fun setTtsVoice(voice: String) = prefs.edit { putString(K_TTS_VOICE, voice) }

    fun tabletTabBar(): String {
        if (!prefs.getBoolean(K_TABLET_BOTTOM_MIGRATED, false)) {
            prefs.edit {
                putBoolean(K_TABLET_BOTTOM_MIGRATED, true)
                if (prefs.getString(K_TABLET_TAB_BAR, null) == TabBarPosition.LEFT.id) {
                    remove(K_TABLET_TAB_BAR)
                }
            }
        }
        return TabBarPosition.forTablet(prefs.getString(K_TABLET_TAB_BAR, TabBarPosition.BOTTOM.id)).id
    }
    fun setTabletTabBar(pos: TabBarPosition) = prefs.edit {
        putBoolean(K_TABLET_BOTTOM_MIGRATED, true)
        putString(K_TABLET_TAB_BAR, TabBarPosition.forTablet(pos.id).id)
    }

    fun phoneTabBar(): String = TabBarPosition.forPhone(prefs.getString(K_PHONE_TAB_BAR, TabBarPosition.BOTTOM.id)).id
    fun setPhoneTabBar(pos: TabBarPosition) = prefs.edit { putString(K_PHONE_TAB_BAR, TabBarPosition.forPhone(pos.id).id) }

    fun sideCapsuleBias(): Float = prefs.getFloat(K_SIDE_CAPSULE_BIAS, 0.78f).coerceIn(0.15f, 0.90f)
    fun setSideCapsuleBias(bias: Float) = prefs.edit { putFloat(K_SIDE_CAPSULE_BIAS, bias.coerceIn(0.15f, 0.90f)) }

    fun sideCapsuleShowLabels(): Boolean = prefs.getBoolean(K_SIDE_CAPSULE_LABELS, true)
    fun setSideCapsuleShowLabels(show: Boolean) = prefs.edit { putBoolean(K_SIDE_CAPSULE_LABELS, show) }

    fun bottomTabShowLabels(): Boolean = prefs.getBoolean(K_BOTTOM_TAB_LABELS, true)
    fun setBottomTabShowLabels(show: Boolean) = prefs.edit { putBoolean(K_BOTTOM_TAB_LABELS, show) }

    fun mascotColor(): String = MascotColor.fromId(prefs.getString(K_MASCOT_COLOR, MascotColor.SUNSET.id)).id
    fun setMascotColor(color: MascotColor) = prefs.edit { putString(K_MASCOT_COLOR, color.id) }

    fun mentorVisionStyle(): String = MentorVisionStyle.fromId(prefs.getString(K_VISION_STYLE, MentorVisionStyle.AURORA_SCAN.id)).id
    fun setMentorVisionStyle(style: MentorVisionStyle) = prefs.edit { putString(K_VISION_STYLE, style.id) }

    fun mentorRequirePermission(): Boolean = prefs.getBoolean(K_MENTOR_PERMISSION, true)
    fun setMentorRequirePermission(on: Boolean) = prefs.edit { putBoolean(K_MENTOR_PERMISSION, on) }

    fun showAmbientMentor(): Boolean = prefs.getBoolean(K_AMBIENT_MENTOR, true)
    fun setShowAmbientMentor(on: Boolean) = prefs.edit { putBoolean(K_AMBIENT_MENTOR, on) }

    fun learnerName(): String = prefs.getString("learner_name", "").orEmpty()
    fun setLearnerName(name: String) = prefs.edit { putString("learner_name", name.trim().take(32)) }

    fun learnerGrade(): Int = prefs.getInt(K_LEARNER_GRADE, 0)
    fun setLearnerGrade(grade: Int) = prefs.edit { putInt(K_LEARNER_GRADE, grade.coerceIn(0, 13)) }

    fun learnerGoal(): LearnerGoal = LearnerGoal.byId(prefs.getString(K_LEARNER_GOAL, null))
    fun setLearnerGoal(goal: LearnerGoal) = prefs.edit { putString(K_LEARNER_GOAL, goal.id) }

    fun profileDone(): Boolean = prefs.getBoolean(K_PROFILE_DONE, false)
    fun setProfileDone(done: Boolean) = prefs.edit { putBoolean(K_PROFILE_DONE, done) }

    /** Поток настроек: выдаёт текущее значение и каждое изменение. */
    fun flow(): Flow<AppSettings> = callbackFlow {
        trySend(load())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(load()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate()

    fun setProvider(p: AiProvider) {
        prefs.edit { putString(K_PROVIDER, p.name) }
        refreshAiReady()
    }
    fun setModel(id: String, p: AiProvider = provider()) = prefs.edit { putString("${K_MODEL}_${p.name}", id.trim()) }
    fun setCleanModel(id: String, p: AiProvider = provider()) = prefs.edit { putString("${K_CLEAN_MODEL}_${p.name}", id.trim()) }
    fun setOpenAiBaseUrl(url: String) {
        prefs.edit { putString(K_OPENAI_BASE, url.trim()) }
        refreshAiReady()
    }
    fun setAnthropicCompatBaseUrl(url: String) {
        prefs.edit { putString(K_ANTHROPIC_COMPAT_BASE, url.trim()) }
        refreshAiReady()
    }
    fun setAuthMode(m: AuthMode) = prefs.edit { putString(K_AUTH_MODE, m.name) }
    fun setWatchPauseSec(sec: Int) = prefs.edit { putInt(K_WATCH_PAUSE, sec.coerceAtLeast(0)) }
    fun setNoteFadeAlpha(a: Float) = prefs.edit { putFloat(K_NOTE_FADE, a.coerceIn(0.15f, 0.8f)) }
    fun setReminderHour(h: Int) = prefs.edit { putInt(K_REMINDER, h.coerceIn(-1, 23)) }
    fun setSeeNotebook(on: Boolean) = prefs.edit { putBoolean(K_NOTEBOOK, on) }

    /** Память о типичных ошибках студента (JSON, см. MistakeMemory). */
    fun mistakesJson(): String? = prefs.getString(K_MISTAKES, null)
    fun setMistakesJson(json: String) = prefs.edit { putString(K_MISTAKES, json) }

    /** Озвучивать подсказки вслух. */
    fun speakHints(): Boolean = prefs.getBoolean(K_SPEAK, false)
    fun setSpeakHints(on: Boolean) = prefs.edit { putBoolean(K_SPEAK, on) }

    /** Приложение для записей, выбранное студентом (пакет), или пусто — определять самим. */
    fun notesApp(): String = prefs.getString(K_NOTES_APP, "").orEmpty()
    fun setNotesApp(pkg: String) = prefs.edit { putString(K_NOTES_APP, pkg) }

    // Тетради: последний цвет ручки, письмо пальцем, автопроверка.
    fun penColor(): Int = prefs.getInt(K_PEN_COLOR, 0xFF1F4FD1.toInt())
    fun setPenColor(c: Int) = prefs.edit { putInt(K_PEN_COLOR, c) }
    fun fingerDraws(): Boolean = prefs.getBoolean(K_FINGER, BuildConfig.MASS)
    fun setFingerDraws(on: Boolean) = prefs.edit { putBoolean(K_FINGER, on) }
    /** Тема: SYSTEM / LIGHT / DARK. */
    fun themeMode(): String = prefs.getString(K_THEME, if (BuildConfig.MASS) "SYSTEM" else "LIGHT").orEmpty()
    fun setThemeMode(v: String) = prefs.edit { putString(K_THEME, v) }

    /** Журнал расходов по дням (JSON) и дневной лимит в долларах (0 — без лимита). */
    fun usageJson(): String? = prefs.getString(K_USAGE, null)
    fun setUsageJson(json: String) = prefs.edit { putString(K_USAGE, json) }
    fun dailyLimitUsd(): Float = prefs.getFloat(K_LIMIT, 0f)
    fun setDailyLimitUsd(v: Float) = prefs.edit { putFloat(K_LIMIT, v.coerceAtLeast(0f)) }

    /** Экзамены (JSON списка [app.nastavnik.study.Exam]). */
    fun examsJson(): String? = prefs.getString(K_EXAMS, null)
    fun setExamsJson(json: String) = prefs.edit { putString(K_EXAMS, json) }

    fun notebookAutoCheck(): Boolean = prefs.getBoolean(K_NB_AUTO, false)
    fun setNotebookAutoCheck(on: Boolean) = prefs.edit { putBoolean(K_NB_AUTO, on) }

    /** Подтягивать ли в системный промт релевантные выжимки из прошлых конспектов того же предмета (RAG). */
    fun subjectMemory(): Boolean = prefs.getBoolean(K_SUBJECT_MEMORY, true)
    fun setSubjectMemory(on: Boolean) = prefs.edit { putBoolean(K_SUBJECT_MEMORY, on) }

    /** Подставить настройки, вставленные из прокси (Claudex и т.п.). */
    fun apply(c: ProxyConfig) {
        setProvider(c.provider)
        c.baseUrl?.let {
            when (c.provider) {
                AiProvider.OPENAI_COMPAT -> setOpenAiBaseUrl(it)
                AiProvider.ANTHROPIC_COMPAT -> setAnthropicCompatBaseUrl(it)
                else -> Unit
            }
            if (it.startsWith("http://", ignoreCase = true)) {
                setAllowInsecureLocalProxy(true)
            }
        }
        c.authMode?.let(::setAuthMode)
        c.apiKey?.let { setApiKey(it, c.provider) }
        c.model?.let {
            setModel(it, c.provider)
            setCleanModel(it, c.provider)
        }
    }

    fun customGatewayUrl(): String = prefs.getString(K_CUSTOM_GATEWAY_URL, "").orEmpty().trim()
    fun setCustomGatewayUrl(url: String) {
        prefs.edit { putString(K_CUSTOM_GATEWAY_URL, url.trim()) }
        refreshAiReady()
    }
    fun effectiveGatewayUrl(s: AppSettings = load()): String =
        s.customGatewayUrl.trim().ifBlank { BuildConfig.GATEWAY_URL.trim() }

    /** Настроил ли пользователь собственного провайдера ИИ (свой ключ или прокси). */
    fun hasOwnAiConfigured(s: AppSettings = load()): Boolean = when (s.provider) {
        AiProvider.ANTHROPIC, AiProvider.GEMINI, AiProvider.GIGACHAT -> hasApiKey(s.provider)
        AiProvider.OPENAI_COMPAT -> hasApiKey(s.provider) ||
            (s.openAiBaseUrl.isNotBlank() && !OpenAiClient.requiresApiKey(s.openAiBaseUrl))
        AiProvider.ANTHROPIC_COMPAT -> s.anthropicCompatBaseUrl.isNotBlank()
    }

    /**
     * Готов ли выбранный провайдер к работе. null — готов, иначе текст, что сделать.
     * В массовой редакции с заданным GATEWAY_URL шлюз используется автоматически, если свой ключ не задан.
     */
    fun notReadyReason(s: AppSettings = load()): String? {
        if (CloudAccess.isGatewayActive(effectiveGatewayUrl(s), BuildConfig.MASS, hasOwnAiConfigured(s))) {
            return null
        }
        return when (s.provider) {
            AiProvider.ANTHROPIC, AiProvider.GEMINI, AiProvider.GIGACHAT ->
                if (hasApiKey(s.provider)) null else "Не задан API-ключ (${s.provider.shortTitle})"
            AiProvider.OPENAI_COMPAT -> when {
                s.openAiBaseUrl.isBlank() -> "Не задан адрес OpenAI-совместимого сервиса"
                !hasApiKey(s.provider) && OpenAiClient.requiresApiKey(s.openAiBaseUrl) ->
                    "Не задан API-ключ (${s.provider.shortTitle})"
                else -> null
            }
            AiProvider.ANTHROPIC_COMPAT ->
                if (s.anthropicCompatBaseUrl.isBlank()) "Не задан адрес Claude-совместимого прокси" else null
        }
    }
    fun setStrictness(s: Strictness) = prefs.edit { putString(K_STRICTNESS, s.name) }
    fun setBubbleAlpha(a: Float) = prefs.edit { putFloat(K_ALPHA, a.coerceIn(MIN_ALPHA, MAX_ALPHA)) }
    fun setBubbleSize(dp: Int) = prefs.edit { putInt(K_SIZE, dp.coerceIn(40, 72)) }
    fun setBubbleSide(side: BubbleSide) = prefs.edit { putString(K_SIDE, side.name) }
    fun setBubblePosition(side: BubbleSide, yFraction: Float) = prefs.edit {
        putString(K_SIDE, side.name)
        putFloat(K_Y, yFraction.coerceIn(0f, 1f))
    }
    fun setSendTarget(v: String) = prefs.edit { putString(K_TARGET, v) }
    fun setOnboardingDone(v: Boolean) = prefs.edit { putBoolean(K_ONBOARDING, v) }
    fun setProjectionExplained(v: Boolean) = prefs.edit { putBoolean(K_PROJ_EXPLAINED, v) }
    fun setActiveConversation(id: Long) = prefs.edit { putLong(K_ACTIVE_CONV, id) }

    fun allowInsecureLocalProxy(): Boolean = prefs.getBoolean(K_ALLOW_INSECURE_LOCAL, false)
    fun setAllowInsecureLocalProxy(on: Boolean) = prefs.edit { putBoolean(K_ALLOW_INSECURE_LOCAL, on) }

    /** Только для отладочной сборки: адрес мок-сервера вместо api.anthropic.com (используют тесты). */
    fun debugBaseUrl(): String? = prefs.getString(K_DEBUG_BASE_URL, null)?.takeIf { it.isNotBlank() }
    fun setDebugBaseUrl(url: String?) = prefs.edit { putString(K_DEBUG_BASE_URL, url) }

    fun telegramBotToken(): String = vault.getString(K_TG_BOT_TOKEN).orEmpty()
    fun telegramChatId(): String = vault.getString(K_TG_CHAT_ID).orEmpty()
    fun setTelegramTelemetry(token: String, chatId: String) {
        vault.putString(K_TG_BOT_TOKEN, token.trim().ifEmpty { null })
        vault.putString(K_TG_CHAT_ID, chatId.trim().ifEmpty { null })
        prefs.edit {
            remove(K_TG_BOT_TOKEN)
            remove(K_TG_CHAT_ID)
        }
    }

    // --- API-ключ ---

    /** false, если зашифрованное хранилище не открылось (тогда ключ живёт только до перезапуска). */
    val secureStorageOk: Boolean
        get() = vault.secureStorageOk && vault.isAvailable()

    /** Ключи в памяти (кэш в mass для избежания IPC на каждом кадре, плюс fallback). */
    private val memoryKeys = java.util.concurrent.ConcurrentHashMap<AiProvider, String>()
    private val cachedGatewayTokens = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile private var memorySyncPassword: String? = null
    @Volatile private var memorySyncPassphrase: String? = null

    fun fishKey(): String = vault.getString("fish_api_key").orEmpty()
    fun setFishKey(key: String) = vault.putString("fish_api_key", key.trim().ifEmpty { null })

    private fun keyName(p: AiProvider) = "${K_API_KEY}_${p.name}"

    private fun gatewayTokenKey(gatewayUrl: String): String {
        val host = runCatching { URI(gatewayUrl.trim()).host?.lowercase() }.getOrNull()
            ?.replace(Regex("[^a-z0-9._-]"), "_")
            ?.takeIf { it.isNotBlank() }
        return if (host != null) "${K_GATEWAY_TOKEN}_$host" else K_GATEWAY_TOKEN
    }

    /** Ключ провайдера [p] (по умолчанию — выбранного сейчас). */
    fun apiKey(p: AiProvider = provider()): String {
        if (BuildConfig.MASS) {
            memoryKeys[p]?.let { return it }
        }
        val stored = vault.getString(keyName(p))
            // Ключ Anthropic из первой версии хранился без суффикса.
            ?: (if (p == AiProvider.ANTHROPIC) vault.getString(K_API_KEY) else null)
            ?: memoryKeys[p]
        val clean = stored.orEmpty().trim()
        if (BuildConfig.MASS) {
            memoryKeys[p] = clean
        }
        return clean
    }

    fun setApiKey(key: String, p: AiProvider = provider()) {
        val clean = key.trim()
        if (clean.isEmpty()) {
            vault.remove(keyName(p))
            if (p == AiProvider.ANTHROPIC) vault.remove(K_API_KEY)
        } else {
            vault.putString(keyName(p), clean)
        }
        memoryKeys[p] = clean
        // Дёргаем обычные настройки, чтобы подписчики flow() узнали об изменении.
        prefs.edit { putLong(K_KEY_STAMP, System.currentTimeMillis()) }
        refreshAiReady()
    }

    fun hasApiKey(p: AiProvider = provider()): Boolean = apiKey(p).isNotEmpty()

    @Volatile private var memoryGatewayToken: String? = null
    fun gatewayToken(gatewayUrl: String = effectiveGatewayUrl()): String {
        if (BuildConfig.MASS && gatewayUrl.isNotBlank()) {
            val hostKey = gatewayTokenKey(gatewayUrl)
            cachedGatewayTokens[hostKey]?.let { return it }
            val stored = vault.getString(hostKey)
                ?: (if (hostKey != K_GATEWAY_TOKEN) vault.getString(K_GATEWAY_TOKEN) else null)
            val clean = stored.orEmpty().trim()
            cachedGatewayTokens[hostKey] = clean
            return clean
        }
        return (vault.getString(K_GATEWAY_TOKEN) ?: memoryGatewayToken).orEmpty().trim()
    }

    fun setGatewayToken(token: String, gatewayUrl: String = effectiveGatewayUrl()) {
        val clean = token.trim()
        if (BuildConfig.MASS && gatewayUrl.isNotBlank()) {
            val hostKey = gatewayTokenKey(gatewayUrl)
            if (clean.isEmpty()) {
                vault.remove(hostKey)
                vault.remove(K_GATEWAY_TOKEN)
            } else {
                vault.putString(hostKey, clean)
            }
            cachedGatewayTokens[hostKey] = clean
            return
        }
        if (clean.isEmpty()) vault.remove(K_GATEWAY_TOKEN) else vault.putString(K_GATEWAY_TOKEN, clean)
        memoryGatewayToken = clean
    }

    // ---------- расписание ----------
    /** Группа в расписании Сириуса (пусто — не выбрана). */
    fun scheduleGroup(): String = prefs.getString(K_GROUP, "").orEmpty()
    fun setScheduleGroup(g: String) = prefs.edit { putString(K_GROUP, g.trim()); putLong(K_STUDY_STAMP, System.currentTimeMillis()) }
    /** Преподаватель иностранного языка: показывать пары только с ним. */
    fun languageTeacher(): String = prefs.getString(K_LANG_TEACHER, "").orEmpty()
    fun setLanguageTeacher(t: String) = prefs.edit { putString(K_LANG_TEACHER, t.trim()); putLong(K_STUDY_STAMP, System.currentTimeMillis()) }
    /** За сколько минут до пары напомнить (0 — не напоминать). */
    fun lessonAlertMin(): Int = prefs.getInt(K_LESSON_ALERT, 10)
    fun setLessonAlertMin(m: Int) = prefs.edit { putInt(K_LESSON_ALERT, m.coerceIn(0, 60)) }
    /** Живое уведомление: вид (minimal, timeline, card, moments, companion) и обновление (boundary, interval, service). */
    /** Раскладка главного экрана (конструктор), своя для телефона и планшета. */
    fun homeLayout(tablet: Boolean): String = prefs.getString(if (tablet) "home_tablet" else "home_phone", "").orEmpty()
    fun setHomeLayout(tablet: Boolean, v: String) = prefs.edit { putString(if (tablet) "home_tablet" else "home_phone", v) }
    fun liveMode(): String = prefs.getString("live_mode", "interval").orEmpty()
    fun setLiveMode(v: String) = prefs.edit { putString("live_mode", v) }
    /** «Тихо на парах» — на этом устройстве (не синхронизируется: на планшете может быть не нужно). */
    /** Фото преподавателей в расписании — по умолчанию выключено (без пустых кружков). */
    fun teacherPhotos(): Boolean = prefs.getBoolean(K_TEACHER_PHOTOS, false)
    fun setTeacherPhotos(on: Boolean) = prefs.edit { putBoolean(K_TEACHER_PHOTOS, on) }

    fun quietLessons(): Boolean = prefs.getBoolean(K_QUIET, false)
    fun setQuietLessons(on: Boolean) = prefs.edit { putBoolean(K_QUIET, on) }
    fun quietRuleId(): String = prefs.getString(K_QUIET_RULE, "").orEmpty()
    fun setQuietRuleId(id: String) = prefs.edit { putString(K_QUIET_RULE, id) }
    /** «Я не на паре»: до какого момента (мс) тишина поставлена на паузу. */
    fun quietSkipUntilMs(): Long = prefs.getLong(K_QUIET_SKIP_UNTIL, 0L)
    fun setQuietSkipUntilMs(untilMs: Long) = prefs.edit { putLong(K_QUIET_SKIP_UNTIL, untilMs) }
    /** «Вообще сегодня нету»: ISO-дата дня, на который полностью отключены тишина и живое уведомление. */
    fun quietSkipTodayDate(): String = prefs.getString(K_QUIET_SKIP_TODAY, "").orEmpty()
    fun setQuietSkipTodayDate(dateIso: String) = prefs.edit { putString(K_QUIET_SKIP_TODAY, dateIso) }
    fun clearQuietSkip() = prefs.edit { remove(K_QUIET_SKIP_UNTIL); remove(K_QUIET_SKIP_TODAY) }
    fun isQuietSkippedAllToday(todayIso: String = java.time.LocalDate.now().toString()): Boolean =
        quietSkipTodayDate() == todayIso
    fun isQuietSkippedAt(
        nowMs: Long = System.currentTimeMillis(),
        todayIso: String = java.time.LocalDate.now().toString(),
    ): Boolean = isQuietSkippedAllToday(todayIso) || nowMs < quietSkipUntilMs()

    // ---------- успеваемость (ЛКС) ----------
    fun gradesUrl(): String = prefs.getString(K_GRADES_URL, "").orEmpty()
    fun gradesLogin(): String = prefs.getString(K_GRADES_LOGIN, "").orEmpty()
    /** Пароль ЛКС и выданный сайтом токен — только в аппаратном хранилище KeyStore. */
    fun gradesPassword(): String = vault.getString(K_GRADES_PASSWORD).orEmpty()
    fun gradesToken(): String = vault.getString(K_GRADES_TOKEN).orEmpty()
    fun setGrades(url: String, login: String, password: String, token: String) {
        prefs.edit { putString(K_GRADES_URL, url.trim()); putString(K_GRADES_LOGIN, login.trim()) }
        vault.putString(K_GRADES_PASSWORD, password)
        vault.putString(K_GRADES_TOKEN, token)
    }
    fun setGradesToken(token: String) { vault.putString(K_GRADES_TOKEN, token) }
    fun clearGrades() {
        prefs.edit { remove(K_GRADES_URL); remove(K_GRADES_LOGIN) }
        vault.remove(K_GRADES_PASSWORD)
        vault.remove(K_GRADES_TOKEN)
    }
    val gradesConfigured: Boolean get() = gradesUrl().isNotEmpty() && gradesToken().isNotEmpty()

    /** ЛКС Сириуса: вход на сайт во встроенном окне (он пускает только с российских адресов — то есть с телефона). */
    fun lksLogin(): String = prefs.getString(K_LKS_LOGIN, "").orEmpty()
    fun lksPassword(): String = ""
    /** Адрес страницы успеваемости, которую человек показал один раз. */
    fun lksPage(): String = prefs.getString(K_LKS_PAGE, "").orEmpty()
    fun setLks(login: String, password: String) {
        prefs.edit { putString(K_LKS_LOGIN, login.trim()) }
    }
    fun setLksPage(url: String) = prefs.edit { putString(K_LKS_PAGE, url) }
    /** Куки сессии ЛКС (зашифрованно в KeyStore) — чтобы не входить при каждом открытии. */
    fun lksCookies(): String = vault.getString(K_LKS_COOKIES).orEmpty()
    fun setLksCookies(v: String) { vault.putString(K_LKS_COOKIES, v) }
    fun clearLks() {
        prefs.edit { remove(K_LKS_LOGIN); remove(K_LKS_PAGE) }
        vault.remove(K_LKS_PASSWORD)
        vault.remove(K_LKS_COOKIES)
    }
    /** ЛКС подключён, если есть сессия (вход делает человек в окне сайта — там капча). */
    val lksConfigured: Boolean get() = lksCookies().isNotEmpty()
    /** Пароль ЛКС больше не храним: стереть, если остался от старой версии. */
    fun forgetLksPassword() { vault.remove(K_LKS_PASSWORD) }


    // ---------- устройство ----------
    /** "auto", "phone" или "tablet": как вести себя — с тетрадями для стилуса или без. */
    fun deviceRole(): String = prefs.getString(K_ROLE, "auto").orEmpty()
    fun setDeviceRole(r: String) = prefs.edit { putString(K_ROLE, r) }
    /** Постоянный идентификатор этого устройства для синхронизации. */
    fun deviceId(): String = prefs.getString(K_DEVICE_ID, null) ?: newUid().take(12).also { id -> prefs.edit { putString(K_DEVICE_ID, id) } }

    // ---------- синхронизация ----------
    fun syncUrl(): String = prefs.getString(K_SYNC_URL, "").orEmpty()
    fun syncLogin(): String = prefs.getString(K_SYNC_LOGIN, "").orEmpty()
    /** Пароль облака — только в KeyStore, как и ключ API. */
    fun syncPassword(): String = (vault.getString(K_SYNC_PASSWORD) ?: memorySyncPassword).orEmpty()
    fun setSync(url: String, login: String, password: String) {
        prefs.edit { putString(K_SYNC_URL, url.trim()); putString(K_SYNC_LOGIN, login.trim()) }
        vault.putString(K_SYNC_PASSWORD, password)
        memorySyncPassword = password
    }
    fun clearSync() {
        prefs.edit { remove(K_SYNC_URL); remove(K_SYNC_LOGIN); remove(K_SYNC_STATUS) }
        vault.remove(K_SYNC_PASSWORD)
        vault.remove(K_SYNC_PASSPHRASE)
        memorySyncPassword = null
        memorySyncPassphrase = null
    }

    /** Сквозное шифрование (E2E) облака: секретная фраза для SyncCrypto. */
    fun syncPassphrase(): String = (vault.getString(K_SYNC_PASSPHRASE) ?: memorySyncPassphrase).orEmpty()
    fun setSyncPassphrase(phrase: String) {
        val clean = phrase.trim()
        vault.putString(K_SYNC_PASSPHRASE, clean)
        memorySyncPassphrase = clean
    }

    val syncConfigured: Boolean get() = syncUrl().isNotEmpty() && syncLogin().isNotEmpty() && syncPassword().isNotEmpty()
    /** Последний итог синхронизации для показа: «время|ok|текст». */
    fun syncStatus(): String = prefs.getString(K_SYNC_STATUS, "").orEmpty()
    fun setSyncStatus(v: String) = prefs.edit { putString(K_SYNC_STATUS, v) }
    /** Когда менялись учебные настройки (группа, экзамены) — чтобы синхронизация видела правку. */
    fun studyStamp(): Long = prefs.getLong(K_STUDY_STAMP, 0L)
    fun touchStudy() = prefs.edit { putLong(K_STUDY_STAMP, System.currentTimeMillis()) }

    private fun migrateToVault(vault: KeyStoreVault) {
        val legacyFile = context.filesDir.parentFile?.let { File(it, "shared_prefs/$SECURE_PREFS.xml") }
        if (legacyFile != null && legacyFile.exists()) {
            runCatching {
                val legacy = openLegacySecure()
                if (legacy != null) {
                    val all = legacy.all
                    if (all.isNotEmpty()) {
                        val editor = legacy.edit()
                        for ((k, v) in all) {
                            if (v is String && !vault.contains(k)) {
                                vault.putString(k, v)
                            }
                            editor.remove(k)
                        }
                        editor.apply()
                    }
                    legacyFile.delete()
                }
            }
        }
        val secretKeys = listOf(
            K_GRADES_PASSWORD, K_GRADES_TOKEN, K_LKS_PASSWORD,
            K_LKS_COOKIES, K_SYNC_PASSWORD, K_SYNC_PASSPHRASE, K_API_KEY,
            K_TG_BOT_TOKEN, K_TG_CHAT_ID,
        )
        for (k in secretKeys) {
            val plain = prefs.getString(k, null)
            if (plain != null) {
                if (!vault.contains(k)) vault.putString(k, plain)
                prefs.edit { remove(k) }
            }
        }
        if (vault.contains(K_LKS_PASSWORD)) {
            vault.remove(K_LKS_PASSWORD)
        }
    }

    private fun openLegacySecure(): SharedPreferences? {
        fun create(): SharedPreferences {
            val master = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            return EncryptedSharedPreferences.create(
                context,
                SECURE_PREFS,
                master,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
        return try {
            create()
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val TARGET_AUTO = "auto"
        const val TARGET_CHOOSER = "chooser"
        const val MIN_ALPHA = 0.3f

        /** Не выше 0.8: иначе Android 12+ блокирует касания, проходящие сквозь окно кнопки. */
        const val MAX_ALPHA = 0.8f

        private const val PREFS = "settings"
        private const val SECURE_PREFS = "secure_settings"
        private const val K_EXAMS = "exams"
        private const val K_GROUP = "schedule_group"
        private const val K_GRADES_URL = "grades_url"
        private const val K_LKS_LOGIN = "lks_login"
        private const val K_LKS_PASSWORD = "lks_password"
        private const val K_LKS_PAGE = "lks_page"
        private const val K_LKS_COOKIES = "lks_cookies"
        private const val K_GRADES_LOGIN = "grades_login"
        private const val K_GRADES_PASSWORD = "grades_password"
        private const val K_GRADES_TOKEN = "grades_token"
        private const val K_LANG_TEACHER = "language_teacher"
        private const val K_LESSON_ALERT = "lesson_alert_min"
        private const val K_QUIET = "quiet_lessons"
        private const val K_TEACHER_PHOTOS = "teacher_photos"
        private const val K_QUIET_RULE = "quiet_rule_id"
        private const val K_QUIET_SKIP_UNTIL = "quiet_skip_until_ms"
        private const val K_QUIET_SKIP_TODAY = "quiet_skip_today_date"
        private const val K_ROLE = "device_role"
        private const val K_DEVICE_ID = "device_id"
        private const val K_SYNC_URL = "sync_url"
        private const val K_SYNC_LOGIN = "sync_login"
        private const val K_SYNC_PASSWORD = "sync_password"
        private const val K_SYNC_PASSPHRASE = "sync_passphrase"
        private const val K_SYNC_STATUS = "sync_status"
        private const val K_STUDY_STAMP = "study_stamp"
        private const val K_USAGE = "usage_log"
        private const val K_THEME = "theme_mode"
        private const val K_FAST = "fast_answers"
        private const val K_TIPS = "editor_tips_shown"
        private const val K_RAIL_RIGHT = "rail_right"
        private const val K_RAIL_Y = "rail_y"
        private const val K_TOOLBAR_TOP = "toolbar_top"
        private const val K_LIGHT = "theme_light"
        private const val K_DARK = "theme_dark"
        private const val K_ACCENT = "theme_accent"
        private const val K_BACKDROP = "theme_backdrop"
        private const val K_DESIGN_PARENT = "design_parent_v1"
        private const val K_TEXT_SCALE = "text_scale"
        private const val K_LIMIT = "daily_limit_usd"
        private const val K_PROVIDER = "provider"
        private const val K_OPENAI_BASE = "openai_base_url"
        private const val K_ANTHROPIC_COMPAT_BASE = "anthropic_compat_base_url"
        private const val K_AUTH_MODE = "anthropic_compat_auth"
        private const val K_WATCH_PAUSE = "watch_pause_sec"
        private const val K_NOTE_FADE = "note_fade_alpha"
        private const val K_REMINDER = "reminder_hour"
        private const val K_NOTEBOOK = "see_notebook"
        private const val K_PEN_COLOR = "pen_color"
        private const val K_NOTES_APP = "notes_app"
        private const val K_MISTAKES = "mistakes"
        private const val K_SPEAK = "speak_hints"
        private const val K_FINGER = "finger_draws"
        private const val K_NB_AUTO = "notebook_auto_check"
        const val DEFAULT_REMINDER_HOUR = 18
        private const val K_MODEL = "model"
        private const val K_CLEAN_MODEL = "clean_model"
        private const val K_STRICTNESS = "strictness"
        private const val K_ALPHA = "bubble_alpha"
        private const val K_SIZE = "bubble_size"
        private const val K_SIDE = "bubble_side"
        private const val K_Y = "bubble_y"
        private const val K_TARGET = "send_target"
        private const val K_ONBOARDING = "onboarding_done"
        private const val K_PROJ_EXPLAINED = "projection_explained"
        private const val K_ACTIVE_CONV = "active_conversation"
        private const val K_API_KEY = "api_key"
        private const val K_KEY_STAMP = "api_key_stamp"
        private const val K_DEBUG_BASE_URL = "debug_base_url"
        private const val K_ALLOW_INSECURE_LOCAL = "allow_insecure_local"
        private const val K_TG_BOT_TOKEN = "tg_bot_token"
        private const val K_TG_CHAT_ID = "tg_chat_id"
        private const val K_SYSTEM_PROMPT = "custom_system_prompt"
        private const val K_CLEAR_CHAT_ON_PROMPT = "clear_chat_on_prompt_change"
        private const val K_TTS_VOICE = "tts_voice"
        private const val K_TABLET_TAB_BAR = "tablet_tab_bar"
        private const val K_TABLET_BOTTOM_MIGRATED = "tablet_tab_bottom_v1"
        private const val K_PHONE_TAB_BAR = "phone_tab_bar"
        private const val K_SIDE_CAPSULE_BIAS = "side_capsule_bias"
        private const val K_SIDE_CAPSULE_LABELS = "side_capsule_show_labels"
        private const val K_BOTTOM_TAB_LABELS = "bottom_tab_show_labels"
        private const val K_MASCOT_COLOR = "mascot_color"
        private const val K_VISION_STYLE = "mentor_vision_style"
        private const val K_MENTOR_PERMISSION = "mentor_require_permission"
        private const val K_AMBIENT_MENTOR = "show_ambient_mentor"
        private const val K_LEARNER_GRADE = "learner_grade"
        private const val K_LEARNER_GOAL = "learner_goal"
        private const val K_PROFILE_DONE = "profile_done"
        private const val K_GATEWAY_TOKEN = "gateway_device_token"
        private const val K_CUSTOM_GATEWAY_URL = "custom_gateway_url"
        private const val K_NOTEBOOK_TOP_BAR = "notebook_top_bar_items"
        private const val K_TOOLBAR_EXPANDED = "toolbar_expanded"
        private const val K_NOTEBOOK_TEXT_ONLY = "notebook_text_only_chat"
        private const val K_MENTOR_DOCK_X = "mentor_dock_x"
        private const val K_MENTOR_DOCK_Y = "mentor_dock_y"
        private const val K_CUSTOM_MASCOT_ENABLED = "custom_mascot_enabled"
        private const val K_SIRIUS_STYLE = "sirius_ios_style"
        private const val K_UI_DESIGN_STYLE = "ui_design_style"
        private const val K_DEFAULT_INFINITE = "default_infinite_canvas"
        private const val K_SUBJECT_MEMORY = "notebook_subject_memory"
    }
}
