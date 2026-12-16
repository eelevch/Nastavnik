package app.nastavnik.ui.learn

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.ai.Prompts
import app.nastavnik.app
import app.nastavnik.data.LearnerGoal
import app.nastavnik.learn.Curriculum
import app.nastavnik.learn.Mastery
import app.nastavnik.learn.ProgramMode
import app.nastavnik.learn.TopicState
import app.nastavnik.learn.TopicStatus
import app.nastavnik.program.ProgramCatalog
import app.nastavnik.program.SchoolSubject
import app.nastavnik.ui.Brand
import app.nastavnik.ui.mass.MassButton
import app.nastavnik.ui.mass.MassButtonKind
import app.nastavnik.ui.mass.MassButtonSize
import app.nastavnik.ui.mass.MassCard
import app.nastavnik.ui.mass.MassColors
import app.nastavnik.ui.mass.MassIconButton
import app.nastavnik.ui.mass.MassMascot
import app.nastavnik.ui.mass.MassSectionHeader
import app.nastavnik.ui.mass.MassSheet
import app.nastavnik.ui.mass.TextbookCover
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class SetupStep { PROFILE, DIAGNOSTIC, RESULT }

/**
 * Быстрый 1-шаговый старт массовой редакции:
 * выбор класса или уровня обучения (1–11 классы, Вуз, Для себя) сразу открывает главный экран с Наставником.
 * Мини-проверка знаний по математике запускается отдельно из Настроек (`startDiagnosticDirectly = true`).
 */
@Composable
fun ProfileSetupScreen(
    startDiagnosticDirectly: Boolean = false,
    onPracticeTopic: ((String) -> Unit)? = null,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()
    val mc = MassColors.current

    val savedGrade = remember { host.settings.learnerGrade() }
    val savedGoal = remember { host.settings.learnerGoal() }

    var grade by remember { mutableIntStateOf(savedGrade) }
    var goal by remember { mutableStateOf(savedGoal) }
    var step by remember { mutableStateOf(if (startDiagnosticDirectly) SetupStep.DIAGNOSTIC else SetupStep.PROFILE) }
    var diagnosticResults by remember { mutableStateOf<List<TopicState>>(emptyList()) }

    BackHandler(enabled = step != SetupStep.PROFILE) {
        when (step) {
            SetupStep.DIAGNOSTIC -> onDone()
            SetupStep.RESULT -> onDone()
            SetupStep.PROFILE -> Unit
        }
    }

    fun saveProfile(markDone: Boolean) {
        val g = Prompts.effectiveMassGrade(grade)
        host.settings.setLearnerGrade(g)
        host.settings.setLearnerGoal(goal)
        if (markDone) host.settings.setProfileDone(true)
        host.appScope.launch(Dispatchers.IO) {
            host.programs.ensureDefaultsForGrade(g, experimentalAll = false)
        }
    }

    if (step == SetupStep.DIAGNOSTIC) {
        PracticeScreen(
            mode = PracticeMode.DiagnosticRun(
                grade = Prompts.effectiveMassGrade(grade),
                onFinished = { states ->
                    diagnosticResults = states
                    scope.launch {
                        host.learning.applyDiagnostic(states)
                        saveProfile(markDone = true)
                        step = SetupStep.RESULT
                    }
                },
            ),
            onBack = onDone,
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(mc.bg)
            .statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (step == SetupStep.PROFILE) {
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    MassMascot(
                        sizeDp = 82.dp,
                        mascotColorId = host.settings.mascotColor(),
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "В каком ты классе?",
                        style = MaterialTheme.typography.headlineMedium,
                        color = mc.ink,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Подстрою объяснения и учебники ФПУ под твою программу — изменить можно в любой момент.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = mc.inkSoft,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    (fadeIn(tween(190)) + slideInHorizontally(tween(200)) { it / 12 })
                        .togetherWith(fadeOut(tween(130)) + slideOutHorizontally(tween(150)) { -it / 12 })
                },
                label = "profileWizard",
            ) { currentStep ->
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    when (currentStep) {
                        SetupStep.PROFILE -> {
                            fun pickGrade(g: Int) {
                                grade = g
                                goal = when (g) {
                                    9 -> LearnerGoal.OGE
                                    10, 11 -> LearnerGoal.EGE
                                    12 -> LearnerGoal.UNI
                                    else -> LearnerGoal.NONE
                                }
                                host.settings.setLearnerGrade(g)
                                host.settings.setLearnerGoal(goal)
                                host.settings.setProfileDone(true)
                                host.appScope.launch(Dispatchers.IO) {
                                    host.programs.ensureDefaultsForGrade(g, experimentalAll = false)
                                }
                                onDone()
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                // Симметричная сетка 3×4: 1–11 классы + Вуз (12)
                                (1..12).toList().chunked(4).forEach { rowGrades ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        rowGrades.forEach { g ->
                                            val sel = grade == g
                                            val interaction = remember { MutableInteractionSource() }
                                            val shape = RoundedCornerShape(10.dp)
                                            val titleText = if (g == 12) "Вуз" else g.toString()
                                            val subText = if (g == 12) "студент" else "класс"
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 64.dp)
                                                    .clip(shape)
                                                    .background(if (sel) mc.accentSoft else mc.surface)
                                                    .border(1.dp, if (sel) mc.accent else mc.line, shape)
                                                    .selectable(
                                                        selected = sel,
                                                        interactionSource = interaction,
                                                        indication = ripple(),
                                                        role = Role.RadioButton,
                                                        onClick = { pickGrade(g) },
                                                    )
                                                    .padding(vertical = 12.dp, horizontal = 6.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center,
                                            ) {
                                                Text(
                                                    text = titleText,
                                                    style = MaterialTheme.typography.titleLarge,
                                                    color = if (sel) mc.accentText else mc.ink,
                                                )
                                                Text(
                                                    text = subText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (sel) mc.accentText else mc.inkSoft,
                                                )
                                            }
                                        }
                                    }
                                }

                                MassButton(
                                    text = "Для себя (самообразование)",
                                    onClick = { pickGrade(13) },
                                    modifier = Modifier.fillMaxWidth(),
                                    kind = if (grade == 13) MassButtonKind.Secondary else MassButtonKind.Outline,
                                    size = MassButtonSize.Large,
                                )
                            }
                        }

                        SetupStep.RESULT -> {
                            val now = System.currentTimeMillis()
                            val mastered = diagnosticResults.count { Mastery.status(it, now) == TopicStatus.MASTERED }
                            val learning = diagnosticResults.count { Mastery.status(it, now) == TopicStatus.LEARNING }
                            val gaps = diagnosticResults
                                .filter { Mastery.status(it, now) == TopicStatus.GAP }
                                .sortedBy { it.p }
                            val avgP = if (diagnosticResults.isEmpty()) 0f
                            else diagnosticResults.map { it.p }.average().toFloat()
                            val pct = (avgP * 100).roundToInt()

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                Text(
                                    text = "Итог мини-проверки",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = mc.ink,
                                )
                                ProgressRing(
                                    progress = avgP,
                                    size = 132.dp,
                                    stroke = 10.dp,
                                    color = if (avgP >= 0.7f) mc.success else mc.accent,
                                    track = mc.line,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("$pct%", style = MaterialTheme.typography.titleLarge, color = mc.ink)
                                        Text("база", style = MaterialTheme.typography.labelSmall, color = mc.inkSoft)
                                    }
                                }

                                MassCard(contentPadding = PaddingValues(16.dp)) {
                                    MasteryBar(mastered = mastered, learning = learning, gaps = gaps.size, unknown = 0)
                                }

                                if (gaps.isNotEmpty()) {
                                    MassSectionHeader(title = "Что стоит повторить")
                                    LazyRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        contentPadding = PaddingValues(end = 4.dp),
                                    ) {
                                        items(gaps.take(5), key = { it.topicId }) { st ->
                                            val title = Curriculum.get(st.topicId)?.title ?: st.topicId
                                            TopicFocusCard(
                                                title = title,
                                                status = TopicStatus.GAP,
                                                detail = "Начнём с этой темы",
                                                onClick = {
                                                    saveProfile(markDone = true)
                                                    if (onPracticeTopic != null) {
                                                        onPracticeTopic(st.topicId)
                                                    } else {
                                                        onDone()
                                                    }
                                                },
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "Отличная база — пробелов на старте не нашли.",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = mc.inkSoft,
                                        textAlign = TextAlign.Center,
                                    )
                                }

                                MassButton(
                                    text = "Продолжить",
                                    onClick = {
                                        saveProfile(markDone = true)
                                        onDone()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    kind = MassButtonKind.Primary,
                                )
                            }
                        }

                        SetupStep.DIAGNOSTIC -> Unit
                    }
                }
            }
            Spacer(Modifier.navigationBarsPadding().height(8.dp))
        }
    }
}

/** Компактный чип выбора (используется в SettingsScreen Сириуса для редактирования профиля). */
@Composable
internal fun SelectChip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = if (selected) Brand.Accent else Brand.Glass
    val fg = if (selected) Brand.OnAccent else MaterialTheme.colorScheme.onSurface
    val borderColor = if (selected) Brand.Accent else Brand.Line
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
    }
}
