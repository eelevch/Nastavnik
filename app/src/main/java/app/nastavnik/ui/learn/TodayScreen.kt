package app.nastavnik.ui.learn

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.ai.QuickAction
import app.nastavnik.app
import app.nastavnik.ink.NotebookMeta
import app.nastavnik.ink.Paper
import app.nastavnik.learn.Curriculum
import app.nastavnik.learn.Mastery
import app.nastavnik.learn.PlanReason
import app.nastavnik.learn.PlannedItem
import app.nastavnik.learn.TopicStatus
import app.nastavnik.math.TaskBank
import app.nastavnik.study.ruPlural
import app.nastavnik.ui.Brand
import app.nastavnik.ui.IconBadge
import app.nastavnik.ui.InkButton
import app.nastavnik.ui.LinkText
import app.nastavnik.ui.MainActivity
import app.nastavnik.ui.MentorStrip
import app.nastavnik.ui.Permissions
import app.nastavnik.ui.RoundIconButton
import app.nastavnik.ui.ScreenScaffold
import app.nastavnik.ui.SectionCard
import app.nastavnik.ui.SoftButton
import app.nastavnik.ui.rememberImporters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Главный экран массовой редакции «Наставника»:
 * - «Тренировка дня · 5 минут» (офлайн, без ключа ИИ);
 * - «Проверить решение по фото» (автозапуск поиска ошибки в тетради);
 * - Мини-карта знаний и карточки повторения (если есть к повторению);
 * - Недавние тетради, импорт PDF/фото и история.
 */
@Composable
fun TodayScreen(
    resumeTick: Int,
    go: (String) -> Unit,
    openNotebook: (Long) -> Unit,
    openNotebookWithAsk: (Long, String) -> Unit,
    openPractice: (PracticeMode) -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val books = host.notebooks
    val scope = rememberCoroutineScope()

    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var mentorExpanded by remember { mutableStateOf(false) }
    var mentorTick by remember { mutableIntStateOf(0) }
    var showCodeDialog by remember { mutableStateOf(false) }
    var codeInput by remember { mutableStateOf("") }
    var codeError by remember { mutableStateOf<String?>(null) }

    val states by remember { host.learning.observeStates() }.collectAsStateWithLifecycle(initialValue = emptyMap())
    val dueCards by remember { host.db.cards().observeDueCount(System.currentTimeMillis()) }.collectAsStateWithLifecycle(initialValue = 0)
    val recent by produceState<List<NotebookMeta>?>(null, resumeTick) {
        value = withContext(Dispatchers.IO) { books.store.list().take(5) }
    }
    val activeDays by produceState(0, resumeTick, states) {
        value = host.learning.activeDaysThisMonth()
    }
    val planPreview by produceState<List<PlannedItem>>(emptyList(), resumeTick, states) {
        value = host.learning.planSession()
    }
    val aiReady = remember(resumeTick) { host.settings.notReadyReason() == null }

    fun openNew(askPrompt: String? = null, create: suspend () -> NotebookMeta?) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val book = create()
                if (book != null) {
                    if (askPrompt != null) openNotebookWithAsk(book.id, askPrompt)
                    else openNotebook(book.id)
                } else {
                    error = "Не удалось открыть файл"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Не удалось создать тетрадь. Проверьте файл и свободное место."
            } finally {
                busy = false
            }
        }
    }

    val photoCheckImporters = rememberImporters(
        onImages = { uris ->
            val stamp = SimpleDateFormat("d MMM, HH:mm", Locale.forLanguageTag("ru")).format(Date())
            openNew(askPrompt = QuickAction.FIND_ERROR.prompt) {
                books.importImages(uris, title = "Проверка $stamp")
            }
        },
        onPdf = { uri -> openNew { books.importPdf(uri) } },
    )
    val notebookImporters = rememberImporters(
        onImages = { uris -> openNew { books.importImages(uris) } },
        onPdf = { uri -> openNew { books.importPdf(uri) } },
    )

    val now = System.currentTimeMillis()
    val grade = host.settings.learnerGrade()
    val gradeTopics = remember(grade) { Curriculum.forGrade(grade) }
    val mastered = gradeTopics.count { Mastery.status(states[it.id], now) == TopicStatus.MASTERED }
    val learning = gradeTopics.count { Mastery.status(states[it.id], now) == TopicStatus.LEARNING }
    val gaps = gradeTopics.count { Mastery.status(states[it.id], now) == TopicStatus.GAP }

    val planSummary = remember(planPreview) { buildPlanSummary(planPreview) }

    ScreenScaffold(title = "", onBack = null) {
        // Шапка: приветствие + спокойный счётчик дней в месяце + поиск и настройки
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Наставник", style = MaterialTheme.typography.headlineMedium)
                Text(
                    if (activeDays > 0) "Занятий в этом месяце: $activeDays ${ruPlural(activeDays, "день", "дня", "дней")}"
                    else "Твой личный тренер по математике",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RoundIconButton(R.drawable.ic_search, "Поиск") { go(MainActivity.SCREEN_SEARCH) }
            RoundIconButton(R.drawable.ic_tune, "Настройки") { go(MainActivity.SCREEN_SETTINGS) }
        }

        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        // 1. Hero-карточка: Тренировка дня (работает офлайн и без ключа)
        SectionCard(null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBadge(R.drawable.ic_target, size = 44)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Тренировка дня · 5 минут", style = MaterialTheme.typography.titleLarge)
                    Text(
                        planSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            InkButton(
                text = "Начать тренировку",
                modifier = Modifier.fillMaxWidth(),
                icon = R.drawable.ic_arrow,
                onClick = { openPractice(PracticeMode.DailySession) },
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LinkText("Открыть задачу по коду") {
                    codeInput = ""
                    codeError = null
                    showCodeDialog = true
                }
                LinkText("Карта знаний") { go(MainActivity.SCREEN_MAP) }
            }
        }

        // 2. Карточка: Проверка рукописного решения по фото
        SectionCard("Проверка решения по фото") {
            if (aiReady) {
                Text(
                    "Сфотографируй своё решение на бумаге — наставник найдёт место ошибки и подскажет следующий шаг, не списывая за тебя.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InkButton(
                        text = "Снять решение",
                        modifier = Modifier.weight(1.3f),
                        enabled = !busy,
                        icon = R.drawable.ic_camera,
                        onClick = photoCheckImporters.camera,
                    )
                    SoftButton(
                        text = "Галерея",
                        modifier = Modifier.weight(1f),
                        icon = R.drawable.ic_image,
                        onClick = photoCheckImporters.gallery,
                    )
                }
            } else {
                Text(
                    "Нужно подключить ИИ, чтобы проверять фотографии рукописных решений. Тренировки и карта знаний работают без ИИ.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SoftButton(
                    text = "Подключить ИИ в настройках",
                    modifier = Modifier.fillMaxWidth(),
                    icon = R.drawable.ic_sparkle,
                    onClick = { go(MainActivity.SCREEN_SETTINGS) },
                )
            }
        }

        // 3. Мини-сводка карты знаний
        SectionCard("Карта знаний") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { go(MainActivity.SCREEN_MAP) },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ResultStatChip("Освоено", mastered, Brand.Ok, Brand.OkSoft, Modifier.weight(1f))
                ResultStatChip("В процессе", learning, Brand.Theory, Brand.TheorySoft, Modifier.weight(1f))
                ResultStatChip("Пробелы", gaps, Brand.Error, Brand.ErrorSoft, Modifier.weight(1f))
            }
            SoftButton(
                text = "Открыть всю карту тем",
                modifier = Modifier.fillMaxWidth(),
                icon = R.drawable.ic_chart,
                onClick = { go(MainActivity.SCREEN_MAP) },
            )
        }

        // 4. Карточки повторения (показываются, только если есть к повторению)
        if (dueCards > 0) {
            SectionCard(null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { go(MainActivity.SCREEN_REVIEW) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconBadge(R.drawable.ic_cards)
                    Column(Modifier.weight(1f)) {
                        Text("Повторить карточки ($dueCards)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Интервальное повторение определений и формул",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(painterResource(R.drawable.ic_chevron), contentDescription = null, tint = Brand.InkSoft, modifier = Modifier.size(18.dp))
                }
            }
        }

        // 5. Тетради, импорт и история (сохранённый функционал массовой редакции)
        SectionCard("Тетради и конспекты") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton("Новая", Modifier.weight(1.1f), icon = R.drawable.ic_plus) {
                    openNew { withContext(Dispatchers.IO) { books.store.create(books.defaultTitle(), Paper.GRID).first } }
                }
                SoftButton("PDF", Modifier.weight(1f), icon = R.drawable.ic_pdf, onClick = notebookImporters.pdf)
                SoftButton("Фото", Modifier.weight(1f), icon = R.drawable.ic_image, onClick = notebookImporters.gallery)
            }
            if (!recent.isNullOrEmpty()) {
                Surface(shape = RoundedCornerShape(16.dp), color = Brand.Paper.copy(alpha = 0.5f)) {
                    Column(Modifier.fillMaxWidth()) {
                        recent.orEmpty().forEachIndexed { idx, book ->
                            if (idx > 0) HorizontalDivider(color = Brand.Line)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clickable { openNotebook(book.id) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                IconBadge(R.drawable.ic_notebook, size = 36)
                                Text(book.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${book.pages.size} стр.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LinkText("Все тетради") { go(MainActivity.SCREEN_NOTEBOOKS) }
                LinkText("История и чистовики") { go(MainActivity.SCREEN_HISTORY) }
            }
        }

        // 6. Режим поверх приложений (свёрнут по умолчанию)
        LinkText(if (mentorExpanded) "Свернуть настройки наставника" else "Наставник поверх приложений") {
            mentorExpanded = !mentorExpanded
        }
        if (mentorExpanded) {
            MentorStrip(resumeTick, mentorTick, Permissions.overlay(context)) { mentorTick++ }
        }
    }

    if (showCodeDialog) {
        AlertDialog(
            onDismissRequest = { showCodeDialog = false },
            title = { Text("Открыть задачу по коду") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Введите код от учителя или друга, например LIN_EQ-1-2K:", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it; codeError = null },
                        singleLine = true,
                        isError = codeError != null,
                        supportingText = codeError?.let { msg -> { Text(msg) } },
                        placeholder = { Text("QUAD_EQ-2-1A") },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = codeInput.trim()
                        if (TaskBank.fromCode(trimmed) == null) {
                            codeError = "Код не найден. Проверьте написание."
                        } else {
                            showCodeDialog = false
                            openPractice(PracticeMode.FromCode(trimmed))
                        }
                    },
                ) { Text("Открыть") }
            },
            dismissButton = {
                TextButton(onClick = { showCodeDialog = false }) { Text("Отмена") }
            },
        )
    }
}

private fun buildPlanSummary(items: List<PlannedItem>): String {
    if (items.isEmpty()) return "7 задач по твоей программе с разбором ошибок"
    val rechecks = items.count { it.reason == PlanReason.RECHECK }
    val mainTopic = items.firstOrNull { it.reason == PlanReason.WEAK || it.reason == PlanReason.NEW }
        ?.let { Curriculum.get(it.topicId)?.title }
    val mainCount = items.count { it.reason == PlanReason.WEAK || it.reason == PlanReason.NEW }
    val parts = mutableListOf<String>()
    if (rechecks > 0) parts += "$rechecks ${ruPlural(rechecks, "повтор ошибки", "повтора ошибок", "повторов ошибок")}"
    if (mainTopic != null && mainCount > 0) parts += "$mainCount ${ruPlural(mainCount, "задача", "задачи", "задач")}: $mainTopic"
    return if (parts.isEmpty()) "${items.size} задач по твоей программе" else parts.joinToString(" · ")
}
