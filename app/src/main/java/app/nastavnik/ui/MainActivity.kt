package app.nastavnik.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import app.nastavnik.BuildConfig
import app.nastavnik.R
import app.nastavnik.data.AppSettings
import app.nastavnik.data.TelegramMetrics
import app.nastavnik.ink.InkPage
import app.nastavnik.ink.Paper
import app.nastavnik.ink.Stroke
import app.nastavnik.ink.TextBox
import app.nastavnik.ink.Tool
import app.nastavnik.program.SchoolSubject
import app.nastavnik.theme.MascotColor
import app.nastavnik.theme.MentorVisionStyle
import app.nastavnik.theme.TabBarPosition
import app.nastavnik.ui.learn.GuidedCoachScreen
import app.nastavnik.ui.learn.KnowledgeMapScreen
import app.nastavnik.ui.learn.MassSettingsScreen
import app.nastavnik.ui.learn.MathLabScreen
import app.nastavnik.ui.learn.PracticeMode
import app.nastavnik.ui.learn.PracticeScreen
import app.nastavnik.ui.learn.ProfileSetupScreen
import app.nastavnik.ui.mass.MassBackStack
import app.nastavnik.ui.mass.MassColors
import app.nastavnik.ui.mass.MassRoot
import app.nastavnik.ui.mass.MassRoute
import app.nastavnik.ui.mass.MassShell
import app.nastavnik.ui.mass.MassTab
import app.nastavnik.ui.mass.MassTheme
import app.nastavnik.ui.mass.SubjectScreen
import app.nastavnik.ui.mass.TextbookPickerScreen
import app.nastavnik.ui.mass.stageCoachAttachment
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.remember
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import app.nastavnik.app
import app.nastavnik.study.StudyWidget
import app.nastavnik.study.LessonQuiet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.nastavnik.overlay.BubbleService

class MainActivity : ComponentActivity() {
    private var screen by mutableStateOf(SCREEN_HOME)

    /** Экран открыла кнопка поверх приложения для записей — закрыв его, возвращаемся туда, где писали. */
    private var fromOverlay = false

    /** Открытая тетрадь (для экрана [SCREEN_NOTEBOOK]). */
    private var notebookId by mutableLongStateOf(0L)
    private var pendingNotebookAsk by mutableStateOf<String?>(null)
    private var practiceMode by mutableStateOf<PracticeMode>(PracticeMode.DailySession)
    private var profileDirectDiagnostic by mutableStateOf(false)
    private var advancedAi by mutableStateOf(false)
    private var activeSubject by mutableStateOf(SchoolSubject.ALGEBRA)
    private var activeLabId by mutableStateOf("parabola")
    private var coachSubject by mutableStateOf<SchoolSubject?>(null)
    private var coachInitialPrompt by mutableStateOf<String?>(null)
    private var coachInitialPhoto by mutableStateOf<Uri?>(null)
    private var massTab by mutableStateOf(MassTab.STUDY)
    private var massStack by mutableStateOf(MassBackStack(MassRoute.Home()))

    private fun mutateMassStack(block: MassBackStack.() -> Unit) {
        val copy = MassBackStack.fromList(massStack.toList())
        copy.block()
        massStack = copy
    }

    /** Режим демо-сцены на экране «Оформление» (только DEBUG). */
    private var debugAppearanceDemo by mutableStateOf<String?>(null)
    private var debugVisionDemoTick by mutableIntStateOf(0)

    /** Пока из «Поделиться» готовятся страницы — показываем, что идёт работа. */
    private var importing by mutableStateOf(false)

    /** Прислали PDF — спросить, это ДЗ или в тетрадь. */
    private var askShared by mutableStateOf<List<Uri>?>(null)

    /** PDF с заданиями из «Поделиться» — для экрана «Домашка». */
    private var sharedHomework by mutableStateOf<Uri?>(null)

    /** Телефон: открытая вкладка. */
    private var phoneTab by mutableStateOf(PhoneTab.TODAY)

    /** Планшет: открытая вкладка капсульной панели. */
    private var tabletTab by mutableStateOf(TabletTab.HOME)

    /** Растёт при каждом onResume — экраны перечитывают состояние разрешений. */
    private var resumeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableHighRefreshRate()
        // Фон всегда светлый — значки строки состояния тёмные и при тёмной теме системы.
        val bars = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        notebookId = savedInstanceState?.getLong(KEY_NOTEBOOK) ?: 0L
        savedInstanceState?.getString(KEY_TAB)?.let { t -> PhoneTab.entries.firstOrNull { it.name == t }?.let { phoneTab = it } }
        savedInstanceState?.getString(KEY_TABLET_TAB)?.let { t -> TabletTab.entries.firstOrNull { it.name == t }?.let { tabletTab = it } }
        savedInstanceState?.getString(KEY_MASS_TAB)?.let { t -> MassTab.entries.firstOrNull { it.name == t }?.let { massTab = it } }
        savedInstanceState?.getString(KEY_SUBJECT)?.let { id -> SchoolSubject.byId(id)?.let { activeSubject = it } }
        if (BuildConfig.MASS) {
            val defaultRoute = if (app.settings.load().profileDone) {
                MassRoute.Home(MassTab.STUDY)
            } else {
                MassRoute.Profile(direct = false)
            }
            val savedStack = savedInstanceState?.getStringArrayList(KEY_MASS_STACK)
            massStack = if (!savedStack.isNullOrEmpty()) {
                MassBackStack.decodeAll(savedStack, fallback = defaultRoute)
            } else {
                val intentRoute = massRouteFrom(intent)
                if (intentRoute != null && intentRoute !is MassRoute.Profile && intentRoute !is MassRoute.Home) {
                    MassBackStack(listOf(defaultRoute, intentRoute))
                } else {
                    MassBackStack(intentRoute ?: defaultRoute)
                }
            }
        } else {
            screen = savedInstanceState?.getString(KEY_SCREEN)
                ?: screenFrom(intent)
                ?: if (app.settings.load().onboardingDone) {
                    SCREEN_HOME
                } else {
                    SCREEN_ONBOARDING
                }
        }
        if (savedInstanceState == null) receiveShared(intent)

        setContent {
            val prefs by remember { app.settings.flow() }.collectAsStateWithLifecycle(initialValue = null)
            // Оформление входит в настройки: поменяли — поток выдаёт новые настройки, и экран сразу перекрашивается.
            val st = prefs ?: app.settings.load()
            val appearance = appearanceOf(st)
            val dark = appearance.resolve(isSystemInDarkTheme()).dark
            LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            val tablet = remember(st.deviceRole) { app.isTablet() }
            NastavnikTheme(appearance) {
                if (BuildConfig.MASS) {
                    val massDark = when (st.themeMode) {
                        "DARK" -> true
                        "LIGHT" -> false
                        else -> isSystemInDarkTheme()
                    }
                    if (importing) {
                        ImportingScreen(dark = massDark, textScale = st.textScale)
                        return@NastavnikTheme
                    }
                    MassRoot(
                        stack = massStack,
                        resumeTick = resumeTick,
                        onMutateStack = { block -> mutateMassStack(block) },
                        onFinish = { finish() },
                    )
                    return@NastavnikTheme
                }
                val go: (String) -> Unit = { target ->
                    fromOverlay = false
                    // На телефоне расписание, оценки и настройки — вкладки главного экрана.
                    when {
                        !tablet && target == SCREEN_SCHEDULE -> { phoneTab = PhoneTab.SCHEDULE; screen = SCREEN_HOME }
                        !tablet && target == SCREEN_GRADES -> { phoneTab = PhoneTab.GRADES; screen = SCREEN_HOME }
                        !tablet && target == SCREEN_SETTINGS -> { phoneTab = PhoneTab.SETTINGS; screen = SCREEN_HOME }
                        tablet && target == SCREEN_SCHEDULE -> { tabletTab = TabletTab.SCHEDULE; screen = SCREEN_HOME }
                        tablet && target == SCREEN_GRADES -> { tabletTab = TabletTab.GRADES; screen = SCREEN_HOME }
                        tablet && target == SCREEN_SETTINGS -> { tabletTab = TabletTab.SETTINGS; screen = SCREEN_HOME }
                        target == SCREEN_REVIEW || target == SCREEN_CLEAN || target == SCREEN_CLEAN_TEST ||
                            target == SCREEN_HISTORY || target == SCREEN_TRAINING -> { screen = SCREEN_HOME }
                        else -> screen = target
                    }
                }
                val home = {
                    screen = SCREEN_HOME
                    if (fromOverlay) moveTaskToBack(true)
                    fromOverlay = false
                }
                val openNotebook: (Long) -> Unit = { id ->
                    notebookId = id
                    pendingNotebookAsk = null
                    // Телефон — только просмотр: пишут стилусом на планшете.
                    go(if (tablet || BuildConfig.MASS) SCREEN_NOTEBOOK else SCREEN_VIEWER)
                }
                val openNotebookWithAsk: (Long, String) -> Unit = { id, prompt ->
                    notebookId = id
                    pendingNotebookAsk = prompt
                    go(if (tablet || BuildConfig.MASS) SCREEN_NOTEBOOK else SCREEN_VIEWER)
                }
                val openPractice: (PracticeMode) -> Unit = { mode ->
                    practiceMode = mode
                    go(SCREEN_PRACTICE)
                }
                val startDiagnosticFromSettings = {
                    profileDirectDiagnostic = true
                    go(SCREEN_PROFILE)
                }
                BackHandler(enabled = true) {
                    when {
                        screen != SCREEN_HOME -> {
                            when (screen) {
                                SCREEN_CLEAN_TEST -> go(SCREEN_CLEAN)
                                SCREEN_APPEARANCE -> go(SCREEN_SETTINGS)
                                SCREEN_VIEWER -> go(SCREEN_NOTEBOOKS)
                                SCREEN_NOTEBOOK -> if (BuildConfig.MASS) {
                                    massTab = MassTab.NOTEBOOKS
                                    home()
                                } else {
                                    go(SCREEN_NOTEBOOKS)
                                }
                                SCREEN_TEXTBOOK_PICKER -> go(SCREEN_SUBJECT)
                                SCREEN_SUBJECT, SCREEN_PROGRAM -> home()
                                SCREEN_LKS -> go(SCREEN_GRADES)
                                SCREEN_SETTINGS_ADVANCED -> go(SCREEN_SETTINGS)
                                SCREEN_PROFILE -> {
                                    profileDirectDiagnostic = false
                                    if (app.settings.profileDone()) home() else finish()
                                }
                                else -> home()
                            }
                        }
                        BuildConfig.MASS && massTab != MassTab.STUDY -> massTab = MassTab.STUDY
                        !BuildConfig.MASS && !tablet && phoneTab != PhoneTab.TODAY -> phoneTab = PhoneTab.TODAY
                        !BuildConfig.MASS && tablet && tabletTab != TabletTab.HOME -> tabletTab = TabletTab.HOME
                        else -> {
                            if (fromOverlay) moveTaskToBack(true) else finish()
                        }
                    }
                }

                if (importing) {
                    ImportingScreen()
                    return@NastavnikTheme
                }
                // Экраны сменяются с физикой Telegram: для тетради — чистый GPU fade без масштабирования AndroidView,
                // для остальных — мягкий параллакс-сдвиг с глубиной (вперёд справа, назад влево).
                val navTarget = screen to (if (screen == SCREEN_NOTEBOOK || screen == SCREEN_VIEWER) notebookId else 0L)
                AnimatedContent(
                    targetState = navTarget,
                    transitionSpec = {
                        when {
                            !android.animation.ValueAnimator.areAnimatorsEnabled() ->
                                EnterTransition.None togetherWith ExitTransition.None
                            targetState.first == SCREEN_NOTEBOOK || initialState.first == SCREEN_NOTEBOOK ->
                                fadeIn(tween(190, easing = Motion.TelegramOut))
                                    .togetherWith(fadeOut(tween(130, easing = Motion.Accelerate)))
                            targetState.first == SCREEN_HOME ->
                                (fadeIn(tween(240, easing = Motion.TelegramOut)) +
                                    slideInHorizontally(tween(260, easing = Motion.TelegramOut)) { -(it * 0.10f).toInt() } +
                                    scaleIn(tween(260, easing = Motion.TelegramOut), initialScale = 0.97f))
                                    .togetherWith(
                                        fadeOut(tween(170, easing = Motion.Accelerate)) +
                                            slideOutHorizontally(tween(240, easing = Motion.TelegramOut)) { (it * 0.16f).toInt() },
                                    )
                            else ->
                                (fadeIn(tween(240, easing = Motion.TelegramOut)) +
                                    slideInHorizontally(tween(280, easing = Motion.TelegramOut)) { (it * 0.16f).toInt() })
                                    .togetherWith(
                                        fadeOut(tween(170, easing = Motion.Accelerate)) +
                                            slideOutHorizontally(tween(260, easing = Motion.TelegramOut)) { -(it * 0.08f).toInt() } +
                                            scaleOut(tween(240, easing = Motion.TelegramOut), targetScale = 0.97f),
                                    )
                        }
                    },
                    label = "screen",
                ) { (target, targetNotebookId) ->
                    when (target) {
                        SCREEN_NOTEBOOKS -> NotebooksScreen(
                            resumeTick,
                            onBack = home,
                            onOpen = openNotebook,
                            readOnly = !tablet && !BuildConfig.MASS,
                            onSearch = { go(SCREEN_SEARCH) },
                        )
                        SCREEN_VIEWER -> NotebookViewer(targetNotebookId, onBack = { go(SCREEN_NOTEBOOKS) })
                        SCREEN_SCHEDULE -> ScheduleScreen(onBack = home)
                        SCREEN_GRADES -> GradesScreen(onBack = home, onSettings = { go(SCREEN_SETTINGS) }, onLks = { go(SCREEN_LKS) })
                        SCREEN_LKS -> LksScreen(onBack = { go(SCREEN_GRADES) }, onDone = { go(SCREEN_GRADES) })
                        SCREEN_NOTEBOOK -> if (targetNotebookId != 0L) {
                            NotebookScreen(
                                targetNotebookId,
                                onBack = {
                                    if (BuildConfig.MASS) {
                                        massTab = MassTab.NOTEBOOKS
                                        home()
                                    } else {
                                        go(SCREEN_NOTEBOOKS)
                                    }
                                },
                                onCleanReady = { go(SCREEN_CLEAN) },
                                onSettings = { go(SCREEN_SETTINGS) },
                                onOpenNotebook = openNotebook,
                                debugDemoTick = debugVisionDemoTick,
                                pendingAsk = pendingNotebookAsk,
                                onPendingAskConsumed = { pendingNotebookAsk = null },
                            )
                        } else {
                            NotebooksScreen(resumeTick, onBack = home, onOpen = openNotebook, onSearch = { go(SCREEN_SEARCH) })
                        }
                        SCREEN_PRACTICE -> PracticeScreen(
                            mode = practiceMode,
                            onBack = home,
                            onOpenMap = { go(SCREEN_MAP) },
                            onPracticeTopic = { topicId -> openPractice(PracticeMode.SingleTopic(topicId)) },
                            onOpenLab = { labId ->
                                activeLabId = labId
                                go(SCREEN_LAB)
                            },
                        )
                        SCREEN_MAP -> KnowledgeMapScreen(
                            onBack = home,
                            onPracticeTopic = { topicId -> openPractice(PracticeMode.SingleTopic(topicId)) },
                            onAskMentor = { topic ->
                                if (BuildConfig.MASS) {
                                    coachSubject = app.programs.primaryMathSubject(st.learnerGrade)
                                    coachInitialPrompt = "Объясни тему «${topic.title}» простыми словами по нашей программе: главная идея, один разобранный пример и типичная ошибка. Потом дай мне одну похожую задачу без ответа."
                                    coachInitialPhoto = null
                                    go(SCREEN_COACH)
                                } else {
                                    lifecycleScope.launch {
                                        val book = withContext(Dispatchers.IO) {
                                            app.notebooks.store.create(topic.title, Paper.GRID).first
                                        }
                                        openNotebookWithAsk(
                                            book.id,
                                            "Объясни тему «${topic.title}» простыми словами: главная идея, один разобранный пример и типичная ошибка. Потом дай мне одну похожую задачу без ответа.",
                                        )
                                    }
                                }
                            },
                        )
                        SCREEN_SUBJECT, SCREEN_PROGRAM -> SubjectScreen(
                            subject = activeSubject,
                            onBack = home,
                            onPickTextbook = { go(SCREEN_TEXTBOOK_PICKER) },
                            onOpenCoach = { subj, prompt, photoUri ->
                                coachSubject = subj
                                coachInitialPrompt = prompt
                                coachInitialPhoto = photoUri
                                go(SCREEN_COACH)
                            },
                            onPracticeTopic = { topicId -> openPractice(PracticeMode.SingleTopic(topicId)) },
                            onOpenLab = { labId ->
                                activeLabId = labId
                                go(SCREEN_LAB)
                            },
                            onOpenMap = { go(SCREEN_MAP) },
                            onOpenNotebook = openNotebook,
                        )
                        SCREEN_TEXTBOOK_PICKER -> TextbookPickerScreen(
                            subject = activeSubject,
                            onBack = { go(SCREEN_SUBJECT) },
                        )
                        SCREEN_LAB -> MathLabScreen(
                            initialLabId = activeLabId,
                            onBack = home,
                            onPracticeTopic = { topicId -> openPractice(PracticeMode.SingleTopic(topicId)) },
                        )
                        SCREEN_COACH -> GuidedCoachScreen(
                            initialSubject = coachSubject,
                            initialPrompt = coachInitialPrompt,
                            initialPhotoUri = coachInitialPhoto,
                            onInitialConsumed = {
                                coachInitialPrompt = null
                                coachInitialPhoto = null
                            },
                            onBack = home,
                            onOpenProgram = { subj ->
                                activeSubject = subj
                                go(SCREEN_SUBJECT)
                            },
                            onOpenSettings = { go(SCREEN_SETTINGS) },
                        )
                        SCREEN_PROFILE -> ProfileSetupScreen(
                            startDiagnosticDirectly = profileDirectDiagnostic,
                            onDone = {
                                profileDirectDiagnostic = false
                                home()
                            },
                        )
                        SCREEN_EXAMS -> ExamsScreen(onBack = home)
                        SCREEN_ONBOARDING -> OnboardingScreen(resumeTick, onDone = { screen = SCREEN_HOME }, onSkip = { screen = SCREEN_HOME })
                        SCREEN_SETTINGS -> if (BuildConfig.MASS) MassSettingsScreen(
                            onBack = home,
                            onRunDiagnostic = startDiagnosticFromSettings,
                        ) else SettingsScreen(
                            onBack = home,
                            onAppearance = { go(SCREEN_APPEARANCE) },
                            onOnboarding = { go(SCREEN_ONBOARDING) },
                            onLks = { go(SCREEN_LKS) },
                            go = go,
                            onRunDiagnostic = startDiagnosticFromSettings,
                        )
                        SCREEN_SETTINGS_ADVANCED -> SettingsScreen(
                            onBack = { go(SCREEN_SETTINGS) },
                            openAiPage = advancedAi,
                            onAppearance = { go(SCREEN_APPEARANCE) },
                            onOnboarding = { go(SCREEN_PROFILE) },
                            go = go,
                            onRunDiagnostic = startDiagnosticFromSettings,
                        )
                        SCREEN_REMINDERS -> RemindersScreen(onBack = home)
                        SCREEN_HOMEWORK -> HomeworkScreen(
                            resumeTick, onBack = home, openNotebook = openNotebook,
                            sharedFile = sharedHomework, onSharedUsed = { sharedHomework = null },
                        )
                        SCREEN_APPEARANCE -> AppearanceScreen(onBack = { go(SCREEN_SETTINGS) }, initialMascotDemoMode = debugAppearanceDemo)
                        SCREEN_SEARCH -> SearchScreen(
                            onBack = home,
                            onOpenNotebook = openNotebook,
                        )
                        SCREEN_PROGRESS -> ProgressScreen(onBack = home)
                        else -> if (BuildConfig.MASS) {
                            MassShell(
                                tab = massTab,
                                onTab = { massTab = it },
                                resumeTick = resumeTick,
                                openNotebook = openNotebook,
                                openSubject = { subj ->
                                    activeSubject = subj
                                    go(SCREEN_SUBJECT)
                                },
                                openCoach = { subj, prompt, photoUri ->
                                    coachSubject = subj
                                    coachInitialPrompt = prompt
                                    coachInitialPhoto = photoUri
                                    go(SCREEN_COACH)
                                },
                                openCoachConversation = { go(SCREEN_COACH) },
                                openPractice = { go(SCREEN_PRACTICE) },
                                openLab = { go(SCREEN_LAB) },
                                openReview = { go(SCREEN_REVIEW) },
                                openMap = { go(SCREEN_MAP) },
                                openCoachHistory = { go(SCREEN_HISTORY) },
                                openCleanHistory = { go(SCREEN_HISTORY) },
                                openSettings = { go(SCREEN_SETTINGS) },
                            )
                        }
                        else if (tablet) TabletShell(
                            tab = tabletTab,
                            onTab = { tabletTab = it },
                            tabBarPosition = TabBarPosition.forTablet(st.tabletTabBar),
                            sideCapsuleBias = st.sideCapsuleBias,
                            showSideCapsuleLabels = st.sideCapsuleShowLabels,
                            showBottomTabLabels = st.bottomTabShowLabels,
                            resumeTick = resumeTick,
                            go = go,
                            openNotebook = openNotebook,
                            onRunDiagnostic = startDiagnosticFromSettings,
                        ) else PhoneShell(
                            tab = phoneTab,
                            onTab = { phoneTab = it },
                            tabBarPosition = TabBarPosition.forPhone(st.phoneTabBar),
                            sideCapsuleBias = st.sideCapsuleBias,
                            showSideCapsuleLabels = st.sideCapsuleShowLabels,
                            showBottomTabLabels = st.bottomTabShowLabels,
                            resumeTick = resumeTick,
                            go = go,
                            openNotebook = openNotebook,
                            onRunDiagnostic = startDiagnosticFromSettings,
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (BuildConfig.MASS) {
            massRouteFrom(intent)?.let { route ->
                mutateMassStack {
                    if (route is MassRoute.Home) {
                        if (!popTo { it is MassRoute.Home }) reset(route) else replaceTop(route)
                    } else {
                        push(route)
                    }
                }
            }
        } else {
            screenFrom(intent)?.let { screen = it }
        }
        receiveShared(intent)
    }

    /**
     * Фото или PDF из любого приложения («Поделиться», «Открыть с помощью») — новая тетрадь:
     * поверх можно писать, а наставник видит все страницы.
     */
    private fun receiveShared(intent: Intent) {
        val uris = sharedUris(intent)
        if (uris.isEmpty()) return
        val type = intent.type ?: uris.firstOrNull()?.let { u ->
            runCatching { contentResolver.getType(u) }.getOrNull()
        }.orEmpty()
        // PDF — может быть домашкой: спросим.
        if (type.contains("pdf")) { importShared(uris, "pdf"); return }
        importShared(uris, type)
    }

    private fun importShared(uris: List<Uri>, type: String) {
        if (BuildConfig.MASS && !type.contains("pdf") && uris.size == 1) {
            // Одиночный снимок из «Поделиться» в массовой версии сразу передаём Наставнику для разбора задания.
            importing = true
            lifecycleScope.launch {
                val staged = stageCoachAttachment(this@MainActivity, uris.first())
                importing = false
                if (staged != null) {
                    fromOverlay = false
                    mutateMassStack { push(MassRoute.Coach(photoUri = staged.toString())) }
                } else {
                    android.widget.Toast.makeText(
                        this@MainActivity,
                        "Не удалось прочитать переданный снимок",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            return
        }
        importing = true
        lifecycleScope.launch {
            val meta = runCatching {
                val nbs = app.notebooks
                if (type.contains("pdf")) nbs.importPdf(uris.first()) else nbs.importImages(uris)
            }.getOrNull()
            importing = false
            if (meta != null) {
                fromOverlay = false
                if (BuildConfig.MASS) {
                    mutateMassStack { push(MassRoute.Notebook(meta.id)) }
                } else {
                    notebookId = meta.id
                    screen = if (app.isTablet()) SCREEN_NOTEBOOK else SCREEN_VIEWER
                }
            } else {
                android.widget.Toast.makeText(
                    this@MainActivity,
                    "Не удалось импортировать файл в тетрадь",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    private fun sharedUris(intent: Intent): List<Uri> {
        val raw = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            else -> emptyList()
        }
        return raw.filter { it.scheme.equals("content", ignoreCase = true) }
    }

    private fun massRouteFrom(intent: Intent): MassRoute? {
        if (BuildConfig.DEBUG) {
            intent.getStringExtra("debug_theme")?.let { app.settings.setThemeMode(it) }
            intent.getStringExtra("debug_snap")?.takeIf { it.isNotBlank() }?.let { snapName ->
                val delayMs = intent.getLongExtra("debug_snap_delay_ms", 1800L)
                scheduleDebugWindowSnapshot(snapName, delayMs)
            }
        }
        val s = intent.getStringExtra(EXTRA_SCREEN) ?: return null
        return MassRoute.fromIntentScreen(s, profileDone = app.settings.profileDone())
    }

    /**
     * Какой экран открыть по интенту. Экран, открытый кнопкой поверх записей, по «Назад» возвращает туда.
     * Ярлык «Запустить наставника» включает его и сразу уходит в фон — к записям.
     */
    private fun screenFrom(intent: Intent): String? {
        if (BuildConfig.DEBUG) {
            intent.getStringExtra("debug_role")?.let { app.settings.setDeviceRole(it) }
            intent.getStringExtra("debug_theme")?.let { app.settings.setThemeMode(it) }
            intent.getStringExtra("debug_tablet_tab_bar")?.let {
                app.settings.setTabletTabBar(TabBarPosition.forTablet(it))
            }
            intent.getStringExtra("debug_phone_tab_bar")?.let {
                app.settings.setPhoneTabBar(TabBarPosition.forPhone(it))
            }
            if (intent.getBooleanExtra("debug_skip_onboarding", false)) {
                app.settings.setOnboardingDone(true)
            }
            if (intent.hasExtra("debug_side_labels")) {
                app.settings.setSideCapsuleShowLabels(intent.getBooleanExtra("debug_side_labels", true))
            }
            intent.getStringExtra("debug_mascot_color")?.let {
                app.settings.setMascotColor(MascotColor.fromId(it))
            }
            intent.getStringExtra("debug_vision_style")?.let {
                app.settings.setMentorVisionStyle(MentorVisionStyle.fromId(it))
            }
            debugAppearanceDemo = intent.getStringExtra("debug_appearance_demo")
            intent.getStringExtra("debug_snap")?.takeIf { it.isNotBlank() }?.let { snapName ->
                val delayMs = intent.getLongExtra("debug_snap_delay_ms", 1800L)
                scheduleDebugWindowSnapshot(snapName, delayMs)
            }
            intent.getStringExtra("debug_vision_demo")?.takeIf { it.isNotBlank() }?.let { mode ->
                val nbId = ensureDebugVisionNotebook()
                notebookId = nbId
                NotebookVisionDemoStart.put(nbId, mode)
                debugVisionDemoTick++
                return SCREEN_NOTEBOOK
            }
        }
        val s = intent.getStringExtra(EXTRA_SCREEN) ?: return null
        fromOverlay = intent.getBooleanExtra(EXTRA_FROM_OVERLAY, false)
        // Расписание, успеваемость и настройки (на телефоне) — вкладки оболочки.
        if (!app.isTablet()) when (s) {
            SCREEN_GRADES -> { phoneTab = PhoneTab.GRADES; return SCREEN_HOME }
            SCREEN_SCHEDULE -> { phoneTab = PhoneTab.SCHEDULE; return SCREEN_HOME }
            SCREEN_SETTINGS -> { phoneTab = PhoneTab.SETTINGS; return SCREEN_HOME }
        } else when (s) {
            SCREEN_GRADES -> { tabletTab = TabletTab.GRADES; return SCREEN_HOME }
            SCREEN_SCHEDULE -> { tabletTab = TabletTab.SCHEDULE; return SCREEN_HOME }
            SCREEN_SETTINGS -> { tabletTab = TabletTab.SETTINGS; return SCREEN_HOME }
        }
        intent.getLongExtra(EXTRA_NOTEBOOK, 0L).takeIf { it != 0L }?.let { notebookId = it }
        if (s == ACTION_NEW_NOTEBOOK) {
            if (app.isTablet() && !BuildConfig.MASS) {
                lifecycleScope.launch {
                    val m = withContext(Dispatchers.IO) {
                        val inf = app.settings.defaultInfiniteCanvas()
                        app.notebooks.store.create(app.notebooks.defaultTitle(), Paper.GRID, infinite = inf).first
                    }
                    notebookId = m.id
                    pendingNotebookAsk = null
                    screen = SCREEN_NOTEBOOK
                }
            }
            return SCREEN_NOTEBOOKS
        }
        if (s == SCREEN_NOTEBOOK && !app.isTablet() && !BuildConfig.MASS && notebookId != 0L) {
            return SCREEN_VIEWER
        }
        if (BuildConfig.MASS && !app.settings.profileDone() && (s == SCREEN_PRACTICE || s == SCREEN_MAP)) {
            return SCREEN_PROFILE
        }
        if (s == ACTION_START_MENTOR || s == SCREEN_HISTORY || s == SCREEN_CLEAN || s == SCREEN_CLEAN_TEST || s == SCREEN_TRAINING || s == SCREEN_REVIEW) {
            return SCREEN_HOME
        }
        return s
    }

    override fun onResume() {
        super.onResume()
        enableHighRefreshRate()
        resumeTick++
        if (!BuildConfig.MASS) app.sync.onForeground()
        // Оценки, виджет и телеметрия — в фоне, чтобы первый кадр при возврате открывался плавно.
        app.appScope.launch(Dispatchers.IO) {
            if (!BuildConfig.MASS) {
                runCatching { StudyWidget.refresh(this@MainActivity) }
                runCatching { app.grades.refresh(); app.grades.refreshLks() }
                runCatching { LessonQuiet.update(this@MainActivity) }
                runCatching { TelegramMetrics.reportAppOpen(this@MainActivity, app.appScope, app.http) }
            }
        }
        app.checkUpdateInBackground()
    }

    /**
     * Включение максимальной частоты экрана (120/144 Гц) для плавной анимации и мгновенного отклика пера.
     */
    private fun enableHighRefreshRate() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            runCatching {
                val display = display
                val modes = display?.supportedModes ?: emptyArray()
                val maxMode = modes.maxByOrNull { it.refreshRate }
                if (maxMode != null && maxMode.refreshRate > 60f) {
                    val lp = window.attributes
                    lp.preferredDisplayModeId = maxMode.modeId
                    window.attributes = lp
                }
            }
        } else {
            runCatching {
                @Suppress("DEPRECATION")
                val modes = window.windowManager.defaultDisplay.supportedModes
                val maxMode = modes.maxByOrNull { it.refreshRate }
                if (maxMode != null && maxMode.refreshRate > 60f) {
                    val lp = window.attributes
                    lp.preferredDisplayModeId = maxMode.modeId
                    window.attributes = lp
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Ушли из приложения — отправляем сделанное на другие устройства.
        if (!BuildConfig.MASS) app.sync.soon(300)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SCREEN, screen)
        outState.putLong(KEY_NOTEBOOK, notebookId)
        outState.putString(KEY_TAB, phoneTab.name)
        outState.putString(KEY_TABLET_TAB, tabletTab.name)
        outState.putString(KEY_MASS_TAB, massTab.name)
        outState.putString(KEY_SUBJECT, activeSubject.id)
        if (BuildConfig.MASS) {
            outState.putStringArrayList(KEY_MASS_STACK, massStack.encodeAll())
        }
    }

    private fun isStylusBackKey(keyCode: Int, event: android.view.KeyEvent): Boolean =
        keyCode == android.view.KeyEvent.KEYCODE_BACK && (
            event.isFromSource(android.view.InputDevice.SOURCE_STYLUS) ||
                (event.source and android.view.InputDevice.SOURCE_BLUETOOTH_STYLUS != 0)
            )

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (isStylusBackKey(keyCode, event)) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (isStylusBackKey(keyCode, event)) return true
        return super.onKeyUp(keyCode, event)
    }

    private fun ensureDebugVisionNotebook(): Long {
        app.settings.setEditorTipsShown()
        val store = app.notebooks.store
        val existing = store.list().firstOrNull { it.title == "Матанализ · Пределы" }
        val penBlue = 0xFF1F4FD1.toInt()
        val inkDark = 0xFF16161A.toInt()
        val page = InkPage(
            id = existing?.pages?.firstOrNull() ?: store.newId(),
            paper = Paper.GRID,
            texts = mutableListOf(
                TextBox(70f, 95f, 820f, "Задача: вычислить предел при x -> 0", 30f, inkDark),
                TextBox(70f, 195f, 820f, "1) lim (sin 3x) / (x · cos x)", 32f, penBlue),
                TextBox(70f, 305f, 820f, "2) sin 3x = 3x - (9/2)x³ + o(x³)", 32f, penBlue),
                TextBox(70f, 415f, 820f, "3) lim (3x / (x · cos x)) = 3 / cos 0", 32f, penBlue),
                TextBox(70f, 525f, 520f, "4) Ответ: 3", 34f, penBlue),
            ),
            strokes = mutableListOf(
                Stroke(
                    Tool.PEN,
                    penBlue,
                    3.6f,
                    floatArrayOf(
                        72f, 578f, 0.7f,
                        150f, 576f, 0.8f,
                        230f, 579f, 0.8f,
                        305f, 575f, 0.7f,
                    ),
                ),
            ),
        )
        return if (existing != null) {
            store.savePage(existing.id, page)
            existing.id
        } else {
            store.createWith("Матанализ · Пределы", listOf(page), subject = "Матанализ").id
        }
    }

    private fun scheduleDebugWindowSnapshot(fileName: String, delayMs: Long) {
        if (!BuildConfig.DEBUG) return
        val safeName = fileName.substringAfterLast('/').ifBlank { "debug_snap.png" }
        val dir = externalCacheDir ?: cacheDir
        val outFile = java.io.File(dir, safeName)
        val tmpFile = java.io.File(dir, "$safeName.tmp")
        outFile.delete()
        tmpFile.delete()
        lifecycleScope.launch {
            for (i in 0 until 60) {
                val d = window?.decorView
                if (d != null && d.width > 0 && d.height > 0) break
                kotlinx.coroutines.delay(50L)
            }
            kotlinx.coroutines.delay(delayMs.coerceIn(200L, 15_000L))
            val decor = window?.decorView ?: return@launch
            if (decor.width <= 0 || decor.height <= 0) return@launch
            val bmp = android.graphics.Bitmap.createBitmap(
                decor.width,
                decor.height,
                android.graphics.Bitmap.Config.ARGB_8888,
            )
            bmp.eraseColor(android.graphics.Color.rgb(246, 247, 251))
            try {
                decor.draw(android.graphics.Canvas(bmp))
                withContext(Dispatchers.IO) {
                    val bytes = java.io.ByteArrayOutputStream(256 * 1024).use { bos ->
                        bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bos)
                        bos.toByteArray()
                    }
                    java.io.FileOutputStream(tmpFile).use { fos ->
                        fos.write(bytes)
                        fos.fd.sync()
                    }
                    tmpFile.renameTo(outFile)
                }
            } finally {
                bmp.recycle()
            }
        }
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
        const val SCREEN_HOME = "home"
        const val SCREEN_SETTINGS = "settings"
        const val SCREEN_SETTINGS_ADVANCED = "settings_advanced"
        const val SCREEN_HISTORY = "history"
        const val SCREEN_ONBOARDING = "onboarding"
        const val SCREEN_CLEAN_TEST = "clean_test"
        const val SCREEN_CLEAN = "clean"
        const val SCREEN_REVIEW = "review"
        const val SCREEN_PROGRESS = "progress"
        const val SCREEN_NOTEBOOKS = "notebooks"
        const val SCREEN_TRAINING = "training"
        const val SCREEN_SEARCH = "search"
        const val SCREEN_APPEARANCE = "appearance"
        const val SCREEN_EXAMS = "exams"
        const val SCREEN_NOTEBOOK = "notebook"
        const val SCREEN_SCHEDULE = "schedule"
        const val SCREEN_VIEWER = "viewer"
        const val SCREEN_GRADES = "grades"
        const val SCREEN_LKS = "lks"
        const val SCREEN_HOMEWORK = "homework"
        const val SCREEN_REMINDERS = "reminders"
        const val SCREEN_PRACTICE = "practice"
        const val SCREEN_MAP = "map"
        const val SCREEN_PROFILE = "profile"
        const val SCREEN_PROGRAM = "program"
        const val SCREEN_SUBJECT = "subject"
        const val SCREEN_TEXTBOOK_PICKER = "textbook_picker"
        const val SCREEN_LAB = "lab"
        const val SCREEN_COACH = "coach"
        const val EXTRA_NOTEBOOK = "notebook_id"
        const val EXTRA_FROM_OVERLAY = "from_overlay"

        /** Ярлык на значке приложения: включить наставника. */
        const val ACTION_START_MENTOR = "start"

        /** Быстрое создание новой тетради с виджета «Конспекты». */
        const val ACTION_NEW_NOTEBOOK = "new_notebook"
        private const val KEY_SCREEN = "screen"
        private const val KEY_NOTEBOOK = "notebook"
        private const val KEY_TAB = "phone_tab"
        private const val KEY_TABLET_TAB = "tablet_tab"
        private const val KEY_MASS_TAB = "mass_tab"
        private const val KEY_MASS_STACK = "mass_stack"
        private const val KEY_SUBJECT = "active_subject"
    }
}

/** Пока из присланных фото или PDF готовятся страницы. */
@Composable
private fun ImportingScreen(dark: Boolean = false, textScale: Float = 1f) {
    if (BuildConfig.MASS) {
        MassTheme(dark = dark, textScale = textScale) {
            val mc = MassColors.current
            Box(Modifier.fillMaxSize().background(mc.bg), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator(color = mc.accent, trackColor = mc.accentSoft)
                    Text("Готовлю страницы тетради…", style = MaterialTheme.typography.titleMedium, color = mc.ink)
                }
            }
        }
    } else {
        Box(Modifier.fillMaxSize().paperBackdrop(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                CircularProgressIndicator(color = Brand.Accent, trackColor = Brand.Accent.copy(alpha = 0.12f))
                Text("Готовлю страницы тетради…", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** Оформление из настроек — одно для всех экранов. */
internal fun appearanceOf(st: AppSettings) = Appearance(
    mode = runCatching { ThemeMode.valueOf(st.themeMode) }.getOrDefault(ThemeMode.LIGHT),
    light = st.lightTheme,
    dark = st.darkTheme,
    accent = st.accent,
    backdrop = runCatching { Backdrop.valueOf(st.backdrop) }.getOrDefault(Backdrop.PLAIN),
    textScale = st.textScale,
    mascotColor = MascotColor.fromId(st.mascotColor),
    visionStyle = MentorVisionStyle.fromId(st.mentorVisionStyle),
    customMascotEnabled = st.customMascotEnabled,
    designStyle = UiDesignStyle.byId(st.uiDesignStyle),
    siriusStyle = st.siriusStyle,
)
