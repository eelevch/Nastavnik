package app.nastavnik.ui.learn

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.BuildConfig
import app.nastavnik.R
import app.nastavnik.ai.AiProvider
import app.nastavnik.ai.CloudAccess
import app.nastavnik.ai.Prompts
import app.nastavnik.app
import app.nastavnik.data.Backup
import app.nastavnik.data.TrustResult
import app.nastavnik.data.UpdateInfo
import app.nastavnik.data.Updater
import app.nastavnik.study.ruPlural
import app.nastavnik.theme.TabBarPosition
import app.nastavnik.ui.AppIconManager
import app.nastavnik.ui.AppIconPickerGrid
import app.nastavnik.ui.CustomMascotDialog
import app.nastavnik.ui.CustomMascotSprites
import app.nastavnik.ui.ThemeMode
import app.nastavnik.ui.mass.MassButton
import app.nastavnik.ui.mass.MassButtonKind
import app.nastavnik.ui.mass.MassButtonSize
import app.nastavnik.ui.mass.MassCard
import app.nastavnik.ui.mass.MassChip
import app.nastavnik.ui.mass.MassColors
import app.nastavnik.ui.mass.MassDialog
import app.nastavnik.ui.mass.MassErrorBox
import app.nastavnik.ui.mass.MassScaffold
import app.nastavnik.ui.mass.MassSectionHeader
import app.nastavnik.ui.mass.MassTextField
import app.nastavnik.ui.mass.MassTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val GRADE_ROWS = listOf(
    listOf(1 to "1 кл.", 2 to "2 кл.", 3 to "3 кл.", 4 to "4 кл."),
    listOf(5 to "5 кл.", 6 to "6 кл.", 7 to "7 кл.", 8 to "8 кл."),
    listOf(9 to "9 кл.", 10 to "10 кл.", 11 to "11 кл."),
)

private val TEXT_SCALE_OPTIONS = listOf(
    0.92f to "Мельче",
    1f to "Обычный",
    1.12f to "Крупнее",
)

/**
 * Настройки массовой редакции («Тихая полка»):
 * Учёба · ИИ (Сбер ID + ручной ключ с проверкой поддержки фото) · Оформление · Данные · О приложении.
 * Убраны тупиковые ссылки на «Расширенные настройки» Сириуса и нерабочий «Режим экрана».
 */
@Composable
fun MassSettingsScreen(
    onBack: () -> Unit,
    onRunDiagnostic: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val repo = host.settings
    val scope = rememberCoroutineScope()
    val mc = MassColors.current
    val s by remember { repo.flow() }.collectAsStateWithLifecycle(initialValue = repo.load())
    val aiReady by repo.aiReady.collectAsStateWithLifecycle()
    val effectiveGrade = Prompts.effectiveMassGrade(s.learnerGrade)

    var showResetDialog by remember { mutableStateOf(false) }
    var resetNotice by remember { mutableStateOf(false) }

    var showSberDialog by rememberSaveable { mutableStateOf(false) }
    var sberConnecting by remember { mutableStateOf(false) }
    var sberSuccess by remember { mutableStateOf(false) }
    var sberError by remember { mutableStateOf<String?>(null) }

    var showManualKey by rememberSaveable { mutableStateOf(false) }
    var manualKeyDraft by rememberSaveable { mutableStateOf("") }
    var manualChecking by remember { mutableStateOf(false) }
    var manualStatus by remember { mutableStateOf<String?>(null) }
    var manualWarning by remember { mutableStateOf<String?>(null) }
    var manualError by remember { mutableStateOf<String?>(null) }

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
                    val res = connectAndVerifyGigaChatKeyWithInfo(host, key)
                    sberConnecting = false
                    res.onSuccess { info ->
                        manualWarning = if (!info.visionAvailable) {
                            "Ключ подключён, но модели Pro/Max недоступны — фото разбираться не будут."
                        } else {
                            null
                        }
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
        // 1. Учёба
        MassSectionHeader(title = "Учёба")
        MassCard(contentPadding = PaddingValues(16.dp)) {
            Text(
                text = "Класс или уровень",
                style = MaterialTheme.typography.titleSmall,
                color = mc.ink,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GRADE_ROWS.forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (g, label) ->
                            MassChip(
                                text = label,
                                selected = effectiveGrade == g,
                                onClick = {
                                    repo.setLearnerGrade(g)
                                    scope.launch(Dispatchers.IO) { host.programs.ensureDefaultsForGrade(g) }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(12 to "Студент", 13 to "Для себя").forEach { (g, label) ->
                        MassChip(
                            text = label,
                            selected = effectiveGrade == g,
                            onClick = {
                                repo.setLearnerGrade(g)
                                scope.launch(Dispatchers.IO) { host.programs.ensureDefaultsForGrade(g) }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            MassButton(
                text = "Пройти мини-проверку по математике (3 мин)",
                onClick = onRunDiagnostic,
                modifier = Modifier.fillMaxWidth(),
                kind = MassButtonKind.Outline,
                size = MassButtonSize.Medium,
                icon = R.drawable.ic_target,
            )
        }

        // 2. ИИ-наставник
        MassSectionHeader(title = "ИИ-наставник")
        MassCard(contentPadding = PaddingValues(16.dp)) {
            val ownConfigured = repo.hasOwnAiConfigured(s)
            val isGateway = CloudAccess.isGatewayActive(repo.effectiveGatewayUrl(s), BuildConfig.MASS, ownConfigured)
            val connected = aiReady || isGateway

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = when {
                            isGateway -> "Облачный шлюз Наставника"
                            aiReady -> "${s.provider.shortTitle} · ${s.model}"
                            else -> "ИИ не подключён"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = mc.ink,
                    )
                    Text(
                        text = if (connected) {
                            "Готов к разбору заданий и проверке тетрадей"
                        } else {
                            "Бесплатный лимит Сбер GigaChat работает в РФ без VPN"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.inkSoft,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (connected) mc.successSoft else mc.warningSoft)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (connected) "Подключён" else "Не подключён",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (connected) mc.success else mc.warning,
                    )
                }
            }

            if (!repo.secureStorageOk) {
                MassErrorBox(
                    message = "Ключ не удалось сохранить надёжно — после перезапуска войди снова",
                )
            }

            manualWarning?.let { warn ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(mc.warningSoft)
                        .border(1.dp, mc.warning.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(warn, style = MaterialTheme.typography.bodySmall, color = mc.warning)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MassButton(
                    text = if (ownConfigured) "Переподключить по Сбер ID" else "Подключить по Сбер ID",
                    onClick = {
                        sberError = null
                        sberSuccess = false
                        showSberDialog = true
                    },
                    modifier = Modifier.weight(1f),
                    kind = if (ownConfigured) MassButtonKind.Secondary else MassButtonKind.Primary,
                    size = MassButtonSize.Medium,
                    icon = R.drawable.ic_sparkle,
                )
                if (ownConfigured) {
                    MassButton(
                        text = "Отключить",
                        onClick = {
                            repo.setApiKey("", s.provider)
                            manualStatus = null
                            manualWarning = null
                        },
                        kind = MassButtonKind.Danger,
                        size = MassButtonSize.Medium,
                    )
                }
            }

            MassButton(
                text = if (showManualKey) "Скрыть ручной ввод ключа" else "Свой ключ GigaChat",
                onClick = { showManualKey = !showManualKey },
                kind = MassButtonKind.Text,
                size = MassButtonSize.Medium,
            )

            if (showManualKey) {
                MassTextField(
                    value = manualKeyDraft,
                    onValueChange = {
                        manualKeyDraft = it
                        manualError = null
                        manualStatus = null
                    },
                    placeholder = "Authorization Key (Base64) из Sber Studio",
                    onClear = { manualKeyDraft = "" },
                )
                MassButton(
                    text = if (manualChecking) "Проверяю ключ…" else "Проверить и сохранить ключ",
                    enabled = !manualChecking && manualKeyDraft.isNotBlank(),
                    onClick = {
                        manualChecking = true
                        manualError = null
                        manualStatus = null
                        manualWarning = null
                        scope.launch {
                            val res = connectAndVerifyGigaChatKeyWithInfo(host, manualKeyDraft)
                            manualChecking = false
                            res.onSuccess { info ->
                                manualKeyDraft = ""
                                manualStatus = "Ключ Сбер GigaChat проверен и сохранён."
                                if (!info.visionAvailable) {
                                    manualWarning = "Фото не будут разбираться: для этого ключа недоступны модели GigaChat Pro/Max."
                                }
                            }.onFailure { e ->
                                manualError = e.message ?: "Не удалось проверить ключ"
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    kind = MassButtonKind.Outline,
                    size = MassButtonSize.Medium,
                )
                manualStatus?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = mc.success)
                }
                manualError?.let { err ->
                    MassErrorBox(message = err)
                }

                if (BuildConfig.DEBUG) {
                    var gatewayInput by rememberSaveable(s.customGatewayUrl) { mutableStateOf(s.customGatewayUrl) }
                    MassTextField(
                        value = gatewayInput,
                        onValueChange = { gatewayInput = it },
                        placeholder = "DEBUG шлюз (https://…)",
                        onClear = { gatewayInput = "" },
                    )
                    MassButton(
                        text = "Сохранить DEBUG-шлюз",
                        onClick = { repo.setCustomGatewayUrl(gatewayInput) },
                        kind = MassButtonKind.Outline,
                        size = MassButtonSize.Medium,
                    )
                }
            }
        }

        // 3. Оформление
        MassSectionHeader(title = "Оформление")
        MassCard(contentPadding = PaddingValues(16.dp)) {
            Text("Тема", style = MaterialTheme.typography.labelLarge, color = mc.inkSoft)
            val currentTheme = ThemeMode.entries.firstOrNull { it.name == s.themeMode } ?: ThemeMode.SYSTEM
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(ThemeMode.SYSTEM to "Авто", ThemeMode.LIGHT to "Светлая", ThemeMode.DARK to "Тёмная").forEach { (mode, label) ->
                    MassChip(
                        text = label,
                        selected = currentTheme == mode,
                        onClick = { repo.setThemeMode(mode.name) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Text("Размер текста", style = MaterialTheme.typography.labelLarge, color = mc.inkSoft)
            val nearestScale = TEXT_SCALE_OPTIONS.minBy { abs(it.first - s.textScale) }.first
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TEXT_SCALE_OPTIONS.forEach { (scale, label) ->
                    MassChip(
                        text = label,
                        selected = nearestScale == scale,
                        onClick = { repo.setTextScale(scale) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            val isTablet = remember(s.deviceRole) { host.isTablet() }
            val currentTabPos = if (isTablet) TabBarPosition.forTablet(s.tabletTabBar) else TabBarPosition.forPhone(s.phoneTabBar)
            val applyTabPos: (TabBarPosition) -> Unit = { pos ->
                if (isTablet) repo.setTabletTabBar(pos) else repo.setPhoneTabBar(pos)
            }
            Text("Панель вкладок", style = MaterialTheme.typography.labelLarge, color = mc.inkSoft)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    TabBarPosition.BOTTOM to "Обычная снизу",
                    TabBarPosition.BOTTOM_CAPSULE to "Капсула снизу",
                ).forEach { (pos, label) ->
                    MassChip(
                        text = label,
                        selected = currentTabPos == pos,
                        onClick = { applyTabPos(pos) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    TabBarPosition.LEFT to "Слева",
                    TabBarPosition.RIGHT to "Справа",
                    TabBarPosition.BOTH to "С 2 сторон",
                ).forEach { (pos, label) ->
                    MassChip(
                        text = label,
                        selected = currentTabPos == pos,
                        onClick = { applyTabPos(pos) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (currentTabPos.isSide()) {
                Text("Подписи в боковой панели", style = MaterialTheme.typography.labelLarge, color = mc.inkSoft)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(true to "С текстом", false to "Только значки").forEach { (show, label) ->
                        MassChip(
                            text = label,
                            selected = s.sideCapsuleShowLabels == show,
                            onClick = { repo.setSideCapsuleShowLabels(show) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else {
                Text("Вид нижней панели", style = MaterialTheme.typography.labelLarge, color = mc.inkSoft)
                Text(
                    text = "Без подписей значки становятся крупнее и располагаются ниже.",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.inkSoft,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(true to "С подписями", false to "Без подписей").forEach { (show, label) ->
                        MassChip(
                            text = label,
                            selected = s.bottomTabShowLabels == show,
                            onClick = { repo.setBottomTabShowLabels(show) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            var showSpriteDialog by remember { mutableStateOf(false) }
            val spriteVersion = CustomMascotSprites.version
            val spriteCount = remember(spriteVersion) { CustomMascotSprites.configuredCount(context) }
            MassButton(
                text = if (s.customMascotEnabled) {
                    "Свой спрайт наставника и эмоции ($spriteCount/7)"
                } else {
                    "Свой спрайт наставника и эмоции…"
                },
                onClick = { showSpriteDialog = true },
                modifier = Modifier.fillMaxWidth(),
                kind = MassButtonKind.Outline,
                size = MassButtonSize.Medium,
                icon = R.drawable.ic_image,
            )
            if (showSpriteDialog) {
                CustomMascotDialog(
                    repo = repo,
                    onDismiss = { showSpriteDialog = false },
                )
            }

            var selectedIcon by remember { mutableStateOf(AppIconManager.current(context)) }
            var iconStatus by remember { mutableStateOf<String?>(null) }
            Text("Иконка приложения", style = MaterialTheme.typography.labelLarge, color = mc.inkSoft)
            AppIconPickerGrid(
                selected = selectedIcon,
                onSelect = { next ->
                    selectedIcon = next
                    val ok = AppIconManager.apply(context, next)
                    iconStatus = if (ok) "Иконка изменена: ${next.fullTitle}" else "Не удалось сменить иконку."
                },
            )
            iconStatus?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = mc.accent)
            }
        }

        // 4. Данные (резервная копия + сброс карты знаний в нативном стиле MassKit)
        MassSectionHeader(title = "Данные")
        MassBackupCard(
            onRequestResetProgress = { showResetDialog = true },
            resetNotice = resetNotice,
        )

        // 5. О приложении и обновления
        MassSectionHeader(title = "О приложении")
        MassAboutAndUpdateCard()
    }

    if (showResetDialog) {
        MassDialog(
            onDismiss = { showResetDialog = false },
            title = "Сбросить прогресс карты знаний?",
            body = "История попыток по математике очистится. Тетради и выбранные учебники останутся на месте.",
            confirmText = "Сбросить",
            destructive = true,
            onConfirm = {
                showResetDialog = false
                scope.launch {
                    withContext(Dispatchers.IO) { host.learning.resetProgress() }
                    resetNotice = true
                }
            },
        )
    }
}

@Composable
private fun MassBackupCard(
    onRequestResetProgress: () -> Unit,
    resetNotice: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mc = MassColors.current
    var statusText by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var confirmRestoreUri by remember { mutableStateOf<Uri?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        statusText = "Сохраняю резервную копию…"
        isError = false
        scope.launch {
            runCatching {
                val count = context.contentResolver.openOutputStream(uri)!!.use { Backup.write(context.app, it) }
                statusText = "Готово: сохранено $count ${ruPlural(count, "файл", "файла", "файлов")} (ключи ИИ в копию не включаются)."
                isError = false
            }.onFailure {
                statusText = "Не удалось сохранить копию."
                isError = true
            }
        }
    }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) confirmRestoreUri = uri
    }

    MassCard(contentPadding = PaddingValues(16.dp)) {
        Text(
            text = "Резервная копия",
            style = MaterialTheme.typography.titleSmall,
            color = mc.ink,
        )
        Text(
            text = "Сохраняет учебники на полке, свои обложки, тетради и карту знаний в один ZIP-файл.",
            style = MaterialTheme.typography.bodySmall,
            color = mc.inkSoft,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MassButton(
                text = "Экспорт копии",
                onClick = {
                    val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    runCatching { saveLauncher.launch("Наставник-копия-$date.zip") }
                        .onFailure { isError = true; statusText = "На устройстве не найден файловый менеджер." }
                },
                modifier = Modifier.weight(1f),
                kind = MassButtonKind.Secondary,
                size = MassButtonSize.Medium,
                icon = R.drawable.ic_share,
            )
            MassButton(
                text = "Восстановить",
                onClick = {
                    runCatching { openLauncher.launch(arrayOf("application/zip", "application/octet-stream")) }
                        .onFailure { isError = true; statusText = "На устройстве не найден файловый менеджер." }
                },
                modifier = Modifier.weight(1f),
                kind = MassButtonKind.Outline,
                size = MassButtonSize.Medium,
            )
        }
        statusText?.let { msg ->
            if (isError) {
                MassErrorBox(message = msg)
            } else {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = mc.success)
            }
        }
        MassButton(
            text = "Сбросить карту знаний",
            onClick = onRequestResetProgress,
            modifier = Modifier.fillMaxWidth(),
            kind = MassButtonKind.Danger,
            size = MassButtonSize.Medium,
        )
        if (resetNotice) {
            Text(
                text = "Прогресс карты знаний сброшен.",
                style = MaterialTheme.typography.bodySmall,
                color = mc.success,
            )
        }
    }

    confirmRestoreUri?.let { uri ->
        MassDialog(
            onDismiss = { confirmRestoreUri = null },
            title = "Восстановить данные из копии?",
            body = "Учебники, тетради и карта знаний будут заменены содержимым копии, после чего приложение перезапустится.",
            confirmText = "Восстановить",
            destructive = true,
            onConfirm = {
                confirmRestoreUri = null
                statusText = "Проверяю и восстанавливаю архив…"
                isError = false
                scope.launch {
                    val ok = runCatching {
                        Backup.restore(context.app) { context.contentResolver.openInputStream(uri) }
                    }.getOrDefault(false)
                    if (ok) {
                        Backup.restart(context)
                    } else {
                        statusText = "Файл не является резервной копией «Наставника» или повреждён. Текущие данные сохранены."
                        isError = true
                    }
                }
            },
        )
    }
}

@Composable
private fun MassAboutAndUpdateCard() {
    val context = LocalContext.current
    val app = context.app
    val scope = rememberCoroutineScope()
    val mc = MassColors.current

    val updater = remember { Updater(context.applicationContext) }
    val bgUpdate by app.availableUpdate.collectAsStateWithLifecycle()
    var manualUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
    var checking by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(-1f) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val activeUpdate = manualUpdate ?: bgUpdate

    MassCard(contentPadding = PaddingValues(16.dp)) {
        Text(
            text = "Наставник · v${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.titleSmall,
            color = mc.ink,
        )
        Text(
            text = "Учебники, тетради и прогресс хранятся локально на устройстве. Загруженные для разбора фото автоматически удаляются с серверов ИИ после ответа.",
            style = MaterialTheme.typography.bodySmall,
            color = mc.inkSoft,
        )

        if (BuildConfig.SELF_UPDATE) {
            when {
                progress >= 0f -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = mc.accent,
                            trackColor = mc.line,
                        )
                        Text(
                            text = "Скачиваю обновление… ${(progress * 100).toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.inkSoft,
                        )
                    }
                }
                activeUpdate != null -> {
                    val sizeMb = if (activeUpdate.sizeBytes > 0) " (${activeUpdate.sizeBytes / 1_000_000} МБ)" else ""
                    MassButton(
                        text = "Установить обновление: ${activeUpdate.title}$sizeMb",
                        icon = R.drawable.ic_refresh,
                        kind = MassButtonKind.Primary,
                        size = MassButtonSize.Medium,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (!updater.canInstall()) {
                                errorMsg = "Разреши установку обновлений в настройках Android и нажми ещё раз."
                                updater.openInstallPermission()
                                return@MassButton
                            }
                            progress = 0f
                            errorMsg = null
                            scope.launch {
                                runCatching {
                                    val apk = updater.download(activeUpdate) { progress = it }
                                    val trust = withContext(Dispatchers.IO) {
                                        updater.verify(apk, activeUpdate.sha256)
                                    }
                                    when (trust) {
                                        is TrustResult.Valid -> updater.install(apk)
                                        is TrustResult.Rejected -> errorMsg = trust.reason
                                    }
                                }.onFailure {
                                    errorMsg = "Не удалось скачать обновление. Проверь интернет и попробуй позже."
                                }
                                progress = -1f
                            }
                        },
                    )
                }
                else -> {
                    MassButton(
                        text = if (checking) "Проверяю обновления…" else "Проверить обновления",
                        enabled = !checking,
                        icon = R.drawable.ic_refresh,
                        kind = MassButtonKind.Outline,
                        size = MassButtonSize.Medium,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            checking = true
                            errorMsg = null
                            statusMsg = null
                            scope.launch {
                                runCatching { updater.check() }
                                    .onSuccess { info ->
                                        manualUpdate = info
                                        if (info == null) statusMsg = "Установлена актуальная версия."
                                    }
                                    .onFailure {
                                        errorMsg = "Не удалось связаться с GitHub для проверки обновлений."
                                    }
                                checking = false
                            }
                        },
                    )
                }
            }
            statusMsg?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = mc.success)
            }
            errorMsg?.let { err ->
                MassErrorBox(message = err)
            }
        }
    }
}
