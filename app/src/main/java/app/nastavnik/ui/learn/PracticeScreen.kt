package app.nastavnik.ui.learn

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    data class MisconceptionFound(val mc: Misconception) : TaskVerdict
    data class Wrong(val gaveUp: Boolean) : TaskVerdict
}

private val MATH_KEY_CHIPS = listOf("−", "/", "^", "√", ";", "(", ")", "x", "π")

/**
 * Экран решения задач:
 * - Верхняя панель: закрыть, сегментированный прогресс без лишних точек, счётчик «3/7»;
 * - Центр: чистый воздух и крупное условие + чертёж/график (без лишних рамок);
 * - Низ: закреплённая панель ввода с математическими клавишами (imePadding) или выезжающий VerdictPanel.
 */
@Composable
fun PracticeScreen(
    mode: PracticeMode,
    onBack: () -> Unit,
    onOpenMap: () -> Unit = {},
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
    var showHint by remember { mutableStateOf(false) }
    var showFullSteps by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf(false) }
    var taskStartedAt by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    val aiReady = remember { host.settings.notReadyReason() == null }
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
        showHint = false
        showFullSteps = false
        copiedNotice = false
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

    fun submitAnswer(gaveUp: Boolean) {
        val task = currentTask ?: return
        if (verdict != null) return
        val duration = (SystemClock.elapsedRealtime() - taskStartedAt).coerceAtLeast(0L)

        val result: Diagnosis = if (gaveUp) Diagnosis.Wrong else TaskDiagnoser.evaluate(task, answerInput)
        if (result is Diagnosis.Unparsed) {
            unparsedError = result.reason
            return
        }
        unparsedError = null

        val correct = result is Diagnosis.Correct
        val matchedMc = (result as? Diagnosis.MatchedMisconception)?.misconception
        verdict = when {
            correct -> TaskVerdict.Correct
            matchedMc != null -> TaskVerdict.MisconceptionFound(matchedMc)
            else -> TaskVerdict.Wrong(gaveUp)
        }
        if (gaveUp) showFullSteps = true
        if (!correct) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }

        if (mode is PracticeMode.SingleTopic) {
            topicStreak = if (correct) topicStreak + 1 else 0
            topicLevel = SessionPlanner.nextLevel(topicLevel, correct, topicStreak)
        }

        val source = if (mode is PracticeMode.DiagnosticRun) "diagnostic" else "practice"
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
                now = now,
            )
            val after = Mastery.status(afterState, now)
            records += SessionRecord(task.topicId, correct, matchedMc, before, after)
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
        // Верхняя панель: закрыть, сегментированный прогресс, счётчик «3/7»
        Column(
            Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (mode is PracticeMode.DiagnosticRun) {
                Text(
                    "Мини-проверка",
                    style = MaterialTheme.typography.labelMedium,
                    color = Brand.InkSoft,
                    modifier = Modifier.padding(start = 58.dp),
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RoundIconButton(R.drawable.ic_close, "Закрыть", onBack)
                SegmentedStepBar(
                    total = totalSteps,
                    currentIndex = currentZeroBased,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "$currentStepNum/$totalSteps",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                val taskCode = remember(task) { TaskBank.code(task) }

                // Центральная область: чистый воздух, крупное условие без рамок, чертёж, код внизу
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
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

                    Text(
                        text = task.statement,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 22.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    )

                    task.figure?.let { fig ->
                        FigureView(fig)
                    }

                    Spacer(Modifier.height(8.dp))

                    // Незаметный код задачи внизу области прокрутки (копируется по нажатию)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Код задачи", taskCode))
                                copiedNotice = true
                            }
                            .padding(vertical = 4.dp)
                            .semantics { contentDescription = "Скопировать код задачи $taskCode" },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_copy), contentDescription = null, modifier = Modifier.size(13.dp), tint = Brand.InkSoft)
                        Text(
                            if (copiedNotice) "Код скопирован: $taskCode" else "Код задачи: $taskCode",
                            style = MaterialTheme.typography.labelSmall,
                            color = Brand.InkSoft,
                        )
                    }
                }

                // Нижняя закреплённая панель ввода (до вердикта)
                if (verdict == null) {
                    BottomBar {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MATH_KEY_CHIPS.forEach { sym ->
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .widthIn(min = 48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Brand.Glass)
                                        .border(1.dp, Brand.Line, RoundedCornerShape(14.dp))
                                        .clickable {
                                            answerInput += sym
                                            unparsedError = null
                                        }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        sym,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = answerInput,
                            onValueChange = {
                                answerInput = it
                                unparsedError = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = { Text(task.inputHint) },
                            isError = unparsedError != null,
                            supportingText = unparsedError?.let { msg -> { Text(msg) } },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(onDone = { submitAnswer(gaveUp = false) }),
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Brand.Accent,
                                unfocusedBorderColor = Brand.Line,
                                focusedContainerColor = Brand.Glass,
                                unfocusedContainerColor = Brand.Glass,
                            ),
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

                // Выезжающая снизу панель вердикта (Duolingo-стиль)
                AnimatedVisibility(
                    visible = verdict != null,
                    enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                    exit = fadeOut(),
                ) {
                    verdict?.let { v ->
                        VerdictPanel(
                            verdict = v,
                            task = task,
                            showHint = showHint,
                            showFullSteps = showFullSteps,
                            onToggleHint = { showHint = true },
                            onToggleSteps = { showFullSteps = !showFullSteps },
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
    task: GeneratedTask,
    showHint: Boolean,
    showFullSteps: Boolean,
    onToggleHint: () -> Unit,
    onToggleSteps: () -> Unit,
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
        is TaskVerdict.MisconceptionFound -> Brand.ErrorSoft
        is TaskVerdict.Wrong -> Brand.TheorySoft
    }
    val meaningColor = when (verdict) {
        TaskVerdict.Correct -> Brand.Ok
        is TaskVerdict.MisconceptionFound -> Brand.Error
        is TaskVerdict.Wrong -> Brand.Theory
    }
    val iconRes = when (verdict) {
        TaskVerdict.Correct -> R.drawable.ic_check
        else -> R.drawable.ic_bulb
    }
    val title = when (verdict) {
        TaskVerdict.Correct -> "Верно!"
        is TaskVerdict.MisconceptionFound -> verdict.mc.title
        is TaskVerdict.Wrong -> if (verdict.gaveUp) "Разберём решение" else "Неверно"
    }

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
                Icon(painterResource(iconRes), contentDescription = null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (verdict is TaskVerdict.MisconceptionFound) {
                    Text("Нашли причину ошибки", style = MaterialTheme.typography.labelSmall, color = meaningColor)
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = meaningColor,
                )
            }
        }

        // Прокручиваемая часть объяснения и шагов (не выше ~55% экрана)
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 300.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (verdict is TaskVerdict.MisconceptionFound) {
                Text(verdict.mc.explanation, style = MaterialTheme.typography.bodyMedium)
            }
            if (verdict !is TaskVerdict.Correct) {
                Text(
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
                Text("Подсказка: ${task.steps.first()}", style = MaterialTheme.typography.bodyMedium)
            }

            AnimatedVisibility(visible = showFullSteps) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(color = meaningColor.copy(alpha = 0.2f))
                    task.steps.forEachIndexed { idx, step ->
                        Text("${idx + 1}. $step", style = MaterialTheme.typography.bodyMedium)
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

        InkButton(
            text = if (isLast) "Завершить" else "Дальше",
            modifier = Modifier.fillMaxWidth(),
            icon = R.drawable.ic_arrow,
            color = meaningColor,
            onClick = onNext,
        )
    }
}

@Composable
private fun SessionSummaryScreen(
    records: List<SessionRecord>,
    onHome: () -> Unit,
    onMap: () -> Unit,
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
