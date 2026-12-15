package app.nastavnik.ui.mass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.ai.Prompts
import app.nastavnik.app
import app.nastavnik.learn.ProgramRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Вкладка «Я» массовой редакции («Тихая полка»):
 * класс с быстрым изменением, карточки для повторения, карта знаний, история разборов, чистовики и настройки.
 */
@Composable
fun MeScreen(
    resumeTick: Int,
    onOpenReview: () -> Unit,
    onOpenMap: () -> Unit,
    onOpenCoachHistory: () -> Unit,
    onOpenCleanHistory: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()
    val mc = MassColors.current

    val settings by remember { host.settings.flow() }.collectAsStateWithLifecycle(initialValue = host.settings.load())
    val progState by host.programs.flow.collectAsStateWithLifecycle()
    val grade = Prompts.effectiveMassGrade(settings.learnerGrade)
    val summary = remember(progState, grade) { host.programs.shortProgramSummary(grade) }

    var dueCards by remember { mutableIntStateOf(0) }
    var coachCount by remember { mutableIntStateOf(0) }
    var showGradeSheet by remember { mutableStateOf(false) }

    LaunchedEffect(resumeTick) {
        withContext(Dispatchers.IO) {
            dueCards = runCatching { host.db.cards().dueCount(System.currentTimeMillis()) }.getOrDefault(0)
            coachCount = runCatching {
                host.db.conversations().all().count { it.subject.startsWith("coach:") }
            }.getOrDefault(0)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(mc.bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Я",
                style = MaterialTheme.typography.displaySmall,
                color = mc.ink,
            )

            // Карточка профиля (класс + учебники + «Изменить»)
            MassCard(
                onClick = { showGradeSheet = true },
                contentPadding = PaddingValues(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = ProgramRepo.gradeFullLabel(grade),
                            style = MaterialTheme.typography.titleLarge,
                            color = mc.ink,
                        )
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.inkSoft,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    MassButton(
                        text = "Изменить",
                        onClick = { showGradeSheet = true },
                        kind = MassButtonKind.Text,
                        size = MassButtonSize.Medium,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MassListRow(
                    title = "Повторение карточек",
                    subtitle = if (dueCards > 0) "К повторению сегодня: $dueCards" else "Определения, правила и формулы из конспектов",
                    icon = R.drawable.ic_cards,
                    iconTint = mc.warning,
                    iconBg = mc.warningSoft,
                    badgeText = if (dueCards > 0) dueCards.toString() else null,
                    badgeBg = mc.warningSoft,
                    badgeFg = mc.warning,
                    onClick = onOpenReview,
                )

                MassListRow(
                    title = "Карта знаний",
                    subtitle = "Освоенные темы и пробелы по математике",
                    icon = R.drawable.ic_chart,
                    iconTint = mc.accentText,
                    iconBg = mc.accentSoft,
                    onClick = onOpenMap,
                )

                MassListRow(
                    title = "История разборов",
                    subtitle = if (coachCount > 0) "Сохранённых диалогов: $coachCount" else "Прошлые разборы заданий с наставником",
                    icon = R.drawable.ic_bulb,
                    iconTint = mc.accentText,
                    iconBg = mc.surfaceAlt,
                    onClick = onOpenCoachHistory,
                )

                MassListRow(
                    title = "Чистовики",
                    subtitle = "Оформленные конспекты и PDF по снимкам тетрадей",
                    icon = R.drawable.ic_history,
                    iconTint = mc.inkSoft,
                    iconBg = mc.surfaceAlt,
                    onClick = onOpenCleanHistory,
                )

                MassListRow(
                    title = "Настройки",
                    subtitle = "Класс, ИИ-наставник, тема, размер текста и резервная копия",
                    icon = R.drawable.ic_tune,
                    iconTint = mc.inkSoft,
                    iconBg = mc.surfaceAlt,
                    onClick = onOpenSettings,
                )
            }

            Spacer(Modifier.navigationBarsPadding().height(92.dp))
        }
    }

    if (showGradeSheet) {
        GradePickerSheet(
            currentGrade = grade,
            onSelect = { newGrade ->
                host.settings.setLearnerGrade(newGrade)
                scope.launch(Dispatchers.IO) {
                    host.programs.ensureDefaultsForGrade(newGrade)
                }
                showGradeSheet = false
            },
            onDismiss = { showGradeSheet = false },
        )
    }
}
