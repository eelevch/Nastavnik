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
import app.nastavnik.ui.Brand
import app.nastavnik.ui.InkButton
import app.nastavnik.ui.RoundIconButton
import app.nastavnik.ui.SoftButton
import app.nastavnik.ui.glass
import app.nastavnik.ui.paperBackdrop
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
    is Answer.Num, is Answer.Approx -> listOf(",", "0", "C")
    is Answer.NumSet -> listOf(",", "0", ";", "∅")
    is Answer.Point, is Answer.ExprAns -> listOf(",", "0", ";", "C")
}

/**
 * Экран решения задач:
 * - Верхняя панель: закрыть, сегментированный прогресс, счётчик «3/7» и кнопка «Поделиться»;
 * - Центр: чистый воздух, крупное условие с настоящими дробями и чертёж/график;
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
                    system = "Ты — добрый и понятный наставник по математике. Объясняй коротко и по сути на русском языке.",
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
            } catch (e: Exception) {
                aiError = e.message ?: "Не удалось получить объяснение от ИИ."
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
            .paperBackdrop()
            .statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Верхняя панель: закрыть, сегментированный прогресс (с подписью диагностики внутри колонки), счётчик, «Поделиться»
        Row(
            Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RoundIconButton(R.drawable.ic_close, "Закрыть", onBack)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (mode is PracticeMode.DiagnosticRun) {
                    Text(
                        "Мини-проверка",
                        style = MaterialTheme.typography.labelMedium,
                        color = Brand.InkSoft,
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val taskForShare = currentTask
            if (mode !is PracticeMode.DiagnosticRun && taskForShare != null) {
                RoundIconButton(R.drawable.ic_share, "Поделиться задачей") {
                    val code = TaskBank.code(taskForShare)
                    val text = "Задача из «Наставника»:\n${taskForShare.statement}\n\nКод: $code\nВ приложении: главная → «Ввести код задачи»."
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, "Поделиться задачей"))
                }
            }
        }

        when {
            loading -> {
                Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            loadError != null -> {
                Column(
                    Modifier
                        .weight(1f)
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(loadError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
                    SoftButton("Вернуться", Modifier.fillMaxWidth(), onClick = onBack)
                }
            }
            else -> {
                val task = currentTask ?: return
                val topicTitle = Curriculum.get(task.topicId)?.title ?: task.topicId
                val theoryCard = remember(task.topicId) { TopicTheory.get(task.topicId) }

                if (showTheorySheet && theoryCard != null) {
                    TheoryBottomSheet(
                        card = theoryCard,
                        onDismiss = { showTheorySheet = false },
                        onOpenLab = onOpenLab,
                    )
                }

                // Центральная область: чистый воздух, крупное условие с дробями, чертёж/график
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "$topicTitle · ${levelLabel(task.level).lowercase()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Brand.InkSoft,
                        )
                        if (currentReason == PlanReason.RECHECK) {
                            Box(
                                Modifier
                                    .clip(CircleShape)
                                    .background(Brand.TheorySoft)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text("Повтор ошибки", style = MaterialTheme.typography.labelSmall, color = Brand.Theory)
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
                                HelperToggleChip(
                                    icon = R.drawable.ic_book,
                                    label = "Суть · 30 сек",
                                    active = showTheorySheet,
                                    onClick = { showTheorySheet = true },
                                )
                            }
                            if (task.steps.isNotEmpty()) {
                                HelperToggleChip(
                                    icon = R.drawable.ic_bulb,
                                    label = "По шагам",
                                    active = showGuidedSteps,
                                    onClick = {
                                        showGuidedSteps = !showGuidedSteps
                                        if (showGuidedSteps) usedGuidedSteps = true
                                    },
                                )
                            }
                            HelperToggleChip(
                                icon = R.drawable.ic_pen,
                                label = "Черновик",
                                active = showScratchpad,
                                onClick = {
                                    showScratchpad = !showScratchpad
                                    if (showScratchpad) keypadOpenWithScratchpad = false
                                },
                            )
                        }
                    }

                    MathText(
                        text = task.statement,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 22.sp,
                            lineHeight = 32.sp,
                            fontWeight = FontWeight.Medium,
                        ),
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

                // Нижняя закреплённая панель ввода со своей математической клавиатурой (до вердикта)
                if (verdict == null) {
                    val showKeypadGrid = !showScratchpad || keypadOpenWithScratchpad
                    BottomBar {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !showKeypadGrid) { keypadOpenWithScratchpad = true },
                        ) {
                            AnswerDisplay(
                                value = answerInput,
                                placeholder = if (showKeypadGrid) task.inputHint else "Нажми сюда, чтобы открыть клавиатуру и ввести ответ",
                                error = unparsedError,
                            )
                        }

                        if (showKeypadGrid) {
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
                                SoftButton(
                                    text = "Не знаю",
                                    modifier = Modifier.weight(1f),
                                    onClick = { submitAnswer(gaveUp = true) },
                                )
                                InkButton(
                                    text = "Проверить",
                                    modifier = Modifier.weight(2f),
                                    enabled = answerInput.isNotBlank(),
                                    icon = R.drawable.ic_check,
                                    onClick = { submitAnswer(gaveUp = false) },
                                )
                            }
                        }
                    }
                }

                // Выезжающая снизу панель вердикта (вторая попытка или финальный разбор)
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
                                val mc = (v as? TaskVerdict.TryAgain)?.mc
                                verdict = if (mc != null) TaskVerdict.MisconceptionFound(mc) else TaskVerdict.Wrong(gaveUp = false)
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
    val shape = RoundedCornerShape(18.dp)
    val borderColor = if (error != null) Brand.Error else Brand.Line
    val borderWidth = if (error != null) 1.5.dp else 1.dp

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .clip(shape)
                .background(Brand.Glass)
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
                        .background(Brand.Accent),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Brand.InkSoft,
                    maxLines = 1,
                )
            } else {
                MathText(
                    text = value,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                )
                Spacer(Modifier.width(3.dp))
                Box(
                    Modifier
                        .width(2.dp)
                        .height(24.dp)
                        .clip(CircleShape)
                        .background(Brand.Accent),
                )
            }
        }
        if (error != null) {
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = Brand.Error,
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
    val haptics = LocalHapticFeedback.current
    val rows = remember(answer) {
        listOf(
            listOf("7", "8", "9", "⌫"),
            listOf("4", "5", "6", "/"),
            listOf("1", "2", "3", "−"),
            keypadLastRow(answer),
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { key ->
                    val weight = if (row.size == 3 && key == "0") 2f else 1f
                    val desc = keyContentDescription(key)
                    val shape = RoundedCornerShape(16.dp)
                    Box(
                        modifier = Modifier
                            .weight(weight)
                            .height(52.dp)
                            .clip(shape)
                            .background(Brand.Glass)
                            .border(1.dp, Brand.Line, shape)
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
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        } else {
                            Text(
                                text = key,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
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
    "," -> "запятая"
    ";" -> "разделитель"
    "∅" -> "нет корней"
    "C" -> "очистить"
    else -> key
}

@Composable
private fun SegmentedStepBar(total: Int, currentIndex: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.height(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until total) {
            val color = when {
                i < currentIndex -> Brand.Accent
                i == currentIndex -> Brand.Accent.copy(alpha = 0.55f)
                else -> Brand.Line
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
    val bg = when (verdict) {
        TaskVerdict.Correct -> Brand.OkSoft
        is TaskVerdict.TryAgain -> if (verdict.mc != null) Brand.ErrorSoft else Brand.TheorySoft
        is TaskVerdict.MisconceptionFound -> Brand.ErrorSoft
        is TaskVerdict.Wrong -> Brand.TheorySoft
    }
    val meaningColor = when (verdict) {
        TaskVerdict.Correct -> Brand.Ok
        is TaskVerdict.TryAgain -> if (verdict.mc != null) Brand.Error else Brand.Theory
        is TaskVerdict.MisconceptionFound -> Brand.Error
        is TaskVerdict.Wrong -> Brand.Theory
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
            .widthIn(max = 760.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(bg)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Заголовок с круглым значком в смысловом цвете
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(meaningColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(iconRes), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (showFoundLabel) {
                    Text("Нашли причину ошибки", style = MaterialTheme.typography.labelSmall, color = meaningColor)
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = meaningColor,
                )
            }
        }

        // Прокручиваемая часть объяснения и шагов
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
                    )
                    if (!showHint && task.steps.isNotEmpty()) {
                        SoftButton("Подсказка", Modifier.fillMaxWidth(), icon = R.drawable.ic_bulb, onClick = onToggleHint)
                    }
                    AnimatedVisibility(visible = showHint && task.steps.isNotEmpty()) {
                        MathText("Подсказка: ${task.steps.first()}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                else -> {
                    if (verdict is TaskVerdict.MisconceptionFound) {
                        Text(verdict.mc.explanation, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (verdict !is TaskVerdict.Correct) {
                        MathText(
                            "Правильный ответ: ${task.answer.canonicalText()}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }

                    val showHintBtn = verdict is TaskVerdict.Wrong && !verdict.gaveUp && !showHint && !showFullSteps && task.steps.isNotEmpty()
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (showHintBtn) {
                            SoftButton("Подсказка", Modifier.weight(1f), icon = R.drawable.ic_bulb, onClick = onToggleHint)
                        }
                        SoftButton(
                            text = when {
                                showFullSteps -> "Скрыть решение"
                                showHintBtn -> "Решение"
                                else -> "Показать решение"
                            },
                            modifier = Modifier.weight(1f),
                            onClick = onToggleSteps,
                        )
                    }

                    AnimatedVisibility(visible = showHint && !showFullSteps && task.steps.isNotEmpty()) {
                        MathText("Подсказка: ${task.steps.first()}", style = MaterialTheme.typography.bodyMedium)
                    }

                    AnimatedVisibility(visible = showFullSteps) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            HorizontalDivider(color = meaningColor.copy(alpha = 0.2f))
                            task.steps.forEachIndexed { idx, step ->
                                MathText("${idx + 1}. $step", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }

                    if (aiReady && verdict !is TaskVerdict.Correct) {
                        if (aiExplanation == null && !aiBusy) {
                            SoftButton("Объяснить подробнее (ИИ)", Modifier.fillMaxWidth(), icon = R.drawable.ic_sparkle, onClick = onAskAi)
                        }
                        if (aiBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        aiError?.let { Text(it, color = Brand.Error, style = MaterialTheme.typography.bodySmall) }
                        aiExplanation?.let { exp ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Brand.Glass)
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text("Объяснение наставника", style = MaterialTheme.typography.labelLarge, color = Brand.Accent)
                                Text(exp, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }

        if (verdict is TaskVerdict.TryAgain) {
            InkButton(
                text = "Исправить ответ",
                modifier = Modifier.fillMaxWidth(),
                color = Brand.Accent,
                onClick = onRetry,
            )
            SoftButton(
                text = "Показать ответ и решение",
                modifier = Modifier.fillMaxWidth(),
                onClick = onRevealSolution,
            )
        } else {
            InkButton(
                text = if (isLast) "Завершить" else "Дальше",
                modifier = Modifier.fillMaxWidth(),
                icon = R.drawable.ic_arrow,
                color = meaningColor,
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
    val total = records.size
    val ok = records.count { it.correct }
    val ratio = if (total > 0) ok.toFloat() / total else 0f
    val pct = (ratio * 100).roundToInt()
    val ringColor = when {
        ratio >= 0.75f -> Brand.Ok
        ratio >= 0.4f -> Brand.Theory
        else -> Brand.Accent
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

    Box(Modifier.fillMaxSize().paperBackdrop(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Text(
                "Тренировка завершена",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            )

            // Большое кольцо итогов
            ProgressRing(
                progress = ratio,
                size = 148.dp,
                stroke = 12.dp,
                color = ringColor,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$pct%", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = ringColor)
                    Text("$ok из $total", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            if (foundMistakes.isNotEmpty()) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader("Найденные ошибки")
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .glass(RoundedCornerShape(24.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        foundMistakes.entries.sortedByDescending { it.value }.forEachIndexed { idx, (title, count) ->
                            if (idx > 0) HorizontalDivider(color = Brand.Line)
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    Modifier.size(34.dp).clip(CircleShape).background(Brand.ErrorSoft),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(painterResource(R.drawable.ic_bulb), contentDescription = null, tint = Brand.Error, modifier = Modifier.size(18.dp))
                                }
                                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text("${count}×", style = MaterialTheme.typography.labelLarge, color = Brand.Error)
                            }
                        }
                    }
                }
            }

            if (changedTopics.isNotEmpty()) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader("Карта знаний")
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .glass(RoundedCornerShape(24.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        changedTopics.forEachIndexed { idx, rec ->
                            if (idx > 0) HorizontalDivider(color = Brand.Line)
                            val topicName = Curriculum.get(rec.topicId)?.title ?: rec.topicId
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(topicName, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text(rec.statusBefore.shortLabel(), style = MaterialTheme.typography.labelSmall, color = topicStatusColor(rec.statusBefore))
                                Text("→", style = MaterialTheme.typography.labelSmall, color = Brand.InkSoft)
                                Text(rec.statusAfter.shortLabel(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = topicStatusColor(rec.statusAfter))
                            }
                        }
                    }
                }
            }

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                InkButton("На главную", Modifier.fillMaxWidth(), icon = R.drawable.ic_home, onClick = onHome)
                if (weakestErrorTopic != null) {
                    SoftButton(
                        text = "Закрепить: ${weakestErrorTopic.title}",
                        modifier = Modifier.fillMaxWidth(),
                        icon = R.drawable.ic_target,
                        onClick = { onPracticeTopic(weakestErrorTopic.id) },
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton("Карта знаний", Modifier.weight(1f), icon = R.drawable.ic_chart, onClick = onMap)
                    SoftButton("Ещё раз", Modifier.weight(1f), icon = R.drawable.ic_refresh, onClick = onAgain)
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
private fun HelperToggleChip(
    icon: Int,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (active) Brand.AccentSoft else Brand.Glass
    val border = if (active) Brand.Accent else Brand.Line
    val fg = if (active) Brand.Accent else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium), color = fg)
    }
}

@Composable
private fun GuidedStepsCard(
    hints: List<String>,
    shownCount: Int,
    onNextStep: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Brand.TheorySoft)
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
                color = Brand.Theory,
            )
            Text(
                "$shownCount/${hints.size}",
                style = MaterialTheme.typography.labelSmall,
                color = Brand.Theory,
            )
        }
        hints.take(shownCount).forEachIndexed { i, stepText ->
            MathText("Шаг ${i + 1}. $stepText", style = MaterialTheme.typography.bodyMedium)
        }
        if (shownCount < hints.size) {
            SoftButton(
                text = "Следующий шаг (${shownCount + 1}/${hints.size})",
                modifier = Modifier.fillMaxWidth(),
                icon = R.drawable.ic_arrow,
                onClick = onNextStep,
            )
        } else {
            Text(
                "Финальное вычисление сделай сам и введи ответ ниже.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    var activePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    val inkColor = Brand.Accent
    val gridColor = Brand.Line
    val bgColor = Brand.Paper.copy(alpha = 0.85f)

    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Черновик · пиши пальцем",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = Brand.InkSoft,
                maxLines = 1,
            )
            Text(
                "Назад",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (strokes.isNotEmpty()) Brand.Accent else Brand.InkSoft.copy(alpha = 0.4f),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.clickable(enabled = strokes.isNotEmpty(), onClick = onUndo),
            )
            Text(
                "Очистить",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (strokes.isNotEmpty()) Brand.Error else Brand.InkSoft.copy(alpha = 0.4f),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.clickable(enabled = strokes.isNotEmpty(), onClick = onClear),
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(bgColor)
                .border(1.dp, gridColor, RoundedCornerShape(14.dp))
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
