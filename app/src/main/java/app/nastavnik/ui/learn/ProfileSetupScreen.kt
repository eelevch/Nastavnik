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
import app.nastavnik.ui.mass.MassSectionHeader
import app.nastavnik.ui.mass.MassSheet
import app.nastavnik.ui.mass.TextbookCover
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class SetupStep { PROFILE, SHELF, DIAGNOSTIC, RESULT }

/**
 * Быстрый 2-шаговый старт массовой редакции («Тихая полка»):
 * 1) Выбор класса (1–11 + Студент + Для себя);
 * 2) Книжная полка с готовыми обложками ФПУ и возможностью заменить любой учебник.
 * Диагностика запускается отдельно из Настроек (`startDiagnosticDirectly = true`).
 */
@Composable
fun ProfileSetupScreen(
    startDiagnosticDirectly: Boolean = false,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()
    val mc = MassColors.current

    val savedGrade = remember { host.settings.learnerGrade() }
    val savedGoal = remember { host.settings.learnerGoal() }
    val progState by host.programs.flow.collectAsStateWithLifecycle()

    var grade by remember { mutableIntStateOf(savedGrade) }
    var goal by remember { mutableStateOf(savedGoal) }
    var experimentalAll by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf(if (startDiagnosticDirectly) SetupStep.DIAGNOSTIC else SetupStep.PROFILE) }
    var diagnosticResults by remember { mutableStateOf<List<TopicState>>(emptyList()) }
    var editingSubject by remember { mutableStateOf<SchoolSubject?>(null) }

    BackHandler(enabled = step != SetupStep.PROFILE) {
        when (step) {
            SetupStep.SHELF -> step = SetupStep.PROFILE
            SetupStep.DIAGNOSTIC -> if (startDiagnosticDirectly) onDone() else step = SetupStep.SHELF
            SetupStep.RESULT -> onDone()
            SetupStep.PROFILE -> Unit
        }
    }

    fun saveProfile(markDone: Boolean) {
        val g = Prompts.effectiveMassGrade(grade)
        host.settings.setLearnerGrade(g)
        host.settings.setLearnerGoal(goal)
        if (markDone) host.settings.setProfileDone(true)
        scope.launch(Dispatchers.IO) {
            host.programs.ensureDefaultsForGrade(g, experimentalAll = experimentalAll)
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
            onBack = {
                if (startDiagnosticDirectly) onDone() else step = SetupStep.SHELF
            },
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
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (step != SetupStep.RESULT) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (step == SetupStep.SHELF) {
                        MassIconButton(
                            icon = R.drawable.ic_arrow_back,
                            contentDescription = "Назад",
                            onClick = { step = SetupStep.PROFILE },
                        )
                    } else {
                        Spacer(Modifier.size(48.dp))
                    }
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        val idx = if (step == SetupStep.PROFILE) 0 else 1
                        for (i in 0..1) {
                            Box(
                                Modifier
                                    .width(if (i == idx) 40.dp else 20.dp)
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(if (i <= idx) mc.accent else mc.lineStrong),
                            )
                        }
                    }
                    Spacer(Modifier.size(48.dp))
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (step == SetupStep.PROFILE) "В каком ты классе?" else "Твоя книжная полка",
                        style = MaterialTheme.typography.displaySmall,
                        color = mc.ink,
                    )
                    Text(
                        text = when (step) {
                            SetupStep.PROFILE -> "Подберу учебники из Федерального перечня, чтобы разбирать задания строго по твоей программе."
                            SetupStep.SHELF -> if (experimentalAll) {
                                "Включён режим своей программы — фото конспектов и PDF можно добавлять на странице любого предмета."
                            } else {
                                "Нажми на обложку, если в школе занимаетесь по другому автору."
                            }
                            else -> ""
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = mc.inkSoft,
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
                                experimentalAll = false
                                host.settings.setLearnerGrade(g)
                                host.settings.setLearnerGoal(goal)
                                scope.launch {
                                    kotlinx.coroutines.withContext(Dispatchers.IO) {
                                        host.programs.ensureDefaultsForGrade(g, experimentalAll = false)
                                    }
                                    delay(80)
                                    step = SetupStep.SHELF
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                (1..11).toList().chunked(4).forEach { rowGrades ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        rowGrades.forEach { g ->
                                            val sel = grade == g
                                            val interaction = remember { MutableInteractionSource() }
                                            val shape = RoundedCornerShape(14.dp)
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
                                                    text = g.toString(),
                                                    style = MaterialTheme.typography.titleLarge,
                                                    color = if (sel) mc.accentText else mc.ink,
                                                )
                                                Text(
                                                    text = "класс",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (sel) mc.accentText else mc.inkSoft,
                                                )
                                            }
                                        }
                                        repeat(4 - rowGrades.size) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    listOf(12 to "Студент", 13 to "Для себя").forEach { (g, label) ->
                                        val sel = grade == g
                                        MassButton(
                                            text = label,
                                            onClick = { pickGrade(g) },
                                            modifier = Modifier.weight(1f),
                                            kind = if (sel) MassButtonKind.Secondary else MassButtonKind.Outline,
                                            size = MassButtonSize.Large,
                                        )
                                    }
                                }
                            }
                        }

                        SetupStep.SHELF -> {
                            val effGrade = Prompts.effectiveMassGrade(grade)
                            val shelf = remember(progState, effGrade) { host.programs.shelfSubjects(effGrade) }
                            val shelfModels = remember(progState, effGrade, shelf) {
                                shelf.associateWith { s ->
                                    host.programs.programFor(s, effGrade) to host.programs.resolvedTextbook(s, effGrade)
                                }
                            }

                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val isWide = maxWidth >= 600.dp
                                val minTile = if (isWide) 132.dp else 104.dp
                                val cols = ((maxWidth + 12.dp) / (minTile + 12.dp)).toInt().coerceIn(3, if (isWide) 5 else 4)
                                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    shelf.chunked(cols).forEach { rowSubjs ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            rowSubjs.forEach { subj ->
                                                val (prog, book) = shelfModels[subj]
                                                    ?: (host.programs.programFor(subj, effGrade) to host.programs.resolvedTextbook(subj, effGrade))
                                                val isExp = experimentalAll || prog.mode == ProgramMode.EXPERIMENTAL
                                                val interaction = remember { MutableInteractionSource() }
                                                Column(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .clickable(
                                                            interactionSource = interaction,
                                                            indication = ripple(),
                                                            role = Role.Button,
                                                            onClick = { editingSubject = subj },
                                                        ),
                                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                                ) {
                                                    TextbookCover(
                                                        subject = subj,
                                                        book = book,
                                                        grade = effGrade,
                                                        experimental = isExp,
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
                                                    Text(
                                                        text = app.nastavnik.ui.mass.SubjectStyle.shelfTitle(subj),
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = mc.ink,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = if (isExp) "Своя программа" else book?.firstAuthorSurname.orEmpty(),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = mc.inkSoft,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            repeat(cols - rowSubjs.size) {
                                                Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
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
                                                onClick = {},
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
            if (step != SetupStep.SHELF) {
                Spacer(Modifier.navigationBarsPadding().height(8.dp))
            }
        }

        if (step == SetupStep.SHELF) {
            val effGrade = Prompts.effectiveMassGrade(grade)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(mc.surface),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HorizontalDivider(thickness = 1.dp, color = mc.line)
                Column(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MassButton(
                        text = "Готово — открыть полку",
                        onClick = {
                            saveProfile(markDone = true)
                            onDone()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        kind = MassButtonKind.Primary,
                        icon = R.drawable.ic_check,
                    )
                    MassButton(
                        text = if (experimentalAll) "Вернуть обычные учебники ФПУ" else "У меня своя программа (без ФПУ)",
                        onClick = {
                            experimentalAll = !experimentalAll
                            scope.launch(Dispatchers.IO) {
                                host.programs.ensureDefaultsForGrade(effGrade, experimentalAll = experimentalAll)
                            }
                        },
                        kind = MassButtonKind.Text,
                        size = MassButtonSize.Medium,
                    )
                }
            }
        }
    }

    editingSubject?.let { subj ->
        val effGrade = Prompts.effectiveMassGrade(grade)
        val options = remember(subj, effGrade) {
            ProgramCatalog.forGradeAndSubject(effGrade, subj).filterNot { it.adaptive }.take(15)
        }
        val currentId = host.programs.programFor(subj, effGrade).catalogBookId
        MassSheet(
            onDismiss = { editingSubject = null },
            title = "Учебник · ${subj.title}",
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(options, key = { it.id }) { book ->
                    val sel = book.id == currentId
                    val shape = RoundedCornerShape(14.dp)
                    val interaction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(if (sel) mc.accentSoft else mc.surface)
                            .border(1.dp, if (sel) mc.accent else mc.line, shape)
                            .selectable(
                                selected = sel,
                                interactionSource = interaction,
                                indication = ripple(),
                                role = Role.RadioButton,
                                onClick = {
                                    experimentalAll = false
                                    scope.launch(Dispatchers.IO) {
                                        host.programs.selectTextbook(subj, book.id)
                                    }
                                    editingSubject = null
                                },
                            )
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TextbookCover(
                            subject = subj,
                            book = book,
                            grade = effGrade,
                            compact = true,
                            useUserCover = false,
                            modifier = Modifier.width(44.dp),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = book.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = mc.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = book.authors,
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.inkSoft,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (sel) {
                            Icon(
                                painter = painterResource(R.drawable.ic_check),
                                contentDescription = null,
                                tint = mc.accentText,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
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
