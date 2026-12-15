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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
import app.nastavnik.ui.MascotIcon
import app.nastavnik.ui.mass.ChunkyButton
import app.nastavnik.ui.mass.ChunkyCard
import app.nastavnik.ui.mass.ChunkyStyle
import app.nastavnik.ui.mass.MassColors
import app.nastavnik.ui.mass.MassIconButton
import app.nastavnik.ui.mass.TextbookCover
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class SetupStep { PROFILE, SHELF, DIAGNOSTIC, RESULT }

/**
 * Быстрый 2-шаговый старт массовой редакции:
 * 1) «В каком ты классе?» (1–11 классы + Студент + Для себя) — сразу переходит к полке;
 * 2) «Вот твоя книжная полка» — превью учебников с обложками, можно сменить любой или выбрать «Свою программу» → «Готово».
 * При `startDiagnosticDirectly = true` запускает 3-минутную мини-проверку и показывает карту результатов.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
        host.programs.ensureDefaultsForGrade(g, experimentalAll = experimentalAll)
        if (markDone) host.settings.setProfileDone(true)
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
                .widthIn(max = 820.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (step != SetupStep.RESULT) {
                // Верхняя полоса с 2 шагами
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (step == SetupStep.SHELF) {
                        MassIconButton(R.drawable.ic_arrow_back, "Назад", size = 40.dp) {
                            step = SetupStep.PROFILE
                        }
                    } else {
                        Spacer(Modifier.size(40.dp))
                    }
                    Row(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        val idx = if (step == SetupStep.PROFILE) 0 else 1
                        for (i in 0..1) {
                            Box(
                                Modifier
                                    .width(if (i == idx) 48.dp else 24.dp)
                                    .height(8.dp)
                                    .clip(CircleShape)
                                    .background(if (i <= idx) mc.green else mc.border),
                            )
                        }
                    }
                    Spacer(Modifier.size(40.dp))
                }

                // Маскот + речевое облако
                val bubbleText = when (step) {
                    SetupStep.PROFILE -> "Привет! В каком ты классе? Подберу твои учебники на полку."
                    SetupStep.SHELF -> if (experimentalAll) {
                        "Включил режим своей программы — добавляй фото конспектов и PDF прямо на странице предмета."
                    } else {
                        "Вот твоя книжная полка! Нажми на любой учебник, если у тебя другой автор."
                    }
                    else -> ""
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MascotIcon(sizeDp = 56.dp)
                    ChunkyCard(
                        modifier = Modifier.weight(1f),
                        cornerRadius = 18.dp,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Text(
                            text = bubbleText,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = mc.ink,
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    (fadeIn(tween(200)) + slideInHorizontally(tween(220)) { it / 10 })
                        .togetherWith(fadeOut(tween(140)) + slideOutHorizontally(tween(160)) { -it / 10 })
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
                                host.programs.ensureDefaultsForGrade(g, experimentalAll = false)
                                scope.launch {
                                    delay(120)
                                    step = SetupStep.SHELF
                                }
                            }

                            // 1–11 классы (4 в ряд) + широкие кнопки Студент / Для себя
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                (1..11).toList().chunked(4).forEach { rowGrades ->
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        rowGrades.forEach { g ->
                                            val sel = grade == g
                                            ChunkyCard(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .semantics { selected = sel },
                                                onClick = { pickGrade(g) },
                                                backgroundColor = if (sel) mc.green else mc.surface,
                                                borderColor = if (sel) mc.greenEdge else mc.border,
                                                edgeColor = if (sel) mc.greenEdge else mc.borderEdge,
                                                cornerRadius = 16.dp,
                                                contentPadding = PaddingValues(vertical = 14.dp, horizontal = 6.dp),
                                            ) {
                                                Column(
                                                    Modifier.fillMaxWidth(),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                                ) {
                                                    Text(
                                                        text = g.toString(),
                                                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black),
                                                        color = if (sel) Color.White else mc.ink,
                                                    )
                                                    Text(
                                                        text = "класс",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = if (sel) Color.White.copy(alpha = 0.88f) else mc.inkSoft,
                                                    )
                                                }
                                            }
                                        }
                                        repeat(4 - rowGrades.size) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }

                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    listOf(12 to "Студент", 13 to "Для себя").forEach { (g, label) ->
                                        val sel = grade == g
                                        ChunkyButton(
                                            text = label,
                                            onClick = { pickGrade(g) },
                                            modifier = Modifier.weight(1f),
                                            style = if (sel) ChunkyStyle.Filled else ChunkyStyle.Outline,
                                            color = if (sel) mc.blue else mc.border,
                                            textColor = if (sel) Color.White else mc.ink,
                                            minHeight = 52.dp,
                                        )
                                    }
                                }
                            }
                        }

                        SetupStep.SHELF -> {
                            val effGrade = Prompts.effectiveMassGrade(grade)
                            val shelf = remember(progState, effGrade) { host.programs.shelfSubjects(effGrade) }

                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val cols = if (maxWidth >= 600.dp) 5 else 3
                                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    shelf.chunked(cols).forEach { rowSubjs ->
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            rowSubjs.forEach { subj ->
                                                val prog = host.programs.programFor(subj, effGrade)
                                                val book = host.programs.resolvedTextbook(subj, effGrade)
                                                val isExp = experimentalAll || prog.mode == ProgramMode.EXPERIMENTAL
                                                Column(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable { editingSubject = subj },
                                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    TextbookCover(
                                                        subject = subj,
                                                        book = book,
                                                        grade = effGrade,
                                                        experimental = isExp,
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
                                                    Text(
                                                        text = subj.shortTitle,
                                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                                        color = mc.ink,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = if (isExp) "Своя" else book?.firstAuthorSurname.orEmpty(),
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
                                Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                Text(
                                    "Вот твоя карта",
                                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                                    color = mc.ink,
                                )
                                ProgressRing(
                                    progress = avgP,
                                    size = 136.dp,
                                    stroke = 11.dp,
                                    color = if (avgP >= 0.7f) mc.green else mc.blue,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("$pct%", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black), color = mc.ink)
                                        Text("база", style = MaterialTheme.typography.labelSmall, color = mc.inkSoft)
                                    }
                                }

                                ChunkyCard(contentPadding = PaddingValues(18.dp)) {
                                    MasteryBar(mastered = mastered, learning = learning, gaps = gaps.size, unknown = 0)
                                }

                                if (gaps.isNotEmpty()) {
                                    SectionHeader("С чего начнём")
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
                                                detail = "Начнём с неё",
                                                onClick = {},
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        "Отличная база! Пробелов на старте не нашли.",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = mc.inkSoft,
                                        textAlign = TextAlign.Center,
                                    )
                                }

                                ChunkyButton(
                                    text = "Начать заниматься",
                                    onClick = {
                                        saveProfile(markDone = true)
                                        onDone()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = mc.green,
                                    edgeColor = mc.greenEdge,
                                    icon = R.drawable.ic_arrow,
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
                    .background(mc.surface)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 820.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChunkyButton(
                        text = "Готово — открыть полку",
                        onClick = {
                            saveProfile(markDone = true)
                            onDone()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        color = mc.green,
                        edgeColor = mc.greenEdge,
                        icon = R.drawable.ic_check,
                    )
                    Text(
                        text = if (experimentalAll) "Вернуть обычные учебники ФПУ" else "У меня своя / экспериментальная программа",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = mc.blue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                experimentalAll = !experimentalAll
                                host.programs.ensureDefaultsForGrade(effGrade, experimentalAll = experimentalAll)
                            }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }

    // Быстрая смена учебника прямо на шаге полки онбординга
    editingSubject?.let { subj ->
        val effGrade = Prompts.effectiveMassGrade(grade)
        val options = remember(subj, effGrade) {
            ProgramCatalog.forGradeAndSubject(effGrade, subj).filterNot { it.adaptive }.take(12)
        }
        val currentId = host.programs.programFor(subj, effGrade).catalogBookId
        ModalBottomSheet(
            onDismissRequest = { editingSubject = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = mc.bg,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Учебник · ${subj.title}",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = mc.ink,
                )
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    options.forEach { book ->
                        val sel = book.id == currentId
                        val shape = RoundedCornerShape(14.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(if (sel) mc.greenSoft else mc.surface)
                                .border(2.dp, if (sel) mc.green else mc.border, shape)
                                .clickable {
                                    experimentalAll = false
                                    host.programs.selectTextbook(subj, book.id)
                                    editingSubject = null
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TextbookCover(
                                subject = subj,
                                book = book,
                                grade = effGrade,
                                compact = true,
                                useUserCover = false,
                                modifier = Modifier.width(42.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    book.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = mc.ink,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    book.authors,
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
                                    tint = mc.greenEdge,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

/** Компактный чип выбора (используется в SettingsScreen для редактирования профиля). */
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
