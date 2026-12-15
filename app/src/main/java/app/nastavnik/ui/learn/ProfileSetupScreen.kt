package app.nastavnik.ui.learn

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.data.LearnerGoal
import app.nastavnik.learn.Curriculum
import app.nastavnik.learn.Mastery
import app.nastavnik.learn.TopicState
import app.nastavnik.learn.TopicStatus
import app.nastavnik.ui.Brand
import app.nastavnik.ui.InkButton
import app.nastavnik.ui.ScreenScaffold
import app.nastavnik.ui.SectionCard
import app.nastavnik.ui.SoftButton
import kotlinx.coroutines.launch

private enum class SetupStep { PROFILE, CHOICE, DIAGNOSTIC, RESULT }

private val GRADE_OPTIONS = listOf(
    5 to "5 класс",
    6 to "6 класс",
    7 to "7 класс",
    8 to "8 класс",
    9 to "9 класс",
    10 to "10 класс",
    11 to "11 класс",
    12 to "Студент",
    13 to "Для себя",
)

/**
 * Быстрый старт массовой версии без запросов разрешений и без обязательного ключа ИИ:
 * 1) «Кто ты?» (класс и цель) → 2) «Мини-проверка 3 минуты» / «Пропустить» → 3) Карта знаний → Начать.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileSetupScreen(
    startDiagnosticDirectly: Boolean = false,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()

    val savedGrade = remember { host.settings.learnerGrade().let { if (it == 0) 9 else it } }
    val savedGoal = remember { host.settings.learnerGoal() }

    var grade by remember { mutableIntStateOf(savedGrade) }
    var goal by remember { mutableStateOf(savedGoal) }
    var step by remember { mutableStateOf(if (startDiagnosticDirectly) SetupStep.DIAGNOSTIC else SetupStep.PROFILE) }
    var diagnosticResults by remember { mutableStateOf<List<TopicState>>(emptyList()) }

    fun saveProfile(markDone: Boolean) {
        host.settings.setLearnerGrade(grade)
        host.settings.setLearnerGoal(goal)
        if (markDone) host.settings.setProfileDone(true)
    }

    if (step == SetupStep.DIAGNOSTIC) {
        PracticeScreen(
            mode = PracticeMode.DiagnosticRun(
                grade = grade,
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

    ScreenScaffold(
        title = when (step) {
            SetupStep.PROFILE -> "Добро пожаловать"
            SetupStep.CHOICE -> "Мини-проверка"
            SetupStep.RESULT -> "Вот твоя карта"
            SetupStep.DIAGNOSTIC -> ""
        },
        onBack = if (step == SetupStep.CHOICE) { { step = SetupStep.PROFILE } } else null,
    ) {
        when (step) {
            SetupStep.PROFILE -> {
                Text(
                    "Наставник находит точные причины ошибок в математике и подбирает короткие тренировки — работает сразу, даже без интернета.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                SectionCard("Кто ты?") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GRADE_OPTIONS.forEach { (g, label) ->
                            SelectChip(
                                text = label,
                                selected = grade == g,
                                onClick = {
                                    grade = g
                                    goal = when (g) {
                                        9 -> LearnerGoal.OGE
                                        10, 11 -> LearnerGoal.EGE
                                        12 -> LearnerGoal.UNI
                                        else -> LearnerGoal.NONE
                                    }
                                },
                            )
                        }
                    }
                }

                SectionCard("Твоя цель") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LearnerGoal.entries.forEach { item ->
                            SelectChip(
                                text = item.label,
                                selected = goal == item,
                                onClick = { goal = item },
                            )
                        }
                    }
                }

                InkButton(
                    text = "Продолжить",
                    modifier = Modifier.fillMaxWidth(),
                    icon = R.drawable.ic_arrow,
                    onClick = {
                        saveProfile(markDone = false)
                        step = SetupStep.CHOICE
                    },
                )
            }

            SetupStep.CHOICE -> {
                SectionCard("Узнаем твой уровень за 3 минуты") {
                    Text(
                        "Реши до 8 коротких задач по твоей программе. Наставник построит персональную карту знаний и сразу покажет, какие темы стоит укрепить.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        "Без оценок, таймера и регистрации. Можно пропустить и начать с «Тренировки дня».",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                InkButton(
                    text = "Пройти мини-проверку · 3 мин",
                    modifier = Modifier.fillMaxWidth(),
                    icon = R.drawable.ic_target,
                    onClick = { step = SetupStep.DIAGNOSTIC },
                )
                SoftButton(
                    text = "Пропустить",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        saveProfile(markDone = true)
                        onDone()
                    },
                )
            }

            SetupStep.RESULT -> {
                val now = System.currentTimeMillis()
                val mastered = diagnosticResults.count { Mastery.status(it, now) == TopicStatus.MASTERED }
                val learning = diagnosticResults.count { Mastery.status(it, now) == TopicStatus.LEARNING }
                val gaps = diagnosticResults
                    .filter { Mastery.status(it, now) == TopicStatus.GAP }
                    .sortedBy { it.p }

                SectionCard("Результат мини-проверки") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ResultStatChip("Освоено", mastered, Brand.Ok, Brand.OkSoft, Modifier.weight(1f))
                        ResultStatChip("В процессе", learning, Brand.Theory, Brand.TheorySoft, Modifier.weight(1f))
                        ResultStatChip("Пробелы", gaps.size, Brand.Error, Brand.ErrorSoft, Modifier.weight(1f))
                    }
                }

                SectionCard("С чего начнём") {
                    if (gaps.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Brand.Ok, modifier = Modifier.size(22.dp))
                            Text(
                                "Отличная база! Пробелов на старте не нашли — будем постепенно переходить к более сложным задачам.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    } else {
                        Text(
                            "Главные темы для закрепления:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        gaps.take(3).forEach { st ->
                            val title = Curriculum.get(st.topicId)?.title ?: st.topicId
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(painterResource(R.drawable.ic_target), contentDescription = null, tint = Brand.Error, modifier = Modifier.size(18.dp))
                                Text(title, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }

                InkButton(
                    text = "Начать",
                    modifier = Modifier.fillMaxWidth(),
                    icon = R.drawable.ic_arrow,
                    onClick = {
                        saveProfile(markDone = true)
                        onDone()
                    },
                )
            }

            SetupStep.DIAGNOSTIC -> Unit
        }
    }
}

@Composable
internal fun SelectChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) Brand.Accent else Brand.Glass
    val fg = if (selected) Brand.OnAccent else MaterialTheme.colorScheme.onSurface
    val borderColor = if (selected) Brand.Accent else Brand.Line
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

@Composable
internal fun ResultStatChip(
    label: String,
    count: Int,
    accent: androidx.compose.ui.graphics.Color,
    bg: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Text(count.toString(), style = MaterialTheme.typography.headlineSmall, color = accent)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
