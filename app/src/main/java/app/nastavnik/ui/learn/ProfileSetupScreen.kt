package app.nastavnik.ui.learn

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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.data.LearnerGoal
import app.nastavnik.learn.Curriculum
import app.nastavnik.learn.Mastery
import app.nastavnik.learn.ProgramMode
import app.nastavnik.learn.ProgramRepo
import app.nastavnik.learn.TopicState
import app.nastavnik.learn.TopicStatus
import app.nastavnik.program.ProgramCatalog
import app.nastavnik.program.SchoolSubject
import app.nastavnik.ui.Brand
import app.nastavnik.ui.InkButton
import app.nastavnik.ui.LinkText
import app.nastavnik.ui.MascotIcon
import app.nastavnik.ui.RoundIconButton
import app.nastavnik.ui.Segmented
import app.nastavnik.ui.glass
import app.nastavnik.ui.paperBackdrop
import app.nastavnik.ui.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class SetupStep { PROFILE, GOAL, PROGRAM, CHOICE, DIAGNOSTIC, RESULT }

private data class GradeTileSpec(val grade: Int, val primary: String, val secondary: String)

private val GRADE_TILES = listOf(
    GradeTileSpec(5, "5", "класс"),
    GradeTileSpec(6, "6", "класс"),
    GradeTileSpec(7, "7", "класс"),
    GradeTileSpec(8, "8", "класс"),
    GradeTileSpec(9, "9", "класс"),
    GradeTileSpec(10, "10", "класс"),
    GradeTileSpec(11, "11", "класс"),
    GradeTileSpec(12, "Вуз", "студент"),
    GradeTileSpec(13, "Сам", "для себя"),
)

private data class GoalOptionSpec(
    val goal: LearnerGoal,
    val icon: Int,
    val title: String,
    val caption: String,
)

private val GOAL_OPTIONS = listOf(
    GoalOptionSpec(LearnerGoal.OGE, R.drawable.ic_target, "Подготовка к ОГЭ", "Задания и пробелы по программе 9 класса"),
    GoalOptionSpec(LearnerGoal.EGE, R.drawable.ic_chart, "Подготовка к ЕГЭ", "Профильные темы и типовые ошибки 10–11 класса"),
    GoalOptionSpec(LearnerGoal.NONE, R.drawable.ic_book, "Для школы и понимания", "Разобраться в темах и перестать ошибаться"),
    GoalOptionSpec(LearnerGoal.UNI, R.drawable.ic_sparkle, "Учёба в вузе", "Анализ, линейная алгебра и быстрые тренировки"),
)

/**
 * Пошаговый мастер знакомства для массовой редакции:
 * 1) «В каком ты классе?» (сетка квадратных плиток 3×3 с автопереходом);
 * 2) «Зачем занимаешься?» (строки целей с описанием);
 * 3) Приглашение в 3-минутную мини-проверку (или «Пропустить»);
 * 4) Карта результатов с кольцом прогресса и фокусом старта.
 */
@Composable
fun ProfileSetupScreen(
    startDiagnosticDirectly: Boolean = false,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()

    val savedGrade = remember { host.settings.learnerGrade() }
    val savedGoal = remember { host.settings.learnerGoal() }

    var grade by remember { mutableIntStateOf(savedGrade) }
    var goal by remember { mutableStateOf(savedGoal) }
    var programMode by remember { mutableStateOf(ProgramMode.TEXTBOOK) }
    var selectedMathBookId by remember { mutableStateOf("") }
    var step by remember { mutableStateOf(if (startDiagnosticDirectly) SetupStep.DIAGNOSTIC else SetupStep.PROFILE) }
    var diagnosticResults by remember { mutableStateOf<List<TopicState>>(emptyList()) }

    fun saveProfile(markDone: Boolean) {
        val g = if (grade == 0) 9 else grade
        host.settings.setLearnerGrade(g)
        host.settings.setLearnerGoal(goal)
        host.programs.ensureDefaultsForGrade(g, experimentalAll = programMode == ProgramMode.EXPERIMENTAL)
        if (programMode == ProgramMode.TEXTBOOK && selectedMathBookId.isNotBlank()) {
            host.programs.selectTextbook(host.programs.primaryMathSubject(g), selectedMathBookId)
        }
        if (markDone) host.settings.setProfileDone(true)
    }

    if (step == SetupStep.DIAGNOSTIC) {
        PracticeScreen(
            mode = PracticeMode.DiagnosticRun(
                grade = if (grade == 0) 9 else grade,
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
                if (startDiagnosticDirectly) onDone() else step = SetupStep.CHOICE
            },
        )
        return
    }

    val wizardIndex = when (step) {
        SetupStep.PROFILE -> 0
        SetupStep.GOAL -> 1
        SetupStep.PROGRAM -> 2
        SetupStep.CHOICE -> 3
        else -> 3
    }

    Box(Modifier.fillMaxSize().paperBackdrop(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Верхняя полоса с кнопкой «Назад» и 3 точками прогресса мастера
            if (step != SetupStep.RESULT) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (step == SetupStep.GOAL || step == SetupStep.PROGRAM || step == SetupStep.CHOICE) {
                        RoundIconButton(R.drawable.ic_arrow_back, "Назад") {
                            step = when (step) {
                                SetupStep.CHOICE -> SetupStep.PROGRAM
                                SetupStep.PROGRAM -> SetupStep.GOAL
                                else -> SetupStep.PROFILE
                            }
                        }
                    } else {
                        Spacer(Modifier.size(44.dp))
                    }
                    Row(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        for (i in 0..3) {
                            val active = i <= wizardIndex
                            Box(
                                Modifier
                                    .width(if (i == wizardIndex) 28.dp else 12.dp)
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(if (active) Brand.Accent else Brand.Line),
                            )
                        }
                    }
                    Spacer(Modifier.size(44.dp))
                }

                // Маскот + речевое облако с вопросом шага
                val bubbleText = when (step) {
                    SetupStep.PROFILE -> "Привет! В каком ты классе? Подстрою программу и задачи под твой уровень."
                    SetupStep.GOAL -> "Какая главная цель? Так я расставлю акценты в ДЗ и тренировках."
                    SetupStep.PROGRAM -> "По каким учебникам учитесь в школе? Я буду объяснять темы и помогать с ДЗ строго по твоей программе."
                    SetupStep.CHOICE -> "Хочешь за 3 минуты узнать свои точные пробелы и построить карту знаний?"
                    else -> ""
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MascotIcon(sizeDp = 56.dp)
                    Box(
                        Modifier
                            .weight(1f)
                            .glass(RoundedCornerShape(topStart = 8.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 22.dp))
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(bubbleText, style = MaterialTheme.typography.bodyLarge)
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
                            // Сетка 3×3 квадратных плиток классов
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                GRADE_TILES.chunked(3).forEach { rowItems ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        rowItems.forEach { spec ->
                                            val isSelected = grade == spec.grade
                                            val source = remember { MutableInteractionSource() }
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .aspectRatio(1f)
                                                    .pressable(source)
                                                    .clip(RoundedCornerShape(22.dp))
                                                    .background(if (isSelected) Brand.Accent else Brand.Glass)
                                                    .clickable(
                                                        interactionSource = source,
                                                        indication = ripple(),
                                                        role = Role.RadioButton,
                                                    ) {
                                                        grade = spec.grade
                                                        goal = when (spec.grade) {
                                                            9 -> LearnerGoal.OGE
                                                            10, 11 -> LearnerGoal.EGE
                                                            12 -> LearnerGoal.UNI
                                                            else -> LearnerGoal.NONE
                                                        }
                                                        saveProfile(markDone = false)
                                                        scope.launch {
                                                            delay(150)
                                                            step = SetupStep.GOAL
                                                        }
                                                    }
                                                    .semantics { selected = isSelected },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                                ) {
                                                    Text(
                                                        spec.primary,
                                                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                                        color = if (isSelected) Brand.OnAccent else MaterialTheme.colorScheme.onSurface,
                                                    )
                                                    Text(
                                                        spec.secondary,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = if (isSelected) Brand.OnAccent.copy(alpha = 0.85f) else Brand.InkSoft,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        SetupStep.GOAL -> {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                GOAL_OPTIONS.forEach { opt ->
                                    val isSelected = goal == opt.goal
                                    val source = remember { MutableInteractionSource() }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 68.dp)
                                            .pressable(source)
                                            .clip(RoundedCornerShape(22.dp))
                                            .background(if (isSelected) Brand.AccentSoft else Brand.Glass)
                                            .border(
                                                width = if (isSelected) 1.5.dp else 0.dp,
                                                color = if (isSelected) Brand.Accent else Brand.Glass,
                                                shape = RoundedCornerShape(22.dp),
                                            )
                                            .clickable(
                                                interactionSource = source,
                                                indication = ripple(),
                                                role = Role.RadioButton,
                                            ) {
                                                goal = opt.goal
                                                val effG = if (grade == 0) 9 else grade
                                                val defBook = ProgramCatalog.defaultTextbook(effG, host.programs.primaryMathSubject(effG))
                                                if (selectedMathBookId.isBlank()) selectedMathBookId = defBook?.id.orEmpty()
                                                saveProfile(markDone = false)
                                                scope.launch {
                                                    delay(150)
                                                    step = SetupStep.PROGRAM
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        Box(
                                            Modifier
                                                .size(42.dp)
                                                .clip(CircleShape)
                                                .background(if (isSelected) Brand.Accent else Brand.AccentSoft),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                painterResource(opt.icon),
                                                contentDescription = null,
                                                tint = if (isSelected) Brand.OnAccent else Brand.Accent,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(opt.title, style = MaterialTheme.typography.titleMedium)
                                            Text(opt.caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Icon(painterResource(R.drawable.ic_chevron), contentDescription = null, tint = Brand.InkSoft, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        SetupStep.PROGRAM -> {
                            val effGrade = if (grade == 0) 9 else grade
                            val mathSubject = host.programs.primaryMathSubject(effGrade)
                            val mathBooks = remember(effGrade, mathSubject) {
                                ProgramCatalog.forGradeAndSubject(effGrade, mathSubject)
                            }
                            val chosenId = selectedMathBookId.ifBlank { mathBooks.firstOrNull()?.id.orEmpty() }

                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Segmented(
                                    options = listOf(
                                        ProgramMode.TEXTBOOK to "Учебники ФПУ",
                                        ProgramMode.EXPERIMENTAL to "Своя программа",
                                    ),
                                    selected = programMode,
                                ) { mode ->
                                    programMode = mode
                                }

                                if (programMode == ProgramMode.TEXTBOOK) {
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .glass(RoundedCornerShape(22.dp))
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            "Учебник (${mathSubject.title})",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        )
                                        mathBooks.forEach { book ->
                                            val sel = book.id == chosenId
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .background(if (sel) Brand.AccentSoft else Brand.Paper.copy(alpha = 0.45f))
                                                    .border(1.dp, if (sel) Brand.Accent else Brand.Line, RoundedCornerShape(16.dp))
                                                    .clickable { selectedMathBookId = book.id }
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Icon(
                                                    painterResource(if (sel) R.drawable.ic_check else R.drawable.ic_book),
                                                    contentDescription = null,
                                                    tint = if (sel) Brand.Accent else Brand.InkSoft,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Column(Modifier.weight(1f)) {
                                                    Text(book.title, style = MaterialTheme.typography.titleSmall)
                                                    Text(book.authors, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                        val otherSubjects = SchoolSubject.forGrade(effGrade)
                                            .filter { it != mathSubject }
                                            .take(5)
                                            .mapNotNull { subj ->
                                                ProgramCatalog.defaultTextbook(effGrade, subj)?.let { "${subj.shortTitle}: ${ProgramRepo.primaryAuthorLabel(it)}" }
                                            }
                                        if (otherSubjects.isNotEmpty()) {
                                            Text(
                                                "Остальные предметы (${otherSubjects.joinToString(", ")} и др.) тоже настроены — любого автора и текущую главу можно выбрать в «Моей программе».",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                } else {
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .glass(RoundedCornerShape(22.dp))
                                            .padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            "Экспериментальная или лицейская программа",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        )
                                        Text(
                                            "Фотографируй конспекты, доску или загружай PDF распечаток учителя после уроков — Наставник будет помогать с ДЗ по твоим материалам без готовых ответов для списывания.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                InkButton(
                                    text = "Продолжить",
                                    modifier = Modifier.fillMaxWidth(),
                                    icon = R.drawable.ic_arrow,
                                    onClick = {
                                        selectedMathBookId = chosenId
                                        saveProfile(markDone = false)
                                        step = SetupStep.CHOICE
                                    },
                                )
                            }
                        }

                        SetupStep.CHOICE -> {
                            HeroCard(
                                title = "Мини-проверка · 3 минуты",
                                subtitle = "До 8 коротких задач без оценок и таймера — работает полностью офлайн",
                                ctaText = "Начать проверку",
                                ctaIcon = R.drawable.ic_target,
                                onCta = { step = SetupStep.DIAGNOSTIC },
                            )
                            Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
                                LinkText("Пропустить — начну сразу") {
                                    saveProfile(markDone = true)
                                    onDone()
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
                                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                                )
                                ProgressRing(
                                    progress = avgP,
                                    size = 136.dp,
                                    stroke = 11.dp,
                                    color = if (avgP >= 0.7f) Brand.Ok else Brand.Accent,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("$pct%", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
                                        Text("база", style = MaterialTheme.typography.labelSmall, color = Brand.InkSoft)
                                    }
                                }

                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .glass(RoundedCornerShape(24.dp))
                                        .padding(18.dp),
                                ) {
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
                                        "Отличная база! Пробелов на старте не нашли — будем постепенно переходить к более сложным задачам.",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                }

                                InkButton(
                                    text = "Начать заниматься",
                                    modifier = Modifier.fillMaxWidth(),
                                    icon = R.drawable.ic_arrow,
                                    onClick = {
                                        saveProfile(markDone = true)
                                        onDone()
                                    },
                                )
                            }
                        }

                        SetupStep.DIAGNOSTIC -> Unit
                    }
                }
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
