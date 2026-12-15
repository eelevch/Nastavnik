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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import app.nastavnik.app
import app.nastavnik.ink.NotebookMeta
import app.nastavnik.ink.Paper
import app.nastavnik.learn.Curriculum
import app.nastavnik.learn.LearningRepo
import app.nastavnik.learn.Mastery
import app.nastavnik.learn.PlanReason
import app.nastavnik.learn.PlannedItem
import app.nastavnik.learn.ProgramRepo
import app.nastavnik.learn.TheoryCard
import app.nastavnik.learn.TopicStatus
import app.nastavnik.learn.TopicTheory
import app.nastavnik.math.Misconception
import app.nastavnik.math.TaskBank
import app.nastavnik.program.SchoolSubject
import app.nastavnik.study.Homeworks
import app.nastavnik.study.ruPlural
import app.nastavnik.ui.Brand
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
import java.util.Calendar

/**
 * Карманный AI-коуч для телефона в массовой редакции:
 * - привязан к выбранному школьному учебнику ФПУ (текущей главе) или материалам экспериментального курса;
 * - закреплённая внизу панель ИИ-коуча для честного пошагового выполнения ДЗ и проверки фото черновиков;
 * - урок по программе с «Сутью за 30 секунд», живыми графиками с ползунками и единым учебным хабом.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MassPhoneHomeScreen(
    resumeTick: Int,
    go: (String) -> Unit,
    openNotebook: (Long) -> Unit,
    openPractice: (PracticeMode) -> Unit,
    openProgram: (SchoolSubject?) -> Unit,
    openLab: (String) -> Unit,
    openCoach: (SchoolSubject?, String?, Uri?) -> Unit,
    onRunDiagnostic: () -> Unit = {},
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

    var showCodeDialog by remember { mutableStateOf(false) }
    var codeInput by remember { mutableStateOf("") }
    var codeError by remember { mutableStateOf<String?>(null) }

    var showCoachPhotoSheet by remember { mutableStateOf(false) }
    var showNewMaterialSheet by remember { mutableStateOf(false) }
    var activeTheory by remember { mutableStateOf<TheoryCard?>(null) }

    val states by remember { host.learning.observeStates() }.collectAsStateWithLifecycle(initialValue = emptyMap())
    val dueCards by remember { host.db.cards().observeDueCount(System.currentTimeMillis()) }.collectAsStateWithLifecycle(initialValue = 0)
    val hwVersion by Homeworks.version.collectAsStateWithLifecycle()

    val recentNotebooks by produceState<List<NotebookMeta>>(emptyList(), resumeTick, progState) {
        value = withContext(Dispatchers.IO) { books.store.list().take(8) }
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
    val lastMcByTopic by produceState<Map<String, Misconception>>(emptyMap(), resumeTick, states) {
        value = host.learning.lastMisconceptionByTopic()
    }
    val planPreview by produceState<List<PlannedItem>>(emptyList(), resumeTick, states, progState, grade) {
        value = host.learning.planSession()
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

    val coachPhotoImporters = rememberImporters(
        onImages = { uris ->
            val first = uris.firstOrNull() ?: return@rememberImporters
            openCoach(host.programs.primaryMathSubject(grade), null, first)
        },
        onPdf = { _ -> },
    )
    val notebookImporters = rememberImporters(
        onImages = { uris -> openNewNotebook { books.importImages(uris) } },
        onPdf = { uri -> openNewNotebook { books.importPdf(uri) } },
    )

    val now = remember(states, resumeTick) { System.currentTimeMillis() }
    val greeting = remember(resumeTick) { greetingForHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
    val todayWeekday = remember(resumeTick) { (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) + 5) % 7 }

    val gradeTopics = remember(grade) { Curriculum.forGrade(grade) }
    val testedStates = remember(gradeTopics, states) {
        gradeTopics.mapNotNull { t -> states[t.id]?.takeIf { it.attempts > 0 }?.let { t to it } }
    }
    val focusTopics = remember(gradeTopics, states, now) {
        gradeTopics
            .filter { it.generators.isNotEmpty() }
            .mapNotNull { t ->
                val st = states[t.id]?.takeIf { it.attempts > 0 } ?: return@mapNotNull null
                val status = Mastery.status(st, now)
                if (status == TopicStatus.GAP || status == TopicStatus.LEARNING) {
                    Triple(t, Mastery.decayed(st, now).toFloat(), status)
                } else null
            }
            .sortedBy { it.second }
            .take(5)
    }

    val mathFocus = remember(progState, grade) { host.programs.activeMathFocus(grade) }
    val programSummary = remember(progState, grade) { host.programs.shortProgramSummary(grade) }
    val activeChapterTopic = remember(progState, grade) { host.programs.activeChapterPracticeTopic(grade) }
    val featuredTheory = remember(activeChapterTopic, planPreview) {
        activeChapterTopic?.id?.let { TopicTheory.get(it) }
            ?: planPreview.firstNotNullOfOrNull { TopicTheory.get(it.topicId) }
    }

    val dailyGoal = LearningRepo.DEFAULT_SESSION_SIZE
    val shownToday = attemptsToday.coerceAtMost(dailyGoal)
    val dailyProgress = (attemptsToday.toFloat() / dailyGoal).coerceIn(0f, 1f)
    val heroSubtitle = remember(attemptsToday, dailyGoal, mathFocus, planPreview) {
        if (attemptsToday >= dailyGoal) {
            "Дневной план выполнен — закрепляй главы в своём ритме."
        } else if (mathFocus != null) {
            val (book, ch) = mathFocus
            "${ProgramRepo.primaryAuthorLabel(book)} · ${ch.number}: ${ch.title}"
        } else {
            buildPlanSummary(planPreview)
        }
    }
    val heroCta = when {
        attemptsToday >= dailyGoal -> "Ещё 5 минут"
        attemptsToday > 0 -> "Продолжить урок"
        else -> "Начать урок · 5 мин"
    }

    activeTheory?.let { card ->
        TheoryBottomSheet(
            card = card,
            onDismiss = { activeTheory = null },
            onOpenLab = openLab,
            onPracticeTopic = { tid -> openPractice(PracticeMode.SingleTopic(tid)) },
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .paperBackdrop(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Прокручиваемая лента карманного AI-коуча
        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 14.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // 1. Шапка: приветствие + ритм недели + настройки
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MascotIcon(sizeDp = 42.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        greeting,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                    WeekDots(active = activeWeekdays, today = todayWeekday)
                }
                RoundIconButton(R.drawable.ic_tune, "Настройки") { go(MainActivity.SCREEN_SETTINGS) }
            }

            // Плашка школьной программы ученика (учебники ФПУ или экспериментальный курс)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brand.Glass)
                    .border(1.dp, Brand.Line, RoundedCornerShape(18.dp))
                    .clickable { openProgram(null) }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Brand.AccentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_book), contentDescription = null, tint = Brand.Accent, modifier = Modifier.size(17.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "Моя школьная программа",
                        style = MaterialTheme.typography.labelSmall,
                        color = Brand.InkSoft,
                    )
                    Text(
                        programSummary,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text("Учебники", style = MaterialTheme.typography.labelMedium, color = Brand.Accent)
                Icon(painterResource(R.drawable.ic_chevron), contentDescription = null, tint = Brand.Accent, modifier = Modifier.size(16.dp))
            }

            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            // 2. Главная карточка: Урок по твоей программе + быстрые таблетки «Суть 30 сек» и «Сменить главу»
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HeroCard(
                    title = "Урок по программе",
                    subtitle = heroSubtitle,
                    ctaText = heroCta,
                    ctaIcon = R.drawable.ic_arrow,
                    progress = dailyProgress,
                    ringLabel = "$shownToday/$dailyGoal",
                    onCta = { openPractice(PracticeMode.DailySession) },
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (featuredTheory != null) {
                        QuickPillButton(
                            icon = R.drawable.ic_bulb,
                            text = "Суть · 30 сек: ${featuredTheory.title}",
                            modifier = Modifier.weight(1f),
                            onClick = { activeTheory = featuredTheory },
                        )
                    }
                    QuickPillButton(
                        icon = R.drawable.ic_book,
                        text = "Глава",
                        onClick = { openProgram(host.programs.primaryMathSubject(grade)) },
                    )
                }
            }

            // 3. Интерактивные живые графики и чертежи с ползунками (0 ₽, офлайн)
            Column(
                Modifier
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(24.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Brand.AccentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(painterResource(R.drawable.ic_axes), contentDescription = null, tint = Brand.Accent, modifier = Modifier.size(20.dp))
                        }
                        Column {
                            Text("Живые графики и чертежи", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                            Text("Двигай коэффициенты ползунками и понимай глазами", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MATH_LABS.forEach { lab ->
                        QuickPillButton(
                            icon = if (lab.id == "triangle") R.drawable.ic_triangle else R.drawable.ic_axes,
                            text = lab.shortTitle,
                            onClick = { openLab(lab.id) },
                        )
                    }
                }
            }

            // 4. Что подтянуть (или приглашение в 3-минутную мини-проверку)
            if (focusTopics.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader("Что подтянуть", action = "Вся карта", onAction = { go(MainActivity.SCREEN_MAP) })
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(end = 4.dp),
                    ) {
                        items(focusTopics, key = { it.first.id }) { (topic, _, status) ->
                            val mc = lastMcByTopic[topic.id]
                            val detail = mc?.let {
                                "Ошибка: " + it.title.replaceFirstChar { c -> c.lowercase() }
                            } ?: if (status == TopicStatus.GAP) {
                                "5 задач на закрепление"
                            } else {
                                "Довести до уверенности"
                            }
                            TopicFocusCard(
                                title = topic.title,
                                status = status,
                                detail = detail,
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
                        "Пройди 3-минутную мини-проверку без оценок — Наставник найдёт точные пробелы прошлых классов.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SoftButton("Пройти мини-проверку", Modifier.fillMaxWidth(), icon = R.drawable.ic_target, onClick = onRunDiagnostic)
                }
            }

            // 5. Единый учебный хаб 2×2: Домашка, Карта знаний, Карточки, Материалы и тетради
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader("Учёба и материалы")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile(
                        icon = R.drawable.ic_book,
                        title = "Домашка",
                        caption = if (openHomeworksCount > 0) "В работе: $openHomeworksCount ДЗ" else "По номерам из PDF учебника",
                        tint = Brand.Accent,
                        tintSoft = Brand.AccentSoft,
                        badge = if (openHomeworksCount > 0) "$openHomeworksCount" else null,
                        onClick = { go(MainActivity.SCREEN_HOMEWORK) },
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
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile(
                        icon = R.drawable.ic_cards,
                        title = "Карточки",
                        caption = if (dueCards > 0) "Повторить сейчас: $dueCards" else "Интервальное повторение",
                        tint = Brand.Theory,
                        tintSoft = Brand.TheorySoft,
                        badge = if (dueCards > 0) "$dueCards" else null,
                        onClick = { go(MainActivity.SCREEN_REVIEW) },
                        modifier = Modifier.weight(1f),
                    )
                    ActionTile(
                        icon = R.drawable.ic_notebook,
                        title = "Конспекты",
                        caption = if (recentNotebooks.isNotEmpty()) "${recentNotebooks.size} тетр. и листов" else "Фото с уроков и PDF",
                        tint = Brand.Accent,
                        tintSoft = Brand.AccentSoft,
                        onClick = { go(MainActivity.SCREEN_NOTEBOOKS) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // 6. Полка конспектов и загруженных материалов уроков
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = "Недавние листы и материалы",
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
                    item(key = "new_material") {
                        NewNotebookShelfCard(label = "Добавить", onClick = { showNewMaterialSheet = true })
                    }
                    items(recentNotebooks, key = { it.id }) { book ->
                        NotebookShelfCard(book = book, onClick = { openNotebook(book.id) })
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LinkText("Ввести код задачи от учителя") {
                    codeInput = ""
                    codeError = null
                    showCodeDialog = true
                }
                LinkText("Чистовики") { go(MainActivity.SCREEN_HISTORY) }
            }
        }

        // Нижняя закреплённая панель карманного AI-Коуча (всегда под большим пальцем)
        BottomBar {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CoachQuickLaunchChip(R.drawable.ic_camera, "Фото ДЗ / черновика") {
                    showCoachPhotoSheet = true
                }
                CoachQuickLaunchChip(R.drawable.ic_book, "Разобрать № из учебника") {
                    val mathSubj = host.programs.primaryMathSubject(grade)
                    val bookTag = mathFocus?.first?.let { ProgramRepo.primaryAuthorLabel(it) } ?: mathSubj.title
                    openCoach(mathSubj, "Помоги разобрать задачу из учебника ($bookTag) по шагам без готового ответа: № ", null)
                }
                CoachQuickLaunchChip(R.drawable.ic_bulb, "Объясни главу") {
                    val mathSubj = host.programs.primaryMathSubject(grade)
                    val chTitle = mathFocus?.second?.title ?: "текущую тему"
                    openCoach(mathSubj, "Объясни тему «$chTitle» на пальцах и проверь меня одним простым вопросом.", null)
                }
            }

            val barSource = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .pressable(barSource)
                    .clip(CircleShape)
                    .background(Brand.Glass)
                    .border(1.2.dp, Brand.Accent.copy(alpha = 0.45f), CircleShape)
                    .clickable(interactionSource = barSource, indication = ripple()) {
                        openCoach(host.programs.primaryMathSubject(grade), null, null)
                    }
                    .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Brand.AccentSoft)
                        .clickable { showCoachPhotoSheet = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_camera), contentDescription = "Сфоткать ДЗ", tint = Brand.Accent, modifier = Modifier.size(19.dp))
                }
                Text(
                    "Спроси ИИ-коуча по ДЗ (без списывания)…",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Brand.InkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Brand.Accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_sparkle), contentDescription = "Открыть коуч", tint = Brand.OnAccent, modifier = Modifier.size(18.dp))
                }
            }
        }
    }

    if (showCoachPhotoSheet) {
        ModalBottomSheet(
            onDismissRequest = { showCoachPhotoSheet = false },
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
                Text("Разобрать ДЗ или черновик по фото", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 6.dp))
                SheetActionRow(R.drawable.ic_camera, "Снять камерой", "Условие задачи из учебника или твой рукописный черновик") {
                    showCoachPhotoSheet = false
                    coachPhotoImporters.camera()
                }
                HorizontalDivider(color = Brand.Line)
                SheetActionRow(R.drawable.ic_image, "Выбрать из галереи", "Готовый снимок страницы или распечатки") {
                    showCoachPhotoSheet = false
                    coachPhotoImporters.gallery()
                }
            }
        }
    }

    if (showNewMaterialSheet) {
        ModalBottomSheet(
            onDismissRequest = { showNewMaterialSheet = false },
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
                Text("Новый конспект или материал", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 6.dp))
                SheetActionRow(R.drawable.ic_notebook, "Чистый лист в клетку", "Решать задачи и делать заметки") {
                    showNewMaterialSheet = false
                    openNewNotebook { withContext(Dispatchers.IO) { books.store.create(books.defaultTitle(), Paper.GRID).first } }
                }
                HorizontalDivider(color = Brand.Line)
                SheetActionRow(R.drawable.ic_pdf, "Импортировать PDF", "Распечатка с урока, конспект или задачник") {
                    showNewMaterialSheet = false
                    notebookImporters.pdf()
                }
                HorizontalDivider(color = Brand.Line)
                SheetActionRow(R.drawable.ic_camera, "Снять доску / тетрадь", "Сфотографировать материалы с урока") {
                    showNewMaterialSheet = false
                    notebookImporters.camera()
                }
                HorizontalDivider(color = Brand.Line)
                SheetActionRow(R.drawable.ic_image, "Из галереи", "Выбрать сохранённые снимки") {
                    showNewMaterialSheet = false
                    notebookImporters.gallery()
                }
            }
        }
    }

    if (showCodeDialog) {
        AlertDialog(
            onDismissRequest = { showCodeDialog = false },
            title = { Text("Задача по коду") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Введите код от учителя или одноклассника:", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it; codeError = null },
                        singleLine = true,
                        isError = codeError != null,
                        supportingText = codeError?.let { msg -> { Text(msg) } },
                        placeholder = { Text("Например, LIN_EQ-2-…") },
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
private fun QuickPillButton(
    icon: Int,
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(Brand.Glass)
            .border(1.dp, Brand.Line, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Brand.Accent, modifier = Modifier.size(16.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CoachQuickLaunchChip(icon: Int, text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Brand.AccentSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Brand.Accent, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = Brand.Accent)
    }
}

internal fun greetingForHour(hour: Int): String = when (hour) {
    in 5..11 -> "Доброе утро"
    in 12..17 -> "Добрый день"
    in 18..23 -> "Добрый вечер"
    else -> "Доброй ночи"
}

@Composable
internal fun NewNotebookShelfCard(label: String = "Новая", onClick: () -> Unit) {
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
            Icon(painterResource(R.drawable.ic_plus), contentDescription = label, tint = Brand.Accent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = Brand.Accent)
    }
}

@Composable
internal fun NotebookShelfCard(book: NotebookMeta, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val lineColor = Brand.Line
    Column(
        modifier = Modifier
            .width(124.dp)
            .height(150.dp)
            .pressable(source)
            .glass(RoundedCornerShape(22.dp))
            .clickable(interactionSource = source, indication = ripple(), onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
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
                buildString {
                    if (book.subject.isNotBlank()) append("${book.subject} · ")
                    append("${book.pages.size} стр.")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun SheetActionRow(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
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

internal fun buildPlanSummary(items: List<PlannedItem>): String {
    if (items.isEmpty()) return "${LearningRepo.DEFAULT_SESSION_SIZE} задач по твоей программе с разбором ошибок"
    val rechecks = items.count { it.reason == PlanReason.RECHECK }
    val mainTopic = items.firstOrNull { it.reason == PlanReason.WEAK || it.reason == PlanReason.NEW }
        ?.let { Curriculum.get(it.topicId)?.title }
    val mainCount = items.count { it.reason == PlanReason.WEAK || it.reason == PlanReason.NEW }
    val parts = mutableListOf<String>()
    if (rechecks > 0) parts += "$rechecks ${ruPlural(rechecks, "повтор ошибки", "повтора ошибок", "повторов ошибок")}"
    if (mainTopic != null && mainCount > 0) parts += "$mainCount ${ruPlural(mainCount, "задача", "задачи", "задач")}: $mainTopic"
    return if (parts.isEmpty()) "${items.size} задач по твоей программе" else parts.joinToString(" · ")
}
