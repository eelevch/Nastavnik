package app.nastavnik.ui.learn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.BuildConfig
import app.nastavnik.R
import app.nastavnik.ai.CloudAccess
import app.nastavnik.app
import app.nastavnik.data.LearnerGoal
import app.nastavnik.ui.BackupSection
import app.nastavnik.ui.FieldLabel
import app.nastavnik.ui.InAppUpdateBanner
import app.nastavnik.ui.LinkText
import app.nastavnik.ui.ScreenScaffold
import app.nastavnik.ui.SectionCard
import app.nastavnik.ui.Segmented
import app.nastavnik.ui.SoftButton
import app.nastavnik.ui.StatusPill
import app.nastavnik.ui.ThemeMode
import app.nastavnik.ui.UpdateSection
import kotlinx.coroutines.launch
import kotlin.math.abs

private val GRADE_ROWS = listOf(
    listOf(5 to "5 кл", 6 to "6 кл", 7 to "7 кл"),
    listOf(8 to "8 кл", 9 to "9 кл", 10 to "10 кл"),
    listOf(11 to "11 кл", 12 to "Студент", 13 to "Для себя"),
)

private val TEXT_SCALE_OPTIONS = listOf(
    0.92f to "Мельче",
    1f to "Обычный",
    1.12f to "Крупнее",
)

/**
 * Простые и спокойные настройки массовой редакции без перегрузки промтами, голосами и красными баннерами.
 */
@Composable
fun MassSettingsScreen(
    onBack: () -> Unit,
    onAdvanced: (openAi: Boolean) -> Unit,
    onRunDiagnostic: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val repo = host.settings
    val scope = rememberCoroutineScope()
    val s by remember { repo.flow() }.collectAsStateWithLifecycle(initialValue = repo.load())

    var showResetDialog by remember { mutableStateOf(false) }
    var resetNotice by remember { mutableStateOf(false) }

    ScreenScaffold(title = "Настройки", onBack = onBack) {
        InAppUpdateBanner()

        // 1. Профиль ученика (ровная сетка 3×3 + вертикальные цели + мини-проверка)
        SectionCard("Профиль") {
            FieldLabel("Класс или уровень")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GRADE_ROWS.forEach { row ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { (grade, label) ->
                            SelectChip(
                                text = label,
                                selected = s.learnerGrade == grade,
                                modifier = Modifier.weight(1f),
                                onClick = { repo.setLearnerGrade(grade) },
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            FieldLabel("Цель занятий")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LearnerGoal.entries.forEach { goal ->
                    SelectChip(
                        text = goal.label,
                        selected = s.learnerGoal == goal,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { repo.setLearnerGoal(goal) },
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SoftButton(
                text = "Пройти мини-проверку заново",
                modifier = Modifier.fillMaxWidth(),
                icon = R.drawable.ic_refresh,
                onClick = onRunDiagnostic,
            )
        }

        // 2. Оформление: тема и размер текста
        SectionCard("Оформление") {
            FieldLabel("Тема")
            val currentTheme = ThemeMode.entries.firstOrNull { it.name == s.themeMode } ?: ThemeMode.SYSTEM
            Segmented(
                options = listOf(
                    ThemeMode.SYSTEM to ThemeMode.SYSTEM.label,
                    ThemeMode.LIGHT to ThemeMode.LIGHT.label,
                    ThemeMode.DARK to ThemeMode.DARK.label,
                ),
                selected = currentTheme,
            ) { mode ->
                repo.setThemeMode(mode.name)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            FieldLabel("Размер текста")
            val nearestScale = TEXT_SCALE_OPTIONS.minBy { abs(it.first - s.textScale) }.first
            Segmented(
                options = TEXT_SCALE_OPTIONS,
                selected = nearestScale,
            ) { scale ->
                repo.setTextScale(scale)
            }
        }

        // 3. ИИ-наставник (спокойно, без красных баннеров)
        SectionCard("ИИ-наставник") {
            val isGateway = CloudAccess.isGatewayActive(BuildConfig.GATEWAY_URL, true, repo.hasOwnAiConfigured(s))
            val aiReady = repo.notReadyReason(s) == null
            when {
                isGateway -> StatusPill("Подключён автоматически", ok = true)
                aiReady -> {
                    StatusPill("Свой ключ · ${s.provider.shortTitle}", ok = true)
                    LinkText("Настройки подключения") { onAdvanced(true) }
                }
                else -> {
                    Text(
                        "Тренировки, карта знаний и тетради работают без ИИ. Чтобы проверять фото решений, можно подключить свой ключ.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SoftButton(
                        text = "Подключить свой ключ",
                        modifier = Modifier.fillMaxWidth(),
                        icon = R.drawable.ic_sparkle,
                        onClick = { onAdvanced(true) },
                    )
                }
            }
        }

        // 4. Данные: резервная копия и сброс карты знаний
        BackupSection()

        SectionCard("Данные") {
            Text(
                "Если хочешь начать карту знаний с чистого листа, прогресс можно сбросить. Тетради при этом не удаляются.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinkText("Сбросить прогресс карты знаний") { showResetDialog = true }
            if (resetNotice) {
                Text(
                    "Прогресс карты знаний сброшен.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        // 5. Обновления и о приложении
        UpdateSection()

        SectionCard("О приложении") {
            Text(
                "Версия ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                "Профиль, карта знаний и тетради хранятся только на этом устройстве. В сеть уходит лишь то, что ты сам отправляешь ИИ-наставнику.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinkText("Расширенные настройки") { onAdvanced(false) }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Сбросить прогресс карты знаний?") },
            text = {
                Text("История попыток и статусы всех тем очистятся. Ваши тетради и конспекты останутся на месте.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        scope.launch {
                            host.learning.resetProgress()
                            resetNotice = true
                        }
                    },
                ) { Text("Сбросить") }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("Отмена") }
            },
        )
    }
}
