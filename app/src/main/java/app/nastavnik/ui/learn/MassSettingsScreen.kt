package app.nastavnik.ui.learn

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.BuildConfig
import app.nastavnik.R
import app.nastavnik.ai.CloudAccess
import app.nastavnik.app
import app.nastavnik.ui.BackupSection
import app.nastavnik.ui.InAppUpdateBanner
import app.nastavnik.ui.ThemeMode
import app.nastavnik.ui.UpdateSection
import app.nastavnik.ui.mass.ChunkyButton
import app.nastavnik.ui.mass.ChunkyCard
import app.nastavnik.ui.mass.ChunkyStyle
import app.nastavnik.ui.mass.MassColors
import app.nastavnik.ui.mass.MassScaffold
import app.nastavnik.ui.mass.MassTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.abs

private val GRADE_ROWS = listOf(
    listOf(1 to "1 кл", 2 to "2 кл", 3 to "3 кл", 4 to "4 кл"),
    listOf(5 to "5 кл", 6 to "6 кл", 7 to "7 кл", 8 to "8 кл"),
    listOf(9 to "9 кл", 10 to "10 кл", 11 to "11 кл"),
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
 * Компактные и чистые настройки массовой редакции:
 * класс 1–11 / студент / для себя, оформление, 1-строчный статус ИИ + Сбер ID, резервная копия и сброс.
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
    val mc = MassColors.current
    val s by remember { repo.flow() }.collectAsStateWithLifecycle(initialValue = repo.load())

    var showResetDialog by remember { mutableStateOf(false) }
    var resetNotice by remember { mutableStateOf(false) }
    var showGatewayEditor by rememberSaveable { mutableStateOf(s.customGatewayUrl.isNotBlank()) }
    var gatewayInput by rememberSaveable(s.customGatewayUrl) { mutableStateOf(s.customGatewayUrl) }

    var showSberDialog by rememberSaveable { mutableStateOf(false) }
    var sberConnecting by remember { mutableStateOf(false) }
    var sberSuccess by remember { mutableStateOf(false) }
    var sberError by remember { mutableStateOf<String?>(null) }

    if (showSberDialog) {
        SberStudioConnectDialog(
            connecting = sberConnecting,
            connectedSuccess = sberSuccess,
            errorText = sberError,
            onKeyDetected = { key ->
                if (sberConnecting) return@SberStudioConnectDialog
                sberConnecting = true
                sberError = null
                scope.launch {
                    val res = connectAndVerifyGigaChatKey(host, key)
                    sberConnecting = false
                    res.onSuccess {
                        sberSuccess = true
                    }.onFailure { e ->
                        sberError = e.message ?: "Не удалось подключить GigaChat"
                    }
                }
            },
            onFinishedSuccess = {
                sberSuccess = false
                showSberDialog = false
            },
            onDismiss = {
                sberSuccess = false
                showSberDialog = false
            },
        )
    }

    MassScaffold(
        topBar = {
            MassTopBar(title = "Настройки", onBack = onBack)
        },
    ) {
        InAppUpdateBanner()

        // 1. Класс или уровень
        ChunkyCard(contentPadding = PaddingValues(16.dp)) {
            Text(
                text = "Класс или уровень",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = mc.ink,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GRADE_ROWS.forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (grade, label) ->
                            MassChoiceChip(
                                text = label,
                                selected = s.learnerGrade == grade,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    repo.setLearnerGrade(grade)
                                    scope.launch(Dispatchers.IO) { host.programs.ensureDefaultsForGrade(grade) }
                                },
                            )
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(12 to "Студент", 13 to "Для себя").forEach { (grade, label) ->
                        MassChoiceChip(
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
            ChunkyButton(
                text = "Пройти мини-проверку (3 мин)",
                onClick = onRunDiagnostic,
                modifier = Modifier.fillMaxWidth(),
                style = ChunkyStyle.Outline,
                color = mc.border,
                textColor = mc.ink,
                icon = R.drawable.ic_target,
                minHeight = 46.dp,
            )
        }

        // 2. ИИ-наставник (компактно в 1 карточку)
        ChunkyCard(contentPadding = PaddingValues(16.dp)) {
            val effectiveGw = repo.effectiveGatewayUrl(s)
            val isGateway = CloudAccess.isGatewayActive(effectiveGw, true, repo.hasOwnAiConfigured(s))
            val aiReady by repo.aiReady.collectAsStateWithLifecycle()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "ИИ-наставник",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = mc.ink,
                )
                val statusLabel = when {
                    isGateway -> "Шлюз подключён"
                    aiReady -> "${s.provider.shortTitle} · ${s.model}"
                    else -> "Не подключён"
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (aiReady || isGateway) mc.greenSoft else mc.orangeSoft)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = if (aiReady || isGateway) mc.greenEdge else mc.orangeEdge,
                    )
                }
            }

            if (!repo.secureStorageOk) {
                Text(
                    text = "Ключ не удалось сохранить надёжно — после перезапуска войди снова.",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.red,
                )
            }

            if (!aiReady && !isGateway) {
                ChunkyButton(
                    text = "Подключить через Сбер ID",
                    onClick = {
                        sberError = null
                        sberSuccess = false
                        showSberDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    color = mc.green,
                    edgeColor = mc.greenEdge,
                    icon = R.drawable.ic_sparkle,
                    minHeight = 50.dp,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Сменить провайдера / модель",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = mc.blue,
                    modifier = Modifier.clickable { onAdvanced(true) },
                )
                Text(
                    text = if (showGatewayEditor) "Скрыть шлюз" else "Шлюз",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = mc.inkSoft,
                    modifier = Modifier.clickable { showGatewayEditor = !showGatewayEditor },
                )
            }

            if (showGatewayEditor) {
                HorizontalDivider(color = mc.border)
                OutlinedTextField(
                    value = gatewayInput,
                    onValueChange = { gatewayInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("https://gateway.example.ru") },
                    shape = RoundedCornerShape(14.dp),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChunkyButton(
                        text = "Сохранить шлюз",
                        onClick = { repo.setCustomGatewayUrl(gatewayInput) },
                        modifier = Modifier.weight(1f),
                        color = mc.blue,
                        edgeColor = mc.blueEdge,
                        minHeight = 46.dp,
                    )
                    if (s.customGatewayUrl.isNotBlank()) {
                        ChunkyButton(
                            text = "Очистить",
                            onClick = {
                                gatewayInput = ""
                                repo.setCustomGatewayUrl("")
                            },
                            modifier = Modifier.weight(1f),
                            style = ChunkyStyle.Outline,
                            color = mc.border,
                            textColor = mc.ink,
                            minHeight = 46.dp,
                        )
                    }
                }
            }
        }

        // 3. Оформление
        ChunkyCard(contentPadding = PaddingValues(16.dp)) {
            Text(
                text = "Оформление",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = mc.ink,
            )

            Text("Тема", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = mc.inkSoft)
            val currentTheme = ThemeMode.entries.firstOrNull { it.name == s.themeMode } ?: ThemeMode.SYSTEM
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(ThemeMode.SYSTEM to "Система", ThemeMode.LIGHT to "Светлая", ThemeMode.DARK to "Тёмная").forEach { (mode, label) ->
                    MassChoiceChip(
                        text = label,
                        selected = currentTheme == mode,
                        modifier = Modifier.weight(1f),
                        onClick = { repo.setThemeMode(mode.name) },
                    )
                }
            }

            Text("Размер текста", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = mc.inkSoft)
            val nearestScale = TEXT_SCALE_OPTIONS.minBy { abs(it.first - s.textScale) }.first
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TEXT_SCALE_OPTIONS.forEach { (scale, label) ->
                    MassChoiceChip(
                        text = label,
                        selected = nearestScale == scale,
                        modifier = Modifier.weight(1f),
                        onClick = { repo.setTextScale(scale) },
                    )
                }
            }

            Text("Режим экрана", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = mc.inkSoft)
            val currentRole = s.deviceRole.ifBlank { "auto" }.let { r ->
                if (DEVICE_ROLE_OPTIONS.any { it.first == r }) r else "auto"
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DEVICE_ROLE_OPTIONS.forEach { (role, label) ->
                    MassChoiceChip(
                        text = label,
                        selected = currentRole == role,
                        modifier = Modifier.weight(1f),
                        onClick = { repo.setDeviceRole(role) },
                    )
                }
            }
        }

        // 4. Резервная копия, сброс и обновления
        BackupSection()
        UpdateSection()

        ChunkyCard(contentPadding = PaddingValues(16.dp)) {
            Text(
                text = "О приложении · v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = mc.ink,
            )
            Text(
                text = "Профиль, учебники, карта знаний и тетради хранятся локально на устройстве.",
                style = MaterialTheme.typography.bodySmall,
                color = mc.inkSoft,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Сбросить карту знаний",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = mc.red,
                    modifier = Modifier.clickable { showResetDialog = true },
                )
                Text(
                    text = "Расширенные настройки",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = mc.blue,
                    modifier = Modifier.clickable { onAdvanced(false) },
                )
            }
            if (resetNotice) {
                Text("Прогресс карты знаний сброшен.", style = MaterialTheme.typography.bodySmall, color = mc.greenEdge)
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Сбросить прогресс карты знаний?") },
            text = { Text("История попыток очистится. Тетради, учебники и конспекты останутся на месте.") },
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

@Composable
private fun MassChoiceChip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val mc = MassColors.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) mc.blue else mc.surfaceAlt)
            .border(2.dp, if (selected) mc.blueEdge else mc.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
            color = if (selected) Color.White else mc.ink,
            maxLines = 1,
        )
    }
}
