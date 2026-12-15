package app.nastavnik.ui.learn

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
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
import app.nastavnik.ui.ScreenScaffold
import app.nastavnik.ui.SectionCard
import app.nastavnik.ui.SoftButton
import app.nastavnik.ui.glass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

@Composable
fun PracticeScreen(
    mode: PracticeMode,
    onBack: () -> Unit,
    onOpenMap: () -> Unit = {},
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()

    var loading by remember(mode) { mutableStateOf(true) }
    var loadError by remember(mode) { mutableStateOf<String?>(null) }

    // План для обычных режимов
    var planned by remember(mode) { mutableStateOf<List<PlannedItem>>(emptyList()) }
    var index by remember(mode) { mutableIntStateOf(0) }
    var currentTask by remember(mode) { mutableStateOf<GeneratedTask?>(null) }
    var currentReason by remember(mode) { mutableStateOf<PlanReason?>(null) }
    var currentRecheckId by remember(mode) { mutableStateOf<Long?>(null) }

    // Для SingleTopic — лесенка сложности
    var topicLevel by remember(mode) { mutableIntStateOf(1) }
    var topicStreak by remember(mode) { mutableIntStateOf(0) }
    var topicSeedCounter by remember(mode) { mutableLongStateOf(System.currentTimeMillis() xor 0x337L) }

    // Для DiagnosticRun
    var diagnostic by remember(mode) { mutableStateOf<Diagnostic?>(null) }
    var diagDone by remember(mode) { mutableIntStateOf(0) }
    var diagTotal by remember(mode) { mutableIntStateOf(8) }

    // Состояние текущей задачи
    var answerInput by remember { mutableStateOf("") }
    var unparsedError by remember { mutableStateOf<String?>(null) }
    var verdict by remember { mutableStateOf<TaskVerdict?>(null) }
    var showHint by remember { mutableStateOf(false) }
    var showFullSteps by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf(false) }
    var taskStartedAt by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    // Опциональное объяснение от ИИ (только если ИИ уже настроен)
    val aiReady = remember { host.settings.notReadyReason() == null }
    var aiBusy by remember { mutableStateOf(false) }
    var aiExplanation by remember { mutableStateOf<String?>(null) }
    var aiError by remember { mutableStateOf<String?>(null) }

    // Итоги сессии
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

        // Для SingleTopic корректируем уровень последующих задач лесенкой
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

    val screenTitle = when (mode) {
        is PracticeMode.DailySession -> "Тренировка дня"
        is PracticeMode.SingleTopic -> Curriculum.get(mode.topicId)?.title ?: "Тренировка"
        is PracticeMode.FromCode -> "Задача по коду"
        is PracticeMode.DiagnosticRun -> "Мини-проверка"
    }

    ScreenScaffold(title = screenTitle, onBack = onBack) {
        when {
            loading -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            loadError != null -> {
                SectionCard(null) {
                    Text(loadError!!, color = MaterialTheme.colorScheme.error)
                    SoftButton("Вернуться", Modifier.fillMaxWidth(), onClick = onBack)
                }
            }
            finished -> {
                SessionSummaryView(
                    records = records,
                    onHome = onBack,
                    onMap = onOpenMap,
                    onAgain = { sessionReloadTick++ },
                )
            }
            else -> {
                val task = currentTask ?: return@ScreenScaffold
                val totalSteps = if (mode is PracticeMode.DiagnosticRun) diagTotal else planned.size
                val currentStepNum = if (mode is PracticeMode.DiagnosticRun) diagDone + 1 else index + 1
                val topicTitle = Curriculum.get(task.topicId)?.title ?: task.topicId
                val taskCode = remember(task) { TaskBank.code(task) }

                // Прогресс и код задачи
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "Задача $currentStepNum из $totalSteps",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Brand.Ink.copy(alpha = 0.06f))
                                .clickable {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Код задачи", taskCode))
                                    copiedNotice = true
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .semantics { contentDescription = "Скопировать код задачи $taskCode" },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(painterResource(R.drawable.ic_copy), contentDescription = null, modifier = Modifier.size(14.dp), tint = Brand.InkSoft)
                            Text(
                                if (copiedNotice) "Скопировано" else taskCode,
                                style = MaterialTheme.typography.labelSmall,
                                color = Brand.InkSoft,
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { (currentStepNum.toFloat() / totalSteps.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().clip(CircleShape),
                        color = Brand.Accent,
                        trackColor = Brand.Line,
                    )
                }

                // Карточка задачи
                Column(
                    Modifier
                        .fillMaxWidth()
                        .glass()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MetaBadge(topicTitle)
                        MetaBadge(levelLabel(task.level))
                        currentReason?.takeIf { it == PlanReason.RECHECK }?.let {
                            MetaBadge(it.label, highlight = true)
                        }
                    }

                    Text(
                        text = task.statement,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    )

                    task.figure?.let { fig ->
                        FigureView(fig)
                    }
                }

                // Ввод ответа и математические клавиши (пока нет вердикта)
                if (verdict == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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

                        // Строка быстрых математических символов (touch target >= 48dp)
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
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Brand.Glass)
                                        .border(1.dp, Brand.Line, RoundedCornerShape(12.dp))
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

                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            InkButton(
                                text = "Проверить",
                                modifier = Modifier.weight(1.4f),
                                enabled = answerInput.isNotBlank(),
                                icon = R.drawable.ic_check,
                                onClick = { submitAnswer(gaveUp = false) },
                            )
                            SoftButton(
                                text = "Не знаю",
                                modifier = Modifier.weight(1f),
                                onClick = { submitAnswer(gaveUp = true) },
                            )
                        }
                    }
                }

                // Вердикт и диагностика
                verdict?.let { v ->
                    VerdictCard(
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

@Composable
private fun VerdictCard(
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
    val accentColor = when (verdict) {
        TaskVerdict.Correct -> Brand.Ok
        is TaskVerdict.MisconceptionFound -> Brand.Error
        is TaskVerdict.Wrong -> Brand.Theory
    }
    val iconRes = when (verdict) {
        TaskVerdict.Correct -> R.drawable.ic_check
        is TaskVerdict.MisconceptionFound -> R.drawable.ic_bulb
        is TaskVerdict.Wrong -> R.drawable.ic_bulb
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(bg)
            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(painterResource(iconRes), contentDescription = null, tint = accentColor, modifier = Modifier.size(22.dp))
            val title = when (verdict) {
                TaskVerdict.Correct -> "Верно!"
                is TaskVerdict.MisconceptionFound -> "Похоже на ошибку: ${verdict.mc.title}"
                is TaskVerdict.Wrong -> if (verdict.gaveUp) "Разберём решение" else "Неверно"
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        }

        if (verdict is TaskVerdict.MisconceptionFound) {
            Text(verdict.mc.explanation, style = MaterialTheme.typography.bodyMedium)
            if (task.steps.isNotEmpty()) {
                Text(
                    "Ключевой шаг: ${task.steps.first()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (verdict !is TaskVerdict.Correct) {
            Text(
                "Правильный ответ: ${task.answer.canonicalText()}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        // Подсказка и пошаговое решение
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
            Text(
                "Подсказка: ${task.steps.first()}",
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        AnimatedVisibility(visible = showFullSteps) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HorizontalDivider(color = accentColor.copy(alpha = 0.2f))
                task.steps.forEachIndexed { idx, step ->
                    Text("${idx + 1}. $step", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        // Опциональный запрос к ИИ (только если ИИ подключён)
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
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brand.Glass)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Объяснение наставника", style = MaterialTheme.typography.labelLarge, color = Brand.Accent)
                    Text(exp, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        InkButton(
            text = if (isLast) "Завершить" else "Дальше",
            modifier = Modifier.fillMaxWidth(),
            icon = R.drawable.ic_arrow,
            onClick = onNext,
        )
    }
}

@Composable
private fun SessionSummaryView(
    records: List<SessionRecord>,
    onHome: () -> Unit,
    onMap: () -> Unit,
    onAgain: () -> Unit,
) {
    val total = records.size
    val ok = records.count { it.correct }
    val foundMistakes = records.mapNotNull { it.misconception }.groupingBy { it.title }.eachCount()
    val changedTopics = records.filter { it.statusBefore != it.statusAfter }
        .associateBy { it.topicId }
        .values
        .toList()

    SectionCard("Итоги тренировки") {
        Text("Решено верно: $ok из $total", style = MaterialTheme.typography.headlineSmall)
        Text(
            when {
                total == 0 -> "Тренировка завершена."
                ok == total -> "Отличная работа! Все задачи решены без ошибок."
                ok >= total / 2 -> "Хороший темп. Ошибочные задачи автоматически вернутся на повтор через 1 день."
                else -> "Нашли важные пробелы — именно на них тренировка даст максимальный рост."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (foundMistakes.isNotEmpty()) {
        SectionCard("Найденные ошибки мышления") {
            foundMistakes.entries.sortedByDescending { it.value }.forEach { (title, count) ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_bulb), contentDescription = null, tint = Brand.Error, modifier = Modifier.size(18.dp))
                    Text("$title (${count}×)", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    if (changedTopics.isNotEmpty()) {
        SectionCard("Изменения на карте знаний") {
            changedTopics.forEach { rec ->
                val topicName = Curriculum.get(rec.topicId)?.title ?: rec.topicId
                Text(
                    "$topicName: ${rec.statusBefore.label} → ${rec.statusAfter.label}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        InkButton("На главную", Modifier.fillMaxWidth(), icon = R.drawable.ic_home, onClick = onHome)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton("Карта знаний", Modifier.weight(1f), icon = R.drawable.ic_chart, onClick = onMap)
            SoftButton("Ещё раз", Modifier.weight(1f), icon = R.drawable.ic_refresh, onClick = onAgain)
        }
    }
}

@Composable
private fun MetaBadge(text: String, highlight: Boolean = false) {
    val bg = if (highlight) Brand.TheorySoft else Brand.Ink.copy(alpha = 0.06f)
    val fg = if (highlight) Brand.Theory else Brand.InkSoft
    Box(
        Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1)
    }
}

private fun levelLabel(level: Int): String = when (level) {
    1 -> "Базовый"
    2 -> "Средний"
    else -> "Повышенный"
}
