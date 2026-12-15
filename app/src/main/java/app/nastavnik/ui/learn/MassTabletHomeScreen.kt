package app.nastavnik.ui.learn

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import app.nastavnik.app
import app.nastavnik.ink.NotebookMeta
import app.nastavnik.ink.Paper
import app.nastavnik.learn.Curriculum
import app.nastavnik.learn.LearningRepo
import app.nastavnik.learn.ProgramRepo
import app.nastavnik.learn.TheoryCard
import app.nastavnik.learn.TopicTheory
import app.nastavnik.program.SchoolSubject
import app.nastavnik.study.Homeworks
import app.nastavnik.ui.Brand
import app.nastavnik.ui.InkButton
import app.nastavnik.ui.LinkText
import app.nastavnik.ui.MainActivity
import app.nastavnik.ui.MascotIcon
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
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Студия конспектов со стилусом и учёбы по школьной программе для планшета в массовой редакции:
 * - Левая широкая колонка (~58%): быстрый старт рукописного конспекта, импорт PDF-учебников/листков и фото доски,
 *   решение ДЗ прямо на листе с условием сверху, сетка тетрадей с фильтром по предметам и чистовики;
 * - Правая колонка (~42%): выбранный учебник ФПУ / своя программа, пошаговый ИИ-коуч без списывания,
 *   тренировка по текущей главе, живые графики и карточки повторения.
 */
@Composable
fun MassTabletHomeScreen(
    resumeTick: Int,
    go: (String) -> Unit,
    openNotebook: (Long) -> Unit,
    openPractice: (PracticeMode) -> Unit,
    openProgram: (SchoolSubject?) -> Unit,
    openLab: (String) -> Unit,
    openCoach: (SchoolSubject?, String?, Uri?) -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val books = host.notebooks
    val scope = rememberCoroutineScope()

    val settings by remember { host.settings.flow() }.collectAsStateWithLifecycle(initialValue = host.settings.load())
    val grade = settings.learnerGrade.let { if (it <= 0) 9 else it }
    val progState by host.programs.flow.collectAsStateWithLifecycle()

    LaunchedEffect(grade) {
        host.programs.ensureDefaultsForGrade(grade)
    }

    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var subjectFilter by rememberSaveable { mutableStateOf("all") }
    var activeTheory by remember { mutableStateOf<TheoryCard?>(null) }

    val states by remember { host.learning.observeStates() }.collectAsStateWithLifecycle(initialValue = emptyMap())
    val dueCards by remember { host.db.cards().observeDueCount(System.currentTimeMillis()) }.collectAsStateWithLifecycle(initialValue = 0)
    val hwVersion by Homeworks.version.collectAsStateWithLifecycle()

    val allNotebooks by produceState<List<NotebookMeta>>(emptyList(), resumeTick, progState) {
        value = withContext(Dispatchers.IO) { books.store.list() }
    }
    val openHomeworksCount by produceState(0, resumeTick, hwVersion) {
        value = withContext(Dispatchers.IO) { Homeworks.list(context).count { !it.complete } }
    }
    val attemptsToday by produceState(0, resumeTick, states) {
        value = host.learning.attemptsToday()
    }
    val activeWeekdays by produceState<Set<Int>>(emptySet(), resumeTick, states) {
        value = host.learning.activeWeekdays()
    }

    fun openNewNotebook(create: suspend () -> NotebookMeta?) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val nb = create()
                if (nb != null) openNotebook(nb.id) else error = "Не удалось открыть файл"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Не удалось создать конспект. Проверьте свободное место."
            } finally {
                busy = false
            }
        }
    }

    val importers = rememberImporters(
        onImages = { uris -> openNewNotebook { books.importImages(uris) } },
        onPdf = { uri -> openNewNotebook { books.importPdf(uri) } },
    )
    val coachPhotoImporters = rememberImporters(
        onImages = { uris ->
            val first = uris.firstOrNull() ?: return@rememberImporters
            openCoach(host.programs.primaryMathSubject(grade), null, first)
        },
        onPdf = { _ -> },
    )

    val todayWeekday = remember(resumeTick) { (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) + 5) % 7 }
    val mathFocus = remember(progState, grade) { host.programs.activeMathFocus(grade) }
    val programSummary = remember(progState, grade) { host.programs.shortProgramSummary(grade) }
    val activeChapterTopic = remember(progState, grade) { host.programs.activeChapterPracticeTopic(grade) }
    val featuredTheory = remember(activeChapterTopic) {
        activeChapterTopic?.id?.let { TopicTheory.get(it) } ?: TopicTheory.cards.firstOrNull()
    }
    val gradeTopics = remember(grade) { Curriculum.forGrade(grade) }
    val testedCount = remember(gradeTopics, states) {
        gradeTopics.count { t -> (states[t.id]?.attempts ?: 0) > 0 }
    }

    val availableSubjects = remember(allNotebooks) {
        allNotebooks.mapNotNull { it.subject.trim().takeIf { s -> s.isNotEmpty() } }.distinct()
    }
    val shownNotebooks = remember(allNotebooks, subjectFilter) {
        val filtered = if (subjectFilter == "all") allNotebooks else allNotebooks.filter { it.subject == subjectFilter }
        filtered.take(12)
    }

    val dailyGoal = LearningRepo.DEFAULT_SESSION_SIZE
    val shownToday = attemptsToday.coerceAtMost(dailyGoal)
    val dailyProgress = (attemptsToday.toFloat() / dailyGoal).coerceIn(0f, 1f)

    activeTheory?.let { card ->
        TheoryBottomSheet(
            card = card,
            onDismiss = { activeTheory = null },
            onOpenLab = openLab,
            onPracticeTopic = { tid -> openPractice(PracticeMode.SingleTopic(tid)) },
        )
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .paperBackdrop()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        // ==================== ЛЕВАЯ КОЛОНКА: СТУДИЯ КОНСПЕКТОВ СО СТИЛУСОМ ====================
        Column(
            modifier = Modifier
                .weight(1.3f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MascotIcon(sizeDp = 42.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        "Конспекты и тетради",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                        "Пиши стилусом, загружай PDF учебников и оформляй чистовики с карточками",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RoundIconButton(R.drawable.ic_search, "Поиск по конспектам") { go(MainActivity.SCREEN_SEARCH) }
                RoundIconButton(R.drawable.ic_history, "Чистовики и история") { go(MainActivity.SCREEN_HISTORY) }
            }

            // Панель быстрого создания листа стилусом и загрузки материалов урока
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InkButton(
                    text = "Новый конспект",
                    modifier = Modifier.weight(1.25f),
                    enabled = !busy,
                    icon = R.drawable.ic_pen,
                    onClick = {
                        val defaultSubj = if (subjectFilter != "all") subjectFilter else ""
                        openNewNotebook {
                            withContext(Dispatchers.IO) {
                                books.store.create(books.defaultTitle(), Paper.GRID, subject = defaultSubj).first
                            }
                        }
                    },
                )
                SoftButton(
                    text = "PDF / Листок",
                    modifier = Modifier.weight(1f),
                    icon = R.drawable.ic_pdf,
                    onClick = importers.pdf,
                )
                SoftButton(
                    text = "Фото урока",
                    modifier = Modifier.weight(1f),
                    icon = R.drawable.ic_camera,
                    onClick = importers.camera,
                )
                SoftButton(
                    text = if (openHomeworksCount > 0) "ДЗ ($openHomeworksCount)" else "ДЗ на листе",
                    modifier = Modifier.weight(1f),
                    icon = R.drawable.ic_book,
                    onClick = { go(MainActivity.SCREEN_HOMEWORK) },
                )
            }

            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            // Фильтр по предметам + ссылка на полный каталог тетрадей
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TabletFilterChip("Все (${allNotebooks.size})", selected = subjectFilter == "all") {
                        subjectFilter = "all"
                    }
                    availableSubjects.forEach { subjName ->
                        TabletFilterChip(subjName, selected = subjectFilter == subjName) {
                            subjectFilter = subjName
                        }
                    }
                }
                LinkText("Все папки") { go(MainActivity.SCREEN_NOTEBOOKS) }
            }

            // Сетка тетрадей и материалов курса (по 3 карточки в ряд)
            if (shownNotebooks.isEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .glass(RoundedCornerShape(24.dp))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Создай первый конспект в клетку или загрузи PDF учебника / фото с доски",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "Прямо на странице работает панель Наставника: проверка ошибок на рукописном листе, подсказка следующего шага и оформление чистовика в PDF.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                shownNotebooks.chunked(3).forEach { rowItems ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        rowItems.forEach { nb ->
                            TabletNotebookCard(
                                book = nb,
                                modifier = Modifier.weight(1f),
                                onClick = { openNotebook(nb.id) },
                            )
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // ==================== ПРАВАЯ КОЛОНКА: ШКОЛЬНАЯ ПРОГРАММА, ИИ-КОУЧ И ТРЕНИРОВКИ ====================
        Column(
            modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                WeekDots(active = activeWeekdays, today = todayWeekday)
                RoundIconButton(R.drawable.ic_tune, "Настройки") { go(MainActivity.SCREEN_SETTINGS) }
            }

            // 1. Моя программа и текущий учебник ФПУ / экспериментальный курс
            Column(
                Modifier
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(24.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Моя программа", style = MaterialTheme.typography.labelLarge, color = Brand.Accent)
                    LinkText("Учебники и главы") { openProgram(null) }
                }
                Text(
                    programSummary,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                if (mathFocus != null) {
                    val (book, ch) = mathFocus
                    Text(
                        "Сейчас: ${book.title} → ${ch.number} «${ch.title}»",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        "Экспериментальная программа · добавляй материалы уроков и конспекты",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton(
                        text = "Материалы курса",
                        modifier = Modifier.weight(1f),
                        icon = R.drawable.ic_book,
                        onClick = { openProgram(null) },
                    )
                    if (featuredTheory != null) {
                        SoftButton(
                            text = "Суть · 30 сек",
                            modifier = Modifier.weight(1f),
                            icon = R.drawable.ic_bulb,
                            onClick = { activeTheory = featuredTheory },
                        )
                    }
                }
            }

            // 2. Честный пошаговый ИИ-коуч по ДЗ
            Column(
                Modifier
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(24.dp))
                    .border(1.dp, Brand.Accent.copy(alpha = 0.3f), RoundedCornerShape(24.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Brand.AccentSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.ic_sparkle), contentDescription = null, tint = Brand.Accent, modifier = Modifier.size(20.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Пошаговый ИИ-коуч ДЗ", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                        Text("Помогает решить самому по твоей главе, без ГДЗ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InkButton(
                        text = "Спросить по ДЗ",
                        modifier = Modifier.weight(1.2f),
                        icon = R.drawable.ic_sparkle,
                        onClick = { openCoach(host.programs.primaryMathSubject(grade), null, null) },
                    )
                    SoftButton(
                        text = "Фото листа",
                        modifier = Modifier.weight(0.9f),
                        icon = R.drawable.ic_camera,
                        onClick = coachPhotoImporters.camera,
                    )
                }
            }

            // 3. Тренировка по программе и карта знаний
            HeroCard(
                title = "Тренировка главы",
                subtitle = if (mathFocus != null) "${mathFocus.second.number}: ${mathFocus.second.title}" else "Адаптивные задачи с диагностикой ошибок",
                ctaText = if (attemptsToday > 0) "Продолжить" else "Начать · 5 мин",
                ctaIcon = R.drawable.ic_arrow,
                progress = dailyProgress,
                ringLabel = "$shownToday/$dailyGoal",
                onCta = { openPractice(PracticeMode.DailySession) },
            )

            // 4. Три компактные плитки: Карта знаний, Живые графики, Карточки повторения
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile(
                    icon = R.drawable.ic_chart,
                    title = "Карта знаний",
                    caption = "$testedCount из ${gradeTopics.size} тем",
                    tint = Brand.Ok,
                    tintSoft = Brand.OkSoft,
                    onClick = { go(MainActivity.SCREEN_MAP) },
                    modifier = Modifier.weight(1f),
                )
                ActionTile(
                    icon = R.drawable.ic_axes,
                    title = "Лаборатория",
                    caption = "Графики и Пифагор",
                    tint = Brand.Accent,
                    tintSoft = Brand.AccentSoft,
                    onClick = { openLab("parabola") },
                    modifier = Modifier.weight(1f),
                )
            }

            ActionTile(
                icon = R.drawable.ic_cards,
                title = "Карточки повторения из конспектов и ДЗ",
                caption = if (dueCards > 0) "Готовы к повторению: $dueCards шт." else "Создаются автоматически при сохранении чистовика и ДЗ",
                tint = Brand.Theory,
                tintSoft = Brand.TheorySoft,
                badge = if (dueCards > 0) "$dueCards" else null,
                onClick = { go(MainActivity.SCREEN_REVIEW) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun TabletFilterChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) Brand.Accent else Brand.Glass)
            .border(1.dp, if (selected) Brand.Accent else Brand.Line, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) Brand.OnAccent else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun TabletNotebookCard(
    book: NotebookMeta,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val lineColor = Brand.Line
    val dateLabel = remember(book.updatedAt) {
        SimpleDateFormat("d MMM", Locale.forLanguageTag("ru")).format(Date(book.updatedAt))
    }
    Column(
        modifier = modifier
            .height(168.dp)
            .pressable(source)
            .glass(RoundedCornerShape(22.dp))
            .clickable(interactionSource = source, indication = ripple(), onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(74.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brand.Paper.copy(alpha = 0.72f)),
            ) {
                val step = 18.dp.toPx()
                var gx = step
                while (gx < size.width) {
                    drawLine(lineColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                    gx += step
                }
                var gy = step
                while (gy < size.height) {
                    drawLine(lineColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                    gy += step
                }
            }
            if (book.subject.isNotBlank()) {
                Box(
                    Modifier
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Brand.AccentSoft)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        book.subject,
                        style = MaterialTheme.typography.labelSmall,
                        color = Brand.Accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                book.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${book.pages.size} стр. · $dateLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
