package app.nastavnik.ui.learn

import android.content.Intent
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.ai.ChatRequest
import app.nastavnik.ai.ChatTurn
import app.nastavnik.ai.Role
import app.nastavnik.app
import app.nastavnik.learn.Curriculum
import app.nastavnik.learn.Diagnostic
import app.nastavnik.learn.Mastery
import app.nastavnik.learn.PlanReason
import app.nastavnik.learn.PlannedItem
import app.nastavnik.learn.SessionPlanner
import app.nastavnik.learn.TopicState
import app.nastavnik.learn.TopicStatus
import app.nastavnik.learn.TopicTheory
import app.nastavnik.math.Answer
import app.nastavnik.math.Diagnosis
import app.nastavnik.math.GeneratedTask
import app.nastavnik.math.Misconception
import app.nastavnik.math.TaskBank
import app.nastavnik.math.TaskDiagnoser
import app.nastavnik.ui.mass.MassButton
import app.nastavnik.ui.mass.MassButtonKind
import app.nastavnik.ui.mass.MassCard
import app.nastavnik.ui.mass.MassChip
import app.nastavnik.ui.mass.MassColors
import app.nastavnik.ui.mass.MassEmptyState
import app.nastavnik.ui.mass.MassErrorBox
import app.nastavnik.ui.mass.MassIconButton
import app.nastavnik.ui.mass.MassSectionHeader
import app.nastavnik.ui.mass.MassSkeleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.random.Random

/** Режим работы экрана практики. */
sealed interface PracticeMode {
    data object DailySession : PracticeMode
    data class SingleTopic(val topicId: String) : PracticeMode
    data class FromCode(val code: String) : PracticeMode
    data class DiagnosticRun(val grade: Int, val onFinished: (List<TopicState>) -> Unit) : PracticeMode
}

private data class SessionRecord(
    val topicId: String,
    val correct: Boolean,
    val misconception: Misconception?,
    val statusBefore: TopicStatus,
    val statusAfter: TopicStatus,
)

private sealed interface TaskVerdict {
    data object Correct : TaskVerdict
    data class TryAgain(val mc: Misconception?) : TaskVerdict
    data class MisconceptionFound(val mc: Misconception) : TaskVerdict
    data class Wrong(val gaveUp: Boolean) : TaskVerdict
}

/** Нижний ряд встроенной математической клавиатуры под тип ответа задачи. */
internal fun keypadLastRow(answer: Answer): List<String> = when (answer) {
    is Answer.Num, is Answer.Approx, is Answer.ExprAns -> listOf(",", "0", "C")
    is Answer.NumSet -> listOf(",", "0", ";", "∅")
    is Answer.Point -> listOf(",", "0", ";", "C")
}

/**
 * Экран решения задач в палитре «Тихая полка»:
 * - Верхняя панель: закрыть, сегментированный прогресс, счётчик «3/7» и кнопка «Поделиться»;
 * - Центр: спокойная бумага, крупное условие с настоящими дробями и чертёж/график;
 * - Низ: встроенная математическая клавиатура (без системной QWERTY) или выезжающий VerdictPanel с правом второй попытки.
 */
@Composable
fun PracticeScreen(
    mode: PracticeMode,
    onBack: () -> Unit,
    onOpenMap: () -> Unit = {},
    onPracticeTopic: (String) -> Unit = {},
    onOpenLab: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val host = context.app
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val mc = MassColors.current

    var loading by remember(mode) { mutableStateOf(true) }
    var loadError by remember(mode) { mutableStateOf<String?>(null) }

    var planned by remember(mode) { mutableStateOf<List<PlannedItem>>(emptyList()) }
    var index by remember(mode) { mutableIntStateOf(0) }
    var currentTask by remember(mode) { mutableStateOf<GeneratedTask?>(null) }
    var currentReason by remember(mode) { mutableStateOf<PlanReason?>(null) }
    var currentRecheckId by remember(mode) { mutableStateOf<Long?>(null) }

    var topicLevel by remember(mode) { mutableIntStateOf(1) }
    var topicStreak by remember(mode) { mutableIntStateOf(0) }
    var topicSeedCounter by remember(mode) { mutableLongStateOf(System.currentTimeMillis() xor 0x337L) }

    var diagnostic by remember(mode) { mutableStateOf<Diagnostic?>(null) }
    var diagDone by remember(mode) { mutableIntStateOf(0) }
    var diagTotal by remember(mode) { mutableIntStateOf(8) }

    var answerInput by remember { mutableStateOf("") }
    var unparsedError by remember { mutableStateOf<String?>(null) }
    var verdict by remember { mutableStateOf<TaskVerdict?>(null) }
    var attemptNo by remember { mutableIntStateOf(0) }
    var showHint by remember { mutableStateOf(false) }
    var showFullSteps by remember { mutableStateOf(false) }
    var showTheorySheet by remember { mutableStateOf(false) }
    var showGuidedSteps by remember { mutableStateOf(false) }
    var guidedStepCount by remember { mutableIntStateOf(1) }
    var usedGuidedSteps by remember { mutableStateOf(false) }
    var showScratchpad by remember { mutableStateOf(false) }
    var keypadOpenWithScratchpad by remember { mutableStateOf(false) }
    val scratchStrokes = remember { mutableStateListOf<List<Offset>>() }
    var taskStartedAt by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    val aiReady by host.settings.aiReady.collectAsStateWithLifecycle()
    var aiBusy by remember { mutableStateOf(false) }
    var aiExplanation by remember { mutableStateOf<String?>(null) }
    var aiError by remember { mutableStateOf<String?>(null) }

    val records = remember(mode) { mutableStateListOf<SessionRecord>() }
    var finished by remember(mode) { mutableStateOf(false) }
    var sessionReloadTick by remember { mutableIntStateOf(0) }

    fun resetTaskUi() {
        answerInput = ""
        unparsedError = null
        verdict = null
        attemptNo = 0
        showHint = false
        showFullSteps = false
        showTheorySheet = false
        showGuidedSteps = false
        guidedStepCount = 1
        usedGuidedSteps = false
        showScratchpad = false
        keypadOpenWithScratchpad = false
        scratchStrokes.clear()
        aiBusy = false
        aiExplanation = null
        aiError = null
        taskStartedAt = SystemClock.elapsedRealtime()
    }

    fun loadDiagnosticNext(diag: Diagnostic) {
        val (done, total) = diag.progress()
        diagDone = done
        diagTotal = total
        val nextItem = diag.next()
        if (nextItem == null) {
            val states = diag.resultStates(System.currentTimeMillis())
            (mode as? PracticeMode.DiagnosticRun)?.onFinished?.invoke(states)
        } else {
            currentTask = TaskBank.generate(nextItem.genId, nextItem.level, nextItem.seed)
            currentReason = null
            currentRecheckId = null
            resetTaskUi()
        }
    }

    fun loadPlannedIndex(list: List<PlannedItem>, idx: Int) {
        if (idx >= list.size) {
            finished = true
            return
        }
        val item = list[idx]
        index = idx
        currentTask = TaskBank.generate(item.genId, item.level, item.seed)
        currentReason = item.reason
        currentRecheckId = item.recheckAttemptId
        resetTaskUi()
    }

    LaunchedEffect(mode, sessionReloadTick) {
        loading = true
        loadError = null
        finished = false
        records.clear()
        try {
            when (mode) {
                is PracticeMode.DailySession -> {
                    val items = host.learning.planSession()
                    planned = items
                    if (items.isEmpty()) {
                        loadError = "Не удалось подобрать задачи для тренировки."
                    } else {
                        loadPlannedIndex(items, 0)
                    }
                }
                is PracticeMode.SingleTopic -> {
                    val topic = Curriculum.get(mode.topicId)
                    val genId = topic?.generators?.firstOrNull()
                    if (topic == null || genId == null) {
                        loadError = "Для этой темы пока нет тренажёра задач."
                    } else {
                        val st = host.learning.states()[topic.id]
                        topicLevel = Mastery.recommendedLevel(st, System.currentTimeMillis())
                        topicStreak = 0
                        val rng = Random(System.currentTimeMillis() xor topic.id.hashCode().toLong())
                        val items = (0 until 5).map {
                            PlannedItem(
                                genId = genId,
                                topicId = topic.id,
                                level = topicLevel,
                                seed = (rng.nextLong() and Long.MAX_VALUE).coerceAtLeast(1L),
                                reason = PlanReason.NEW,
                            )
                        }
                        planned = items
                        loadPlannedIndex(items, 0)
                    }
                }
                is PracticeMode.FromCode -> {
                    val task = TaskBank.fromCode(mode.code)
                    if (task == null) {
                        loadError = "Код задачи «${mode.code}» не распознан. Проверьте формат, например LIN_EQ-1-1A."
                    } else {
                        planned = listOf(PlannedItem(task.genId, task.topicId, task.level, task.seed, PlanReason.NEW))
                        index = 0
                        currentTask = task
                        currentReason = null
                        currentRecheckId = null
                        resetTaskUi()
                    }
                }
                is PracticeMode.DiagnosticRun -> {
                    val d = Diagnostic(grade = mode.grade, seed = (System.currentTimeMillis() xor 0xBEEFL))
                    diagnostic = d
                    loadDiagnosticNext(d)
                }
            }
        } finally {
            loading = false
        }
    }

    fun recordFirstAttempt(task: GeneratedTask, correct: Boolean, matchedMc: Misconception?, duration: Long) {
        if (mode is PracticeMode.SingleTopic) {
            topicStreak = if (correct) topicStreak + 1 else 0
            topicLevel = SessionPlanner.nextLevel(topicLevel, correct, topicStreak)
        }
        val source = if (mode is PracticeMode.DiagnosticRun) "diagnostic" else "practice"
        val attemptWeight = if (usedGuidedSteps) 0.45 else 1.0
        scope.launch {
            val now = System.currentTimeMillis()
            val before = Mastery.status(host.learning.states()[task.topicId], now)
            val afterState = host.learning.recordAttempt(
                topicId = task.topicId,
                genId = task.genId,
                level = task.level,
                seed = task.seed,
                correct = correct,
                misconception = matchedMc?.id,
                source = source,
                durationMs = duration,
                recheckAttemptId = currentRecheckId,
                weight = attemptWeight,
                now = now,
            )
            val after = Mastery.status(afterState, now)
            records += SessionRecord(task.topicId, correct, matchedMc, before, after)
        }
    }

    fun submitAnswer(gaveUp: Boolean) {
        val task = currentTask ?: return
        if (verdict != null) return
        val duration = (SystemClock.elapsedRealtime() - taskStartedAt).coerceAtLeast(0L)

        if (gaveUp) {
            unparsedError = null
            verdict = TaskVerdict.Wrong(gaveUp = true)
            showFullSteps = true
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            if (attemptNo == 0) {
                recordFirstAttempt(task, correct = false, matchedMc = null, duration = duration)
            }
            return
        }

        val result: Diagnosis = TaskDiagnoser.evaluate(task, answerInput)
        if (result is Diagnosis.Unparsed) {
            unparsedError = result.reason
            return
        }
        unparsedError = null

        val correct = result is Diagnosis.Correct
        val matchedMc = (result as? Diagnosis.MatchedMisconception)?.misconception
        val isDiagnostic = mode is PracticeMode.DiagnosticRun

        when {
            correct -> {
                verdict = TaskVerdict.Correct
                if (attemptNo == 0) {
                    recordFirstAttempt(task, correct = true, matchedMc = null, duration = duration)
                }
            }
            attemptNo == 0 && !isDiagnostic -> {
                verdict = TaskVerdict.TryAgain(matchedMc)
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                recordFirstAttempt(task, correct = false, matchedMc = matchedMc, duration = duration)
            }
            else -> {
                verdict = if (matchedMc != null) TaskVerdict.MisconceptionFound(matchedMc) else TaskVerdict.Wrong(gaveUp = false)
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                if (attemptNo == 0) {
                    recordFirstAttempt(task, correct = false, matchedMc = matchedMc, duration = duration)
                }
            }
        }
    }

    fun goNext() {
        val v = verdict ?: return
        when (mode) {
            is PracticeMode.DiagnosticRun -> {
                val d = diagnostic ?: return
                d.answer(correct = v is TaskVerdict.Correct)
                loadDiagnosticNext(d)
            }
            is PracticeMode.SingleTopic -> {
                val nextIdx = index + 1
                if (nextIdx >= planned.size) {
                    finished = true
                } else {
                    val prevItem = planned[nextIdx]
                    topicSeedCounter += 7919L
                    val adjusted = prevItem.copy(level = topicLevel, seed = (topicSeedCounter and Long.MAX_VALUE).coerceAtLeast(1L))
                    val updatedList = planned.toMutableList().apply { this[nextIdx] = adjusted }
                    planned = updatedList
                    loadPlannedIndex(updatedList, nextIdx)
                }
            }
            else -> loadPlannedIndex(planned, index + 1)
        }
    }

    fun askAiMore(task: GeneratedTask) {
        if (aiBusy) return
        aiBusy = true
        aiError = null
        scope.launch {
            try {
                val s = host.settings.load()
                val prompt = buildString {
                    appendLine("Задача: ${task.statement}")
                    if (answerInput.isNotBlank()) appendLine("Ответ ученика: $answerInput")
                    appendLine("Верный ответ: ${task.answer.canonicalText()}")
                    appendLine("Шаги решения:")
                    task.steps.forEachIndexed { i, st -> appendLine("${i + 1}. $st") }
                    appendLine("Коротко и дружелюбно объясни ученику, почему так и как избежать ошибки в будущем. Без LaTeX, обычный читаемый текст, до 100 слов.")
                }
                val req = ChatRequest(
                    modelId = s.model,
                    system = "Ты — добрый и понятный школьный наставник по математике. Объясняй коротко и по сути на русском языке.",
                    turns = listOf(ChatTurn(Role.USER, prompt)),
                    maxTokens = 600,
                    fast = true,
                )
                val comp = withContext(Dispatchers.IO) {
                    host.ai(s).complete(host.settings.apiKey(s.provider), req)
                }
                aiExplanation = comp.text.trim()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                aiError = "Не удалось получить объяснение. Проверь подключение к интернету или настройки ИИ."
            } finally {
                aiBusy = false
            }
        }
    }

    if (finished) {
        SessionSummaryScreen(
            records = records,
            onHome = onBack,
            onMap = onOpenMap,
            onPracticeTopic = onPracticeTopic,
            onAgain = { sessionReloadTick++ },
        )
        return
    }

    val totalSteps = (if (mode is PracticeMode.DiagnosticRun) diagTotal else planned.size).coerceAtLeast(1)
    val currentZeroBased = if (mode is PracticeMode.DiagnosticRun) diagDone else index
    val currentStepNum = (currentZeroBased + 1).coerceAtMost(totalSteps)

    Column(
        Modifier
            .fillMaxSize()
            .background(mc.bg)
            .statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MassIconButton(
                icon = R.drawable.ic_close,
                contentDescription = "Закрыть",
                onClick = onBack,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (mode is PracticeMode.DiagnosticRun) {
                    Text(
                        "Мини-проверка",
                        style = MaterialTheme.typography.labelMedium,
                        color = mc.inkSoft,
                    )
                }
                SegmentedStepBar(
                    total = totalSteps,
                    currentIndex = currentZeroBased,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(
                "$currentStepNum/$totalSteps",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = mc.inkSoft,
            )
            val taskForShare = currentTask
            if (mode !is PracticeMode.DiagnosticRun && taskForShare != null) {
                MassIconButton(
                    icon = R.drawable.ic_share,
                    contentDescription = "Поделиться задачей",
                    onClick = {
                        val code = TaskBank.code(taskForShare)
                        val text = "Задача из «Наставника»:\n${taskForShare.statement}\n\nКод задачи: $code"
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Поделиться задачей"))
                    },
                )
            }
        }

        when {
            loading -> {
                Column(
                    Modifier
                        .weight(1f)
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MassSkeleton(height = 24.dp, cornerRadius = 8.dp)
                    MassSkeleton(height = 96.dp, cornerRadius = 12.dp)
                }
            }
            loadError != null -> {
                Column(
                    Modifier
                        .weight(1f)
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    MassErrorBox(
                        message = loadError!!,
                        onRetry = { sessionReloadTick++ },
                    )
                    MassButton(
                        text = "Вернуться",
                        modifier = Modifier.fillMaxWidth(),
                        kind = MassButtonKind.Outline,
                        onClick = onBack,
                    )
                }
            }
            currentTask == null -> {
                Column(
                    Modifier
                        .weight(1f)
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    MassEmptyState(
                        icon = R.drawable.ic_target,
                        title = "Задачи не выбраны",
                        body = "Попробуй перезапустить тренировку или выбрать другую тему.",
                        actionText = "Назад",
                        onAction = onBack,
                    )
                }
            }
            else -> {
                val task = currentTask!!
                val topicTitle = Curriculum.get(task.topicId)?.title ?: task.topicId
                val theoryCard = remember(task.topicId) { TopicTheory.get(task.topicId) }

                if (showTheorySheet && theoryCard != null) {
                    TheoryBottomSheet(
                        card = theoryCard,
                        onDismiss = { showTheorySheet = false },
                        onOpenLab = onOpenLab,
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "$topicTitle · ${levelLabel(task.level).lowercase()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.inkSoft,
                        )
                        if (currentReason == PlanReason.RECHECK) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(mc.warningSoft)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text("Повтор ошибки", style = MaterialTheme.typography.labelSmall, color = mc.warning)
                            }
                        }
                    }

                    if (mode !is PracticeMode.DiagnosticRun) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (theoryCard != null) {
                                MassChip(
                                    icon = R.drawable.ic_book,
                                    text = "Суть · 30 сек",
                                    selected = showTheorySheet,
                                    onClick = { showTheorySheet = true },
                                )
                            }
                            if (task.steps.isNotEmpty()) {
                                MassChip(
                                    icon = R.drawable.ic_bulb,
                                    text = "По шагам",
                                    selected = showGuidedSteps,
                                    onClick = {
                                        showGuidedSteps = !showGuidedSteps
                                        if (showGuidedSteps) usedGuidedSteps = true
                                    },
                                )
                            }
                            MassChip(
                                icon = R.drawable.ic_pen,
                                text = "Черновик",
                                selected = showScratchpad,
                                onClick = {
                                    showScratchpad = !showScratchpad
                                    if (showScratchpad) keypadOpenWithScratchpad = false
                                },
                            )
                        }
                    }

                    MathText(
                        text = task.statement,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Medium,
                        ),
                        color = mc.ink,
                    )

                    task.figure?.let { fig ->
                        FigureView(fig)
                    }

                    if (showGuidedSteps && mode !is PracticeMode.DiagnosticRun) {
                        val guidedHints = remember(task) {
                            if (task.steps.size > 1) task.steps.dropLast(1) else task.steps.take(1)
                        }
                        GuidedStepsCard(
                            hints = guidedHints,
                            shownCount = guidedStepCount.coerceAtMost(guidedHints.size.coerceAtLeast(1)),
                            onNextStep = {
                                usedGuidedSteps = true
                                guidedStepCount = (guidedStepCount + 1).coerceAtMost(guidedHints.size)
                            },
                        )
                    }

                    if (showScratchpad && mode !is PracticeMode.DiagnosticRun) {
                        ScratchpadCard(
                            strokes = scratchStrokes,
                            onAddStroke = { stroke -> if (stroke.size >= 2) scratchStrokes += stroke },
                            onUndo = { if (scratchStrokes.isNotEmpty()) scratchStrokes.removeAt(scratchStrokes.lastIndex) },
                            onClear = { scratchStrokes.clear() },
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                }

                if (verdict == null) {
                    val showKeypadGrid = !showScratchpad || keypadOpenWithScratchpad
                    BottomBar {
                        Box(
                            Modifier
                                .widthIn(max = 720.dp)
                                .fillMaxWidth()
                                .align(Alignment.CenterHorizontally)
                                .clickable(enabled = !showKeypadGrid) { keypadOpenWithScratchpad = true },
                        ) {
                            AnswerDisplay(
                                value = answerInput,
                                placeholder = if (showKeypadGrid) task.inputHint else "Нажми сюда, чтобы открыть клавиатуру и ввести ответ",
                                error = unparsedError,
                            )
                        }

                        if (showKeypadGrid) {
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 720.dp)
                                    .fillMaxWidth()
                                    .align(Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                MathKeypad(
                                    answer = task.answer,
                                    onKey = { key ->
                                        unparsedError = null
                                        answerInput = when (key) {
                                            "⌫" -> answerInput.dropLast(1)
                                            "C" -> ""
                                            ";" -> if (answerInput == "∅") "; " else "$answerInput; "
                                            "∅" -> "∅"
                                            else -> if (answerInput == "∅") key else answerInput + key
                                        }
                                    },
                                    onClear = {
                                        unparsedError = null
                                        answerInput = ""
                                    },
                                )

                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    MassButton(
                                        text = "Не знаю",
                                        modifier = Modifier.weight(1f),
                                        kind = MassButtonKind.Outline,
                                        onClick = { submitAnswer(gaveUp = true) },
                                    )
                                    MassButton(
                                        text = "Проверить",
                                        modifier = Modifier.weight(2f),
                                        enabled = answerInput.isNotBlank(),
                                        icon = R.drawable.ic_check,
                                        kind = MassButtonKind.Primary,
                                        onClick = { submitAnswer(gaveUp = false) },
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = verdict != null,
                    enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                    exit = fadeOut(),
                ) {
                    verdict?.let { v ->
                        VerdictPanel(
                            verdict = v,
                            attemptNo = attemptNo,
                            task = task,
                            showHint = showHint,
                            showFullSteps = showFullSteps,
                            onToggleHint = { showHint = true },
                            onToggleSteps = { showFullSteps = !showFullSteps },
                            onRetry = {
                                verdict = null
                                attemptNo = 1
                                showHint = false
                            },
                            onRevealSolution = {
                                val mcFound = (v as? TaskVerdict.TryAgain)?.mc
                                verdict = if (mcFound != null) TaskVerdict.MisconceptionFound(mcFound) else TaskVerdict.Wrong(gaveUp = false)
                                showFullSteps = true
                            },
                            aiReady = aiReady,
                            aiBusy = aiBusy,
                            aiExplanation = aiExplanation,
                            aiError = aiError,
                            onAskAi = { askAiMore(task) },
                            isLast = mode !is PracticeMode.DiagnosticRun && index + 1 >= planned.size,
                            onNext = { goNext() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnswerDisplay(
    value: String,
    placeholder: String,
    error: String?,
) {
    val mc = MassColors.current
    val shape = RoundedCornerShape(10.dp)
    val borderColor = if (error != null) mc.danger else mc.lineStrong
    val borderWidth = if (error != null) 1.5.dp else 1.dp

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(shape)
                .background(mc.bg)
                .border(borderWidth, borderColor, shape)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (value.isEmpty()) {
                Box(
                    Modifier
                        .width(2.dp)
                        .height(22.dp)
                        .clip(CircleShape)
                        .background(mc.accent),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = mc.inkMuted,
                    maxLines = 1,
                )
            } else {
                MathText(
                    text = value,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                    color = mc.ink,
                )
                Spacer(Modifier.width(3.dp))
                Box(
                    Modifier
                        .width(2.dp)
                        .height(24.dp)
                        .clip(CircleShape)
                        .background(mc.accent),
                )
            }
        }
        if (error != null) {
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = mc.danger,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MathKeypad(
    answer: Answer,
    onKey: (String) -> Unit,
    onClear: () -> Unit,
) {
    val mc = MassColors.current
    val haptics = LocalHapticFeedback.current
    val isExpr = answer is Answer.ExprAns
    val keyHeight = if (isExpr) 42.dp else 46.dp
    val rows = remember(answer) {
        buildList {
            if (isExpr) {
                add(listOf("x", "+", "·", "^", "(", ")"))
            }
            add(listOf("7", "8", "9", "⌫"))
            add(listOf("4", "5", "6", "/"))
            add(listOf("1", "2", "3", "−"))
            add(keypadLastRow(answer))
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                row.forEach { key ->
                    val weight = if (row.size == 3 && key == "0") 2f else 1f
                    val desc = keyContentDescription(key)
                    val shape = RoundedCornerShape(10.dp)
                    Box(
                        modifier = Modifier
                            .weight(weight)
                            .height(keyHeight)
                            .clip(shape)
                            .background(mc.surfaceAlt)
                            .border(1.dp, mc.line, shape)
                            .semantics { contentDescription = desc }
                            .combinedClickable(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onKey(key)
                                },
                                onLongClick = if (key == "⌫") {
                                    {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onClear()
                                    }
                                } else null,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (key == "⌫") {
                            Icon(
                                painter = painterResource(R.drawable.ic_backspace),
                                contentDescription = null,
                                tint = mc.ink,
                                modifier = Modifier.size(22.dp),
                            )
                        } else {
                            Text(
                                text = key,
                                style = MaterialTheme.typography.titleLarge,
                                color = mc.ink,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun keyContentDescription(key: String): String = when (key) {
    "⌫" -> "стереть"
    "/" -> "дробь"
    "−" -> "минус"
    "+" -> "плюс"
    "·" -> "умножить"
    "^" -> "степень"
    "(" -> "открыть скобку"
    ")" -> "закрыть скобку"
    "," -> "запятая"
    ";" -> "разделитель"
    "∅" -> "нет корней"
    "C" -> "очистить"
    else -> key
}

@Composable
private fun SegmentedStepBar(total: Int, currentIndex: Int, modifier: Modifier = Modifier) {
    val mc = MassColors.current
    Row(
        modifier = modifier.height(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until total) {
            val color = when {
                i < currentIndex -> mc.accent
                i == currentIndex -> mc.accent.copy(alpha = 0.55f)
                else -> mc.line
            }
            Box(
                Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

@Composable
private fun VerdictPanel(
    verdict: TaskVerdict,
    attemptNo: Int,
    task: GeneratedTask,
    showHint: Boolean,
    showFullSteps: Boolean,
    onToggleHint: () -> Unit,
    onToggleSteps: () -> Unit,
    onRetry: () -> Unit,
    onRevealSolution: () -> Unit,
    aiReady: Boolean,
    aiBusy: Boolean,
    aiExplanation: String?,
    aiError: String?,
    onAskAi: () -> Unit,
    isLast: Boolean,
    onNext: () -> Unit,
) {
    val mc = MassColors.current
    val badgeBg = when (verdict) {
        TaskVerdict.Correct -> mc.successSoft
        is TaskVerdict.TryAgain -> if (verdict.mc != null) mc.dangerSoft else mc.warningSoft
        is TaskVerdict.MisconceptionFound -> mc.dangerSoft
        is TaskVerdict.Wrong -> mc.warningSoft
    }
    val meaningColor = when (verdict) {
        TaskVerdict.Correct -> mc.success
        is TaskVerdict.TryAgain -> if (verdict.mc != null) mc.danger else mc.warning
        is TaskVerdict.MisconceptionFound -> mc.danger
        is TaskVerdict.Wrong -> mc.warning
    }
    val iconRes = when (verdict) {
        TaskVerdict.Correct -> R.drawable.ic_check
        else -> R.drawable.ic_bulb
    }
    val title = when (verdict) {
        TaskVerdict.Correct -> if (attemptNo == 1) "Верно со второй попытки" else "Верно!"
        is TaskVerdict.TryAgain -> verdict.mc?.title ?: "Пока неверно"
        is TaskVerdict.MisconceptionFound -> verdict.mc.title
        is TaskVerdict.Wrong -> if (verdict.gaveUp) "Разберём решение" else "Неверно"
    }
    val showFoundLabel = verdict is TaskVerdict.MisconceptionFound ||
        (verdict is TaskVerdict.TryAgain && verdict.mc != null)

    Column(
        modifier = Modifier
            .widthIn(max = 720.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
            .background(mc.surface)
            .border(1.dp, mc.line, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(badgeBg)
                .border(1.dp, meaningColor.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(mc.surface)
                    .border(1.dp, meaningColor.copy(alpha = 0.32f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(iconRes), contentDescription = null, tint = meaningColor, modifier = Modifier.size(16.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (showFoundLabel) {
                    Text("Нашли причину ошибки", style = MaterialTheme.typography.labelSmall, color = meaningColor)
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = meaningColor,
                )
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 300.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (verdict) {
                is TaskVerdict.TryAgain -> {
                    Text(
                        verdict.mc?.explanation ?: "Проверь знаки и порядок действий — ошибка где-то в вычислениях.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = mc.ink,
                    )
                    if (!showHint && task.steps.isNotEmpty()) {
                        MassButton(
                            text = "Подсказка",
                            modifier = Modifier.fillMaxWidth(),
                            kind = MassButtonKind.Outline,
                            icon = R.drawable.ic_bulb,
                            onClick = onToggleHint,
                        )
                    }
                    AnimatedVisibility(visible = showHint && task.steps.isNotEmpty()) {
                        MathText("Подсказка: ${task.steps.first()}", style = MaterialTheme.typography.bodyMedium, color = mc.ink)
                    }
                }
                else -> {
                    if (verdict is TaskVerdict.MisconceptionFound) {
                        Text(verdict.mc.explanation, style = MaterialTheme.typography.bodyMedium, color = mc.ink)
                    }
                    if (verdict !is TaskVerdict.Correct) {
                        MathText(
                            "Правильный ответ: ${task.answer.canonicalText()}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = mc.ink,
                        )
                    }

                    val showHintBtn = verdict is TaskVerdict.Wrong && !verdict.gaveUp && !showHint && !showFullSteps && task.steps.isNotEmpty()
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (showHintBtn) {
                            MassButton(
                                text = "Подсказка",
                                modifier = Modifier.weight(1f),
                                kind = MassButtonKind.Outline,
                                icon = R.drawable.ic_bulb,
                                onClick = onToggleHint,
                            )
                        }
                        MassButton(
                            text = when {
                                showFullSteps -> "Скрыть решение"
                                showHintBtn -> "Решение"
                                else -> "Показать решение"
                            },
                            modifier = Modifier.weight(1f),
                            kind = MassButtonKind.Outline,
                            onClick = onToggleSteps,
                        )
                    }

                    AnimatedVisibility(visible = showHint && !showFullSteps && task.steps.isNotEmpty()) {
                        MathText("Подсказка: ${task.steps.first()}", style = MaterialTheme.typography.bodyMedium, color = mc.ink)
                    }

                    AnimatedVisibility(visible = showFullSteps) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            HorizontalDivider(thickness = 1.dp, color = mc.line)
                            task.steps.forEachIndexed { idx, step ->
                                MathText("${idx + 1}. $step", style = MaterialTheme.typography.bodyMedium, color = mc.ink)
                            }
                        }
                    }

                    if (aiReady && verdict !is TaskVerdict.Correct) {
                        if (aiExplanation == null && !aiBusy) {
                            MassButton(
                                text = "Объяснить подробнее (ИИ)",
                                modifier = Modifier.fillMaxWidth(),
                                kind = MassButtonKind.Secondary,
                                icon = R.drawable.ic_sparkle,
                                onClick = onAskAi,
                            )
                        }
                        if (aiBusy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = mc.accent, trackColor = mc.accentSoft)
                        aiError?.let {
                            MassErrorBox(message = it, onRetry = onAskAi)
                        }
                        aiExplanation?.let { exp ->
                            MassCard(
                                backgroundColor = mc.surfaceAlt,
                                contentPadding = PaddingValues(14.dp),
                            ) {
                                Text("Объяснение наставника", style = MaterialTheme.typography.labelLarge, color = mc.accentText)
                                Text(exp, style = MaterialTheme.typography.bodyMedium, color = mc.ink)
                            }
                        }
                    }
                }
            }
        }

        if (verdict is TaskVerdict.TryAgain) {
            MassButton(
                text = "Исправить ответ",
                modifier = Modifier.fillMaxWidth(),
                kind = MassButtonKind.Primary,
                onClick = onRetry,
            )
            MassButton(
                text = "Показать ответ и решение",
                modifier = Modifier.fillMaxWidth(),
                kind = MassButtonKind.Outline,
                onClick = onRevealSolution,
            )
        } else {
            MassButton(
                text = if (isLast) "Завершить" else "Дальше",
                modifier = Modifier.fillMaxWidth(),
                icon = R.drawable.ic_arrow,
                kind = MassButtonKind.Primary,
                onClick = onNext,
            )
        }
    }
}

@Composable
private fun SessionSummaryScreen(
    records: List<SessionRecord>,
    onHome: () -> Unit,
    onMap: () -> Unit,
    onPracticeTopic: (String) -> Unit,
    onAgain: () -> Unit,
) {
    val mc = MassColors.current
    val total = records.size
    val ok = records.count { it.correct }
    val ratio = if (total > 0) ok.toFloat() / total else 0f
    val pct = (ratio * 100).roundToInt()
    val ringColor = when {
        ratio >= 0.75f -> mc.success
        ratio >= 0.4f -> mc.warning
        else -> mc.accent
    }
    val foundMistakes = records.mapNotNull { it.misconception }.groupingBy { it.title }.eachCount()
    val changedTopics = records.filter { it.statusBefore != it.statusAfter }
        .associateBy { it.topicId }
        .values
        .toList()
    val weakestErrorTopic = records
        .filter { !it.correct }
        .groupingBy { it.topicId }
        .eachCount()
        .entries
        .sortedByDescending { it.value }
        .mapNotNull { Curriculum.get(it.key) }
        .firstOrNull { it.generators.isNotEmpty() }

    Box(Modifier.fillMaxSize().background(mc.bg), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                "Тренировка завершена",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = mc.ink,
            )

            ProgressRing(
                progress = ratio,
                size = 140.dp,
                stroke = 10.dp,
                color = ringColor,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$pct%", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = ringColor)
                    Text("$ok из $total", style = MaterialTheme.typography.bodySmall, color = mc.inkSoft)
                }
            }

            Text(
                when {
                    total == 0 -> "Готово."
                    ok == total -> "Отличная работа — все задачи решены уверенно и без ошибок."
                    ok >= total / 2 -> "Хороший шаг вперёд. Ошибки автоматически вернутся на повтор через 1 день."
                    else -> "Нашли важные точки роста — теперь тренировка будет бить точно в цель."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = mc.inkSoft,
                textAlign = TextAlign.Center,
            )

            if (foundMistakes.isNotEmpty()) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MassSectionHeader(title = "Найденные ошибки")
                    MassCard(contentPadding = PaddingValues(16.dp)) {
                        foundMistakes.entries.sortedByDescending { it.value }.forEachIndexed { idx, (title, count) ->
                            if (idx > 0) HorizontalDivider(thickness = 1.dp, color = mc.line)
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(mc.dangerSoft),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(painterResource(R.drawable.ic_bulb), contentDescription = null, tint = mc.danger, modifier = Modifier.size(16.dp))
                                }
                                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = mc.ink)
                                Text("${count}×", style = MaterialTheme.typography.labelLarge, color = mc.danger)
                            }
                        }
                    }
                }
            }

            if (changedTopics.isNotEmpty()) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MassSectionHeader(title = "Карта знаний")
                    MassCard(contentPadding = PaddingValues(16.dp)) {
                        changedTopics.forEachIndexed { idx, rec ->
                            if (idx > 0) HorizontalDivider(thickness = 1.dp, color = mc.line)
                            val topicName = Curriculum.get(rec.topicId)?.title ?: rec.topicId
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(topicName, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = mc.ink)
                                Text(rec.statusBefore.shortLabel(), style = MaterialTheme.typography.labelSmall, color = topicStatusColor(rec.statusBefore))
                                Text("→", style = MaterialTheme.typography.labelSmall, color = mc.inkMuted)
                                Text(rec.statusAfter.shortLabel(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = topicStatusColor(rec.statusAfter))
                            }
                        }
                    }
                }
            }

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MassButton(
                    text = "Готово",
                    modifier = Modifier.fillMaxWidth(),
                    kind = MassButtonKind.Primary,
                    onClick = onHome,
                )
                if (weakestErrorTopic != null) {
                    MassButton(
                        text = "Закрепить: ${weakestErrorTopic.title}",
                        modifier = Modifier.fillMaxWidth(),
                        kind = MassButtonKind.Secondary,
                        icon = R.drawable.ic_target,
                        onClick = { onPracticeTopic(weakestErrorTopic.id) },
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MassButton(
                        text = "Карта знаний",
                        modifier = Modifier.weight(1f),
                        kind = MassButtonKind.Outline,
                        icon = R.drawable.ic_chart,
                        onClick = onMap,
                    )
                    MassButton(
                        text = "Ещё раз",
                        modifier = Modifier.weight(1f),
                        kind = MassButtonKind.Outline,
                        icon = R.drawable.ic_refresh,
                        onClick = onAgain,
                    )
                }
            }
        }
    }
}

private fun levelLabel(level: Int): String = when (level) {
    1 -> "Базовый"
    2 -> "Средний"
    else -> "Повышенный"
}

@Composable
private fun GuidedStepsCard(
    hints: List<String>,
    shownCount: Int,
    onNextStep: () -> Unit,
) {
    val mc = MassColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(mc.warningSoft)
            .border(1.dp, mc.warning.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "Ведение по шагам без спойлера ответа",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = mc.warning,
            )
            Text(
                "$shownCount/${hints.size}",
                style = MaterialTheme.typography.labelSmall,
                color = mc.warning,
            )
        }
        hints.take(shownCount).forEachIndexed { i, stepText ->
            MathText("Шаг ${i + 1}. $stepText", style = MaterialTheme.typography.bodyMedium, color = mc.ink)
        }
        if (shownCount < hints.size) {
            MassButton(
                text = "Следующий шаг (${shownCount + 1}/${hints.size})",
                modifier = Modifier.fillMaxWidth(),
                kind = MassButtonKind.Outline,
                icon = R.drawable.ic_arrow,
                onClick = onNextStep,
            )
        } else {
            Text(
                "Финальное вычисление сделай сам и введи ответ ниже.",
                style = MaterialTheme.typography.bodySmall,
                color = mc.inkSoft,
            )
        }
    }
}

@Composable
private fun ScratchpadCard(
    strokes: List<List<Offset>>,
    onAddStroke: (List<Offset>) -> Unit,
    onUndo: () -> Unit,
    onClear: () -> Unit,
) {
    val mc = MassColors.current
    var activePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    val inkColor = mc.accent
    val gridColor = mc.line
    val bgColor = mc.bg

    MassCard(contentPadding = PaddingValues(12.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Черновик · пиши пальцем",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = mc.inkSoft,
                maxLines = 1,
            )
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = strokes.isNotEmpty(), onClick = onUndo)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Назад",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (strokes.isNotEmpty()) mc.accentText else mc.inkMuted.copy(alpha = 0.45f),
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = strokes.isNotEmpty(), onClick = onClear)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Очистить",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (strokes.isNotEmpty()) mc.danger else mc.inkMuted.copy(alpha = 0.45f),
                    maxLines = 1,
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(bgColor)
                .border(1.dp, gridColor, RoundedCornerShape(12.dp))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val pts = ArrayList<Offset>()
                        pts += down.position
                        activePoints = pts.toList()
                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change != null && change.pressed) {
                                change.consume()
                                val pos = Offset(
                                    change.position.x.coerceIn(0f, size.width.toFloat()),
                                    change.position.y.coerceIn(0f, size.height.toFloat()),
                                )
                                pts += pos
                                activePoints = pts.toList()
                            }
                        } while (event.changes.any { it.pressed })
                        if (pts.size == 1) {
                            pts += Offset(pts[0].x + 1f, pts[0].y + 1f)
                        }
                        onAddStroke(pts)
                        activePoints = emptyList()
                    }
                },
        ) {
            val step = 22.dp.toPx()
            var gx = step
            while (gx < size.width) {
                drawLine(gridColor, Offset(gx, 0f), Offset(gx, size.height), 1f)
                gx += step
            }
            var gy = step
            while (gy < size.height) {
                drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), 1f)
                gy += step
            }

            fun drawPoly(pts: List<Offset>) {
                if (pts.size < 2) return
                val path = Path().apply {
                    moveTo(pts.first().x, pts.first().y)
                    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                }
                drawPath(
                    path = path,
                    color = inkColor,
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            strokes.forEach(::drawPoly)
            drawPoly(activePoints)
        }
    }
}
