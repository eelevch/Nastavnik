package app.nastavnik.ui.mass

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.nastavnik.app
import app.nastavnik.program.SchoolSubject
import app.nastavnik.ui.CleanScreen
import app.nastavnik.ui.CleanTestScreen
import app.nastavnik.ui.HistoryScreen
import app.nastavnik.ui.MainActivity
import app.nastavnik.ui.Motion
import app.nastavnik.ui.NotebookScreen
import app.nastavnik.ui.ReviewScreen
import app.nastavnik.ui.learn.GuidedCoachScreen
import app.nastavnik.ui.learn.KnowledgeMapScreen
import app.nastavnik.ui.learn.MassSettingsScreen
import app.nastavnik.ui.learn.MathLabScreen
import app.nastavnik.ui.learn.PracticeMode
import app.nastavnik.ui.learn.PracticeScreen
import app.nastavnik.ui.learn.ProfileSetupScreen

/**
 * Корневой навигатор массовой редакции на базе [MassBackStack].
 * Держит единый [BackHandler], сохраняет состояние экранов в [rememberSaveableStateHolder]
 * и возвращает пользователя ровно туда, откуда он пришёл.
 */
@Composable
fun MassRoot(
    stack: MassBackStack,
    resumeTick: Int,
    onMutateStack: (MassBackStack.() -> Unit) -> Unit,
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val top = stack.top
    val topIndex = stack.size - 1
    val slidePx = with(LocalDensity.current) { 8.dp.roundToPx() }
    val holder = rememberSaveableStateHolder()

    var previousKeys by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(stack) {
        val currentKeys = stack.toList().mapIndexed { i, r -> "$i:${r.encode()}" }
        val currentSet = currentKeys.toSet()
        previousKeys.forEach { oldKey ->
            if (oldKey !in currentSet) {
                holder.removeState(oldKey)
            }
        }
        previousKeys = currentKeys
    }

    val push: (MassRoute) -> Unit = { route ->
        onMutateStack { push(route) }
    }
    val pop: () -> Unit = {
        var handled = false
        onMutateStack {
            if (pop()) {
                handled = true
            } else {
                val root = this.top
                if (root is MassRoute.Home && root.tab != MassTab.STUDY) {
                    replaceTop(MassRoute.Home(MassTab.STUDY))
                    handled = true
                }
            }
        }
        if (!handled) onFinish()
    }
    val goHome: (MassTab) -> Unit = { tab ->
        val homeRoute = MassRoute.Home(tab)
        onMutateStack {
            if (!popTo { it is MassRoute.Home }) reset(homeRoute) else replaceTop(homeRoute)
        }
    }

    val legacyGo: (String) -> Unit = { screen ->
        when (screen) {
            MainActivity.SCREEN_REVIEW -> push(MassRoute.Review)
            MainActivity.SCREEN_MAP -> push(MassRoute.Map)
            MainActivity.SCREEN_HISTORY -> push(MassRoute.CleanHistory)
            MainActivity.SCREEN_SETTINGS -> push(MassRoute.Settings)
            MainActivity.SCREEN_PRACTICE -> push(MassRoute.Practice())
            MainActivity.SCREEN_COACH -> push(MassRoute.Coach())
            MainActivity.SCREEN_NOTEBOOKS -> goHome(MassTab.NOTEBOOKS)
            MainActivity.SCREEN_HOMEWORK -> goHome(MassTab.NOTEBOOKS)
            MainActivity.SCREEN_CLEAN -> push(MassRoute.Clean)
            MainActivity.SCREEN_CLEAN_TEST -> push(MassRoute.CleanTest)
            MainActivity.SCREEN_HOME -> goHome(MassTab.STUDY)
            else -> Unit
        }
    }

    BackHandler(enabled = true) {
        pop()
    }

    AnimatedContent(
        targetState = topIndex to top,
        contentKey = { (i, r) -> "$i:${r.encode()}" },
        transitionSpec = {
            val isNotebookTransition = targetState.second is MassRoute.Notebook || initialState.second is MassRoute.Notebook
            if (isNotebookTransition) {
                fadeIn(tween(190, easing = Motion.Decelerate))
                    .togetherWith(fadeOut(tween(130, easing = Motion.Accelerate)))
            } else {
                (fadeIn(tween(200, easing = Motion.Decelerate)) +
                    slideInHorizontally(tween(200, easing = Motion.Decelerate)) { slidePx })
                    .togetherWith(
                        fadeOut(tween(140, easing = Motion.Accelerate)) +
                            slideOutHorizontally(tween(140, easing = Motion.Accelerate)) { -slidePx },
                    )
            }
        },
        label = "mass_route",
    ) { (idx, route) ->
        holder.SaveableStateProvider("$idx:${route.encode()}") {
            Box(Modifier.fillMaxSize()) {
                when (route) {
                    is MassRoute.Home -> MassShell(
                        tab = route.tab,
                        onTab = { newTab ->
                            onMutateStack { replaceTop(MassRoute.Home(newTab)) }
                        },
                        resumeTick = resumeTick,
                        go = legacyGo,
                        openNotebook = { nbId -> push(MassRoute.Notebook(nbId)) },
                        openSubject = { subj -> push(MassRoute.Subject(subj.id)) },
                        openCoach = { subj, prompt, photoUri ->
                            push(
                                MassRoute.Coach(
                                    subjectId = subj?.id,
                                    prompt = prompt,
                                    photoUri = photoUri?.toString(),
                                ),
                            )
                        },
                    )

                    is MassRoute.Subject -> {
                        val subject = SchoolSubject.byId(route.subjectId) ?: SchoolSubject.ALGEBRA
                        SubjectScreen(
                            subject = subject,
                            onBack = pop,
                            onPickTextbook = { push(MassRoute.TextbookPicker(subject.id)) },
                            onOpenCoach = { subj, prompt, photoUri ->
                                push(
                                    MassRoute.Coach(
                                        subjectId = subj.id,
                                        prompt = prompt,
                                        photoUri = photoUri?.toString(),
                                    ),
                                )
                            },
                            onPracticeTopic = { topicId ->
                                push(MassRoute.Practice(MassRoute.Practice.topic(topicId)))
                            },
                            onOpenLab = { labId -> push(MassRoute.Lab(labId)) },
                            onOpenMap = { push(MassRoute.Map) },
                            onRunDiagnostic = { push(MassRoute.Profile(direct = true)) },
                            onOpenHomework = { goHome(MassTab.NOTEBOOKS) },
                            onOpenNotebook = { nbId -> push(MassRoute.Notebook(nbId)) },
                        )
                    }

                    is MassRoute.TextbookPicker -> {
                        val subject = SchoolSubject.byId(route.subjectId) ?: SchoolSubject.ALGEBRA
                        TextbookPickerScreen(
                            subject = subject,
                            onBack = pop,
                        )
                    }

                    is MassRoute.Coach -> {
                        var consumed by rememberSaveable { mutableStateOf(false) }
                        GuidedCoachScreen(
                            initialSubject = route.subjectId?.let(SchoolSubject::byId),
                            initialPrompt = route.prompt.takeUnless { consumed },
                            initialPhotoUri = route.photoUri.takeUnless { consumed }?.let(Uri::parse),
                            onInitialConsumed = { consumed = true },
                            onBack = pop,
                            onOpenProgram = { subj -> push(MassRoute.Subject(subj.id)) },
                            onOpenSettings = { push(MassRoute.Settings) },
                            onOpenLab = { labId -> push(MassRoute.Lab(labId)) },
                            onOpenPractice = { push(MassRoute.Practice()) },
                        )
                    }

                    is MassRoute.Practice -> PracticeScreen(
                        mode = decodePracticeMode(route.modeToken),
                        onBack = pop,
                        onOpenMap = { push(MassRoute.Map) },
                        onPracticeTopic = { topicId ->
                            push(MassRoute.Practice(MassRoute.Practice.topic(topicId)))
                        },
                        onOpenLab = { labId -> push(MassRoute.Lab(labId)) },
                    )

                    MassRoute.Map -> KnowledgeMapScreen(
                        onBack = pop,
                        onPracticeTopic = { topicId ->
                            push(MassRoute.Practice(MassRoute.Practice.topic(topicId)))
                        },
                        onAskMentor = { topic ->
                            val grade = host.settings.learnerGrade()
                            val mathSubj = host.programs.primaryMathSubject(grade)
                            push(
                                MassRoute.Coach(
                                    subjectId = mathSubj.id,
                                    prompt = "Объясни тему «${topic.title}» простыми словами по нашей программе: главная идея, один разобранный пример и типичная ошибка. Потом дай мне одну похожую задачу без ответа.",
                                ),
                            )
                        },
                    )

                    is MassRoute.Lab -> MathLabScreen(
                        initialLabId = route.labId,
                        onBack = pop,
                        onPracticeTopic = { topicId ->
                            push(MassRoute.Practice(MassRoute.Practice.topic(topicId)))
                        },
                    )

                    is MassRoute.Profile -> ProfileSetupScreen(
                        startDiagnosticDirectly = route.direct,
                        onDone = {
                            if (route.direct && stack.size > 1) {
                                pop()
                            } else {
                                onMutateStack { reset(MassRoute.Home(MassTab.STUDY)) }
                            }
                        },
                    )

                    MassRoute.Settings -> MassSettingsScreen(
                        onBack = pop,
                        onAdvanced = { /* Расширенные настройки Сириуса скрыты в массовой редакции. */ },
                        onRunDiagnostic = { push(MassRoute.Profile(direct = true)) },
                    )

                    is MassRoute.Notebook -> {
                        var askConsumed by rememberSaveable { mutableStateOf(false) }
                        NotebookScreen(
                            notebookId = route.id,
                            onBack = pop,
                            onCleanReady = { push(MassRoute.Clean) },
                            onSettings = { push(MassRoute.Settings) },
                            onOpenNotebook = { nbId -> push(MassRoute.Notebook(nbId)) },
                            pendingAsk = route.ask.takeUnless { askConsumed },
                            onPendingAskConsumed = { askConsumed = true },
                        )
                    }

                    MassRoute.Review -> ReviewScreen(
                        onBack = pop,
                        onExample = { push(MassRoute.CleanTest) },
                    )

                    MassRoute.CleanHistory -> HistoryScreen(
                        onBack = pop,
                        onCleanReady = { push(MassRoute.Clean) },
                    )

                    MassRoute.Clean -> CleanScreen(
                        onClose = pop,
                        onSettings = { push(MassRoute.Settings) },
                        onExample = { push(MassRoute.CleanTest) },
                    )

                    MassRoute.CleanTest -> CleanTestScreen(
                        onBack = pop,
                    )

                    // TODO(Phase 3): CoachHistoryScreen
                    MassRoute.CoachHistory -> HistoryScreen(
                        onBack = pop,
                        onCleanReady = { push(MassRoute.Clean) },
                    )
                }
            }
        }
    }
}

private fun decodePracticeMode(token: String): PracticeMode = when {
    token.startsWith("topic:") -> PracticeMode.SingleTopic(token.removePrefix("topic:"))
    token.startsWith("code:") -> PracticeMode.FromCode(token.removePrefix("code:"))
    else -> PracticeMode.DailySession
}
