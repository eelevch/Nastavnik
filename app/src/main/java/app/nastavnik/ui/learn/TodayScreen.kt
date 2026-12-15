package app.nastavnik.ui.learn

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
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
import app.nastavnik.ui.LinkText
import app.nastavnik.ui.MainActivity
import app.nastavnik.ui.MascotIcon
import app.nastavnik.ui.MentorStrip
import app.nastavnik.ui.Permissions
import app.nastavnik.ui.RoundIconButton
import app.nastavnik.ui.SoftButton
import app.nastavnik.ui.glass
import app.nastavnik.ui.paperBackdrop
import app.nastavnik.ui.pressable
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
 * 1) Приветствие с маскотом и спокойным счётчиком дней в месяце;
 * 2) Акцентная HeroCard «Тренировка дня» с кольцом освоения;
 * 3) Горизонтальная лента «Что подтянуть» (или приглашение в 3-мин мини-проверку);
 * 4) Две плитки действий: «Проверить решение» и «Карта знаний»;
 * 5) Шкала прогресса MasteryBar;
 * 6) Карточки повторения (если есть);
 * 7) Горизонтальная полка тетрадей с листом-превью и меню создания.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    resumeTick: Int,
    go: (String) -> Unit,
    openNotebook: (Long) -> Unit,
    openNotebookWithAsk: (Long, String) -> Unit,
    openPractice: (PracticeMode) -> Unit,
    onRunDiagnostic: () -> Unit = {},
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

    var showAiNeededDialog by remember { mutableStateOf(false) }
    var showPhotoSourceSheet by remember { mutableStateOf(false) }
    var showNewNotebookSheet by remember { mutableStateOf(false) }

    val states by remember { host.learning.observeStates() }.collectAsStateWithLifecycle(initialValue = emptyMap())
    val dueCards by remember { host.db.cards().observeDueCount(System.currentTimeMillis()) }.collectAsStateWithLifecycle(initialValue = 0)
    val recent by produceState<List<NotebookMeta>?>(null, resumeTick) {
        value = withContext(Dispatchers.IO) { books.store.list().take(8) }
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

    val now = remember(states) { System.currentTimeMillis() }
    val grade = host.settings.learnerGrade()
    val gradeTopics = remember(grade) { Curriculum.forGrade(grade) }

    val testedStates = remember(gradeTopics, states, now) {
        gradeTopics.mapNotNull { t -> states[t.id]?.takeIf { it.attempts > 0 }?.let { t to it } }
    }
    val overallProgress = remember(testedStates, now) {
        if (testedStates.isEmpty()) 0f
        else testedStates.map { Mastery.decayed(it.second, now) }.average().toFloat()
    }
    val mastered = gradeTopics.count { Mastery.status(states[it.id], now) == TopicStatus.MASTERED }
    val learning = gradeTopics.count { Mastery.status(states[it.id], now) == TopicStatus.LEARNING }
    val gaps = gradeTopics.count { Mastery.status(states[it.id], now) == TopicStatus.GAP }
    val unknown = (gradeTopics.size - mastered - learning - gaps).coerceAtLeast(0)

    val focusTopics = remember(gradeTopics, states, now) {
        gradeTopics
            .filter { it.generators.isNotEmpty() }
            .mapNotNull { t ->
                val st = states[t.id]?.takeIf { it.attempts > 0 } ?: return@mapNotNull null
                val status = Mastery.status(st, now)
                if (status == TopicStatus.GAP || status == TopicStatus.LEARNING) {
                    Triple(t, Mastery.decayed(st, now).toFloat(), status)
                } else {
                    null
                }
            }
            .sortedBy { it.second }
            .take(5)
    }

    val planSummary = remember(planPreview) { buildPlanSummary(planPreview) }

    Box(
        Modifier
            .fillMaxSize()
            .paperBackdrop(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 14.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            // 1. Шапка с живым маскотом и одной кнопкой настроек
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MascotIcon(sizeDp = 40.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Привет!",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                        if (activeDays > 0) "Занятий в этом месяце: $activeDays ${ruPlural(activeDays, "день", "дня", "дней")}"
                        else "Твой тренер по математике",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RoundIconButton(R.drawable.ic_tune, "Настройки") { go(MainActivity.SCREEN_SETTINGS) }
            }

            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            // 2. Главный фокус: HeroCard «Тренировка дня»
            HeroCard(
                title = "Тренировка дня",
                subtitle = planSummary,
                ctaText = "Начать · 5 мин",
                ctaIcon = R.drawable.ic_arrow,
                progress = overallProgress,
                onCta = { openPractice(PracticeMode.DailySession) },
            )

            // 3. Что подтянуть (или приглашение в мини-проверку, если карта пустая)
            if (focusTopics.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader("Что подтянуть", action = "Вся карта", onAction = { go(MainActivity.SCREEN_MAP) })
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(end = 4.dp),
                    ) {
                        items(focusTopics, key = { it.first.id }) { (topic, p, status) ->
                            TopicFocusCard(
                                title = topic.title,
                                p = p,
                                status = status,
                                onClick = { openPractice(PracticeMode.SingleTopic(topic.id)) },
                            )
                        }
                    }
                }
            } else if (testedStates.isEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .glass(RoundedCornerShape(24.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Карта знаний пока пустая. Мини-проверка за 3 минуты покажет, с чего лучше начать.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SoftButton("Пройти мини-проверку", Modifier.fillMaxWidth(), icon = R.drawable.ic_target, onClick = onRunDiagnostic)
                }
            }

            // 4. Две плитки действий: проверка решения по фото и карта знаний
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionTile(
                    icon = R.drawable.ic_camera,
                    title = "Фото решения",
                    caption = "Сфоткай тетрадь — найду ошибку",
                    tint = Brand.Accent,
                    tintSoft = Brand.AccentSoft,
                    badge = if (aiReady) null else "нужен ИИ",
                    onClick = {
                        if (aiReady) showPhotoSourceSheet = true
                        else showAiNeededDialog = true
                    },
                    modifier = Modifier.weight(1f),
                )
                ActionTile(
                    icon = R.drawable.ic_chart,
                    title = "Карта знаний",
                    caption = "${testedStates.size} из ${gradeTopics.size} тем проверено",
                    tint = Brand.Ok,
                    tintSoft = Brand.OkSoft,
                    onClick = { go(MainActivity.SCREEN_MAP) },
                    modifier = Modifier.weight(1f),
                )
            }

            // 5. Прогресс — одна шкала MasteryBar без навязчивых карточек «0 / 0 / 8»
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader("Прогресс", action = "Задача по коду", onAction = {
                    codeInput = ""
                    codeError = null
                    showCodeDialog = true
                })
                Column(
                    Modifier
                        .fillMaxWidth()
                        .glass(RoundedCornerShape(24.dp))
                        .padding(18.dp),
                ) {
                    MasteryBar(mastered = mastered, learning = learning, gaps = gaps, unknown = unknown)
                }
            }

            // 6. Карточки к повторению (только если есть)
            if (dueCards > 0) {
                val cardSource = remember { MutableInteractionSource() }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .pressable(cardSource)
                        .glass(RoundedCornerShape(22.dp))
                        .clickable(interactionSource = cardSource, indication = ripple()) { go(MainActivity.SCREEN_REVIEW) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Brand.TheorySoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.ic_cards), contentDescription = null, tint = Brand.Theory, modifier = Modifier.size(20.dp))
                    }
                    Text(
                        "Повторить карточки · $dueCards",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Icon(painterResource(R.drawable.ic_chevron), contentDescription = null, tint = Brand.InkSoft, modifier = Modifier.size(18.dp))
                }
            }

            // 7. Тетради — горизонтальная полка со стилизованными страницами
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(
                    title = "Тетради",
                    action = "Все",
                    onAction = { go(MainActivity.SCREEN_NOTEBOOKS) },
                    trailing = {
                        RoundIconButton(R.drawable.ic_search, "Поиск") { go(MainActivity.SCREEN_SEARCH) }
                    },
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(end = 4.dp),
                ) {
                    item(key = "new_notebook") {
                        NewNotebookShelfCard(onClick = { showNewNotebookSheet = true })
                    }
                    items(recent.orEmpty(), key = { it.id }) { book ->
                        NotebookShelfCard(book = book, onClick = { openNotebook(book.id) })
                    }
                }
                LinkText("История и чистовики") { go(MainActivity.SCREEN_HISTORY) }
            }

            // 8. Наставник поверх приложений (тихая ссылка внизу)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LinkText(if (mentorExpanded) "Свернуть настройки наставника" else "Наставник поверх приложений") {
                    mentorExpanded = !mentorExpanded
                }
                if (mentorExpanded) {
                    MentorStrip(resumeTick, mentorTick, Permissions.overlay(context)) { mentorTick++ }
                }
            }
        }
    }

    // Диалог, если ИИ не подключён при нажатии на «Проверить решение»
    if (showAiNeededDialog) {
        AlertDialog(
            onDismissRequest = { showAiNeededDialog = false },
            title = { Text("Нужно подключить ИИ") },
            text = {
                Text(
                    "Чтобы проверять фотографии рукописных решений, подключи нейросеть в настройках. Тренировки и карта знаний работают полностью офлайн и без ключа.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showAiNeededDialog = false
                    go(MainActivity.SCREEN_SETTINGS)
                }) { Text("Подключить") }
            },
            dismissButton = {
                TextButton(onClick = { showAiNeededDialog = false }) { Text("Позже") }
            },
        )
    }

    // Выбор источника фото для проверки решения
    if (showPhotoSourceSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPhotoSourceSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Brand.Paper,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Проверить решение", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 6.dp))
                SheetActionRow(R.drawable.ic_camera, "Снять камерой", "Сфотографировать страницу тетради") {
                    showPhotoSourceSheet = false
                    photoCheckImporters.camera()
                }
                HorizontalDivider(color = Brand.Line)
                SheetActionRow(R.drawable.ic_image, "Выбрать из галереи", "Загрузить готовое фото решения") {
                    showPhotoSourceSheet = false
                    photoCheckImporters.gallery()
                }
            }
        }
    }

    // Меню создания новой тетради (нажатие на карточку «+ Новая»)
    if (showNewNotebookSheet) {
        ModalBottomSheet(
            onDismissRequest = { showNewNotebookSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Brand.Paper,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Новая тетрадь", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 6.dp))
                SheetActionRow(R.drawable.ic_notebook, "Пустая тетрадь", "Лист в клетку для записей и задач") {
                    showNewNotebookSheet = false
                    openNew { withContext(Dispatchers.IO) { books.store.create(books.defaultTitle(), Paper.GRID).first } }
                }
                HorizontalDivider(color = Brand.Line)
                SheetActionRow(R.drawable.ic_pdf, "Из PDF", "Импортировать учебник или конспект") {
                    showNewNotebookSheet = false
                    notebookImporters.pdf()
                }
                HorizontalDivider(color = Brand.Line)
                SheetActionRow(R.drawable.ic_image, "Из фото", "Выбрать снимки из галереи") {
                    showNewNotebookSheet = false
                    notebookImporters.gallery()
                }
                HorizontalDivider(color = Brand.Line)
                SheetActionRow(R.drawable.ic_camera, "Снять камерой", "Сфотографировать лист прямо сейчас") {
                    showNewNotebookSheet = false
                    notebookImporters.camera()
                }
            }
        }
    }

    // Диалог открытия задачи по коду
    if (showCodeDialog) {
        AlertDialog(
            onDismissRequest = { showCodeDialog = false },
            title = { Text("Задача по коду") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Введите код от учителя или друга, например LINEAR_FUNC-2-10:", style = MaterialTheme.typography.bodySmall)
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

@Composable
private fun NewNotebookShelfCard(onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .width(120.dp)
            .height(150.dp)
            .pressable(source)
            .clip(RoundedCornerShape(22.dp))
            .background(Brand.AccentSoft)
            .clickable(interactionSource = source, indication = ripple(), onClick = onClick)
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Brand.Glass),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_plus), contentDescription = "Новая тетрадь", tint = Brand.Accent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text("Новая", style = MaterialTheme.typography.labelLarge, color = Brand.Accent)
    }
}

@Composable
private fun NotebookShelfCard(book: NotebookMeta, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val lineColor = Brand.Line
    Column(
        modifier = Modifier
            .width(120.dp)
            .height(150.dp)
            .pressable(source)
            .glass(RoundedCornerShape(22.dp))
            .clickable(interactionSource = source, indication = ripple(), onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Мини-лист тетради с тонкими линейками
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(62.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Brand.Paper.copy(alpha = 0.65f)),
        ) {
            val step = size.height / 4f
            for (i in 1..3) {
                val y = step * i
                drawLine(lineColor, Offset(10f, y), Offset(size.width - 10f, y), strokeWidth = 1.5f)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                book.title,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${book.pages.size} стр.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SheetActionRow(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Brand.AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = Brand.Accent, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
