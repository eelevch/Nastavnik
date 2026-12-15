package app.nastavnik.ui.learn

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.BuildConfig
import app.nastavnik.R
import app.nastavnik.ai.AiException
import app.nastavnik.ai.AiProvider
import app.nastavnik.ai.CloudAccess
import app.nastavnik.ai.ModelPresets
import app.nastavnik.app
import app.nastavnik.data.LearnerGoal
import app.nastavnik.ui.BackupSection
import app.nastavnik.ui.FieldLabel
import app.nastavnik.ui.InAppUpdateBanner
import app.nastavnik.ui.InkButton
import app.nastavnik.ui.LinkText
import app.nastavnik.ui.ScreenScaffold
import app.nastavnik.ui.SectionCard
import app.nastavnik.ui.Segmented
import app.nastavnik.ui.SoftButton
import app.nastavnik.ui.StatusPill
import app.nastavnik.ui.ThemeMode
import app.nastavnik.ui.UpdateSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

private val DEVICE_ROLE_OPTIONS = listOf(
    "auto" to "Авто",
    "phone" to "Телефон",
    "tablet" to "Планшет",
)

/**
 * Простые и спокойные настройки массовой редакции:
 * профиль и школьная программа (ФПУ / своя), режим телефона или планшета,
 * подключение бесплатного в РФ без VPN Сбер GigaChat за 1 минуту и резервная копия.
 */
@Composable
fun MassSettingsScreen(
    onBack: () -> Unit,
    onAdvanced: (openAi: Boolean) -> Unit,
    onRunDiagnostic: () -> Unit,
    onOpenProgram: () -> Unit = {},
) {
    val context = LocalContext.current
    val host = context.app
    val repo = host.settings
    val scope = rememberCoroutineScope()
    val s by remember { repo.flow() }.collectAsStateWithLifecycle(initialValue = repo.load())

    var showResetDialog by remember { mutableStateOf(false) }
    var resetNotice by remember { mutableStateOf(false) }

    var gigaKeyInput by rememberSaveable { mutableStateOf("") }
    var gigaConnecting by remember { mutableStateOf(false) }
    var gigaError by remember { mutableStateOf<String?>(null) }
    var gigaSuccess by remember { mutableStateOf(false) }

    var showGatewayEditor by rememberSaveable { mutableStateOf(s.customGatewayUrl.isNotBlank()) }
    var gatewayInput by rememberSaveable(s.customGatewayUrl) { mutableStateOf(s.customGatewayUrl) }

    ScreenScaffold(title = "Настройки", onBack = onBack) {
        InAppUpdateBanner()

        // 1. Профиль и школьная программа ученика
        SectionCard("Профиль и программа") {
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
                                onClick = {
                                    repo.setLearnerGrade(grade)
                                    host.programs.ensureDefaultsForGrade(grade)
                                },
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
                text = "Моя программа и учебники",
                modifier = Modifier.fillMaxWidth(),
                icon = R.drawable.ic_book,
                onClick = onOpenProgram,
            )

            SoftButton(
                text = "Пройти мини-проверку заново",
                modifier = Modifier.fillMaxWidth(),
                icon = R.drawable.ic_refresh,
                onClick = onRunDiagnostic,
            )
        }

        // 2. Оформление и роль устройства (телефон / планшет)
        SectionCard("Оформление и экран") {
            FieldLabel(
                text = "Режим экрана",
                hint = "Телефон — карманный ИИ-коуч по учебнику; Планшет — студия конспектов со стилусом.",
            )
            val currentRole = s.deviceRole.ifBlank { "auto" }.let { r ->
                if (DEVICE_ROLE_OPTIONS.any { it.first == r }) r else "auto"
            }
            Segmented(
                options = DEVICE_ROLE_OPTIONS,
                selected = currentRole,
            ) { role ->
                repo.setDeviceRole(role)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            FieldLabel("Тема")
            val currentTheme = ThemeMode.entries.firstOrNull { it.name == s.themeMode } ?: ThemeMode.SYSTEM
            Segmented(
                options = listOf(
                    ThemeMode.SYSTEM to "Система",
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

        // 3. ИИ-наставник в России без VPN
        SectionCard("ИИ-наставник (в РФ без VPN)") {
            val effectiveGw = repo.effectiveGatewayUrl(s)
            val isGateway = CloudAccess.isGatewayActive(effectiveGw, true, repo.hasOwnAiConfigured(s))
            val aiReady = repo.notReadyReason(s) == null

            when {
                isGateway -> {
                    StatusPill("Облачный шлюз Наставника подключён", ok = true)
                    LinkText("Изменить адрес шлюза или подключить свой ключ") { showGatewayEditor = !showGatewayEditor }
                }
                aiReady -> {
                    StatusPill("Подключён · ${s.provider.shortTitle} (${s.model})", ok = true)
                    if (gigaSuccess) {
                        Text(
                            "Сбер GigaChat успешно проверен и работает без VPN!",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    SoftButton(
                        text = "Сменить модель или провайдера",
                        modifier = Modifier.fillMaxWidth(),
                        icon = R.drawable.ic_tune,
                        onClick = { onAdvanced(true) },
                    )
                }
                else -> {
                    Text(
                        "Тренировки, живые графики, карта знаний и тетради работают полностью офлайн. Для пошагового разбора ДЗ и проверки фото черновиков подключи бесплатный в РФ Сбер GigaChat (или Yandex AI / ProxyAPI).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    GigaChatQuickSetupCard(
                        keyValue = gigaKeyInput,
                        onKeyChange = { gigaKeyInput = it; gigaError = null },
                        connecting = gigaConnecting,
                        errorText = gigaError,
                        onOpenStudio = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://developers.sber.ru/studio")))
                            }
                        },
                        onConnect = {
                            val trimmed = gigaKeyInput.trim()
                            if (trimmed.isEmpty()) {
                                gigaError = "Вставь Authorization Key из Sber Studio"
                                return@GigaChatQuickSetupCard
                            }
                            gigaConnecting = true
                            gigaError = null
                            gigaSuccess = false
                            scope.launch {
                                try {
                                    repo.setProvider(AiProvider.GIGACHAT)
                                    repo.setModel(ModelPresets.defaultMentor(AiProvider.GIGACHAT), AiProvider.GIGACHAT)
                                    repo.setCleanModel(ModelPresets.defaultClean(AiProvider.GIGACHAT), AiProvider.GIGACHAT)
                                    repo.setApiKey(trimmed, AiProvider.GIGACHAT)
                                    withContext(Dispatchers.IO) {
                                        host.ai().checkKey(trimmed, ModelPresets.defaultMentor(AiProvider.GIGACHAT))
                                    }
                                    gigaKeyInput = ""
                                    gigaSuccess = true
                                } catch (e: AiException) {
                                    gigaError = e.userMessage
                                } catch (e: Exception) {
                                    gigaError = e.message ?: "Не удалось проверить ключ GigaChat"
                                } finally {
                                    gigaConnecting = false
                                }
                            }
                        },
                        onMoreProviders = { onAdvanced(true) },
                    )
                }
            }

            if (!showGatewayEditor) {
                LinkText("Указать адрес облачного шлюза Наставника") { showGatewayEditor = true }
            } else {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                FieldLabel(
                    text = "Облачный шлюз (:gateway)",
                    hint = "Если развёрнут сервер :gateway, укажи его HTTPS-адрес — ИИ заработает без личных API-ключей.",
                )
                OutlinedTextField(
                    value = gatewayInput,
                    onValueChange = { gatewayInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("https://gateway.example.ru") },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InkButton(
                        text = "Сохранить шлюз",
                        modifier = Modifier.weight(1f),
                        onClick = { repo.setCustomGatewayUrl(gatewayInput) },
                    )
                    if (s.customGatewayUrl.isNotBlank()) {
                        SoftButton(
                            text = "Очистить",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                gatewayInput = ""
                                repo.setCustomGatewayUrl("")
                            },
                        )
                    }
                }
            }
        }

        // 4. Данные: резервная копия и сброс карты знаний
        BackupSection()

        SectionCard("Данные") {
            Text(
                "Если хочешь начать карту знаний с чистого листа, прогресс можно сбросить. Тетради и загруженные учебники при этом не удаляются.",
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
                "Профиль, программа, карта знаний и тетради хранятся только на этом устройстве. В сеть уходит лишь то, что ты сам отправляешь ИИ-наставнику.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinkText("Расширенные настройки ИИ и листа") { onAdvanced(false) }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Сбросить прогресс карты знаний?") },
            text = {
                Text("История попыток и статусы всех тем очистятся. Ваши тетради, учебники и конспекты останутся на месте.")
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
