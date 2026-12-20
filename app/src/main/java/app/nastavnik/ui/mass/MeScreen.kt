package app.nastavnik.ui.mass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.ai.Prompts
import app.nastavnik.app
import app.nastavnik.learn.ProgramRepo
import app.nastavnik.theme.MascotColor
import app.nastavnik.ui.AppIconChoice
import app.nastavnik.ui.AppIconManager
import app.nastavnik.ui.AppIconPickerDialog
import app.nastavnik.ui.CustomMascotDialog
import app.nastavnik.ui.CustomMascotSprites
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Вкладка «Профиль» массовой редакции (уровень Linear / Notion):
 * статус Сбер GigaChat, выбор цвета круглого маскота, класс и единый сгруппированный список разделов.
 */
@Composable
fun MeScreen(
    resumeTick: Int,
    onConnectAi: () -> Unit,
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
    val aiReady by host.settings.aiReady.collectAsStateWithLifecycle()
    val grade = Prompts.effectiveMassGrade(settings.learnerGrade)
    val currentMascotColor = MascotColor.fromId(settings.mascotColor)

    var dueCards by remember { mutableIntStateOf(0) }
    var coachCount by remember { mutableIntStateOf(0) }
    var showGradeSheet by remember { mutableStateOf(false) }
    var showSpriteDialog by remember { mutableStateOf(false) }
    var showIconDialog by remember { mutableStateOf(false) }
    var currentAppIcon by remember { mutableStateOf(AppIconManager.current(context)) }
    val spriteVersion = CustomMascotSprites.version
    val spriteCount = remember(spriteVersion) { CustomMascotSprites.configuredCount(context) }

    LaunchedEffect(resumeTick) {
        val (due, count) = withContext(Dispatchers.IO) {
            val d = runCatching { host.db.cards().dueCount(System.currentTimeMillis()) }.getOrDefault(0)
            val c = runCatching {
                host.db.conversations().all().count { it.subject.startsWith("coach:") }
            }.getOrDefault(0)
            d to c
        }
        dueCards = due
        coachCount = count
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(mc.bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Профиль",
                style = MaterialTheme.typography.headlineMedium,
                color = mc.ink,
            )

            // 1. Облик круглого маскота + статус ИИ
            MassCard(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MassMascot(
                        sizeDp = 50.dp,
                        mascotColorId = settings.mascotColor,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Облик наставника · ${currentMascotColor.title}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = mc.ink,
                        )
                        Text(
                            text = if (aiReady) "Сбер GigaChat подключён и готов к разбору" else "Бесплатный ИИ подключается по Сбер ID за 1 мин",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (aiReady) mc.success else mc.inkSoft,
                        )
                    }
                }

                // Все 7 цветовых тем маскота (Персик, Индиго, Изумруд, Океан, Орхидея, Янтарь, Обсидиан) без обрезки
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MascotColor.entries.filter { it != MascotColor.THEME }.forEach { preset ->
                        val selected = preset == currentMascotColor ||
                            (currentMascotColor == MascotColor.THEME && preset == MascotColor.VIOLET)
                        val stops = preset.resolveStops(0xFF3B49DF.toInt())
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.RadioButton) {
                                    host.settings.setMascotColor(preset)
                                }
                                .semantics { contentDescription = "Цвет маскота ${preset.title}" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (selected) Modifier.border(2.dp, mc.ink, CircleShape)
                                        else Modifier.border(1.dp, mc.line, CircleShape),
                                    )
                                    .padding(3.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(stops.coreArgb), Color(stops.midArgb), Color(stops.rimArgb)),
                                        ),
                                    ),
                            )
                        }
                    }
                }

                MassButton(
                    text = if (settings.customMascotEnabled) {
                        "Свой спрайт и эмоции ($spriteCount/7)"
                    } else {
                        "Свой спрайт и эмоции…"
                    },
                    onClick = { showSpriteDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    kind = MassButtonKind.Outline,
                    size = MassButtonSize.Medium,
                    icon = R.drawable.ic_image,
                )

                if (!aiReady) {
                    MassButton(
                        text = "Подключить по Сбер ID",
                        onClick = onConnectAi,
                        modifier = Modifier.fillMaxWidth(),
                        kind = MassButtonKind.Primary,
                        size = MassButtonSize.Medium,
                        icon = R.drawable.ic_sparkle,
                    )
                }
            }

            // 2. Сгруппированный список разделов (Linear / Notion)
            MassGroupCard {
                MassGroupRow(
                    title = "Класс обучения",
                    subtitle = "Подбирает учебники ФПУ и глубину объяснений",
                    icon = R.drawable.ic_book,
                    badgeText = ProgramRepo.gradeFullLabel(grade),
                    showDivider = true,
                    onClick = { showGradeSheet = true },
                )
                MassGroupRow(
                    title = "Повторение карточек",
                    subtitle = if (dueCards > 0) "К повторению сегодня: $dueCards" else "Интервальные карточки по конспектам",
                    icon = R.drawable.ic_cards,
                    badgeText = if (dueCards > 0) dueCards.toString() else null,
                    showDivider = true,
                    onClick = onOpenReview,
                )
                MassGroupRow(
                    title = "Карта знаний",
                    subtitle = "Освоенные темы и пробелы по математике",
                    icon = R.drawable.ic_chart,
                    showDivider = true,
                    onClick = onOpenMap,
                )
                MassGroupRow(
                    title = "Иконка приложения",
                    subtitle = "Перо, Перо и книга или Акцент · синий и белый",
                    icon = R.drawable.ic_image,
                    badgeText = currentAppIcon.styleTitle,
                    showDivider = true,
                    onClick = { showIconDialog = true },
                )
                MassGroupRow(
                    title = "Настройки и резервная копия",
                    subtitle = "Ключ GigaChat, тема оформления, размер текста, экспорт",
                    icon = R.drawable.ic_tune,
                    showDivider = false,
                    onClick = onOpenSettings,
                )
            }

            Spacer(Modifier.navigationBarsPadding().height(96.dp))
        }
    }

    if (showSpriteDialog) {
        CustomMascotDialog(
            repo = host.settings,
            onDismiss = { showSpriteDialog = false },
        )
    }

    if (showIconDialog) {
        AppIconPickerDialog(
            onDismiss = { showIconDialog = false },
            onApplied = { currentAppIcon = it },
        )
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
