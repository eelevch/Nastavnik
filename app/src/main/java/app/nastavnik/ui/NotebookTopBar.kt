package app.nastavnik.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.unit.sp
import app.nastavnik.ai.MentorActionKind
import app.nastavnik.ai.MentorPageAction
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.font.FontWeight
import app.nastavnik.theme.MentorVisionStyle
import kotlin.math.sin
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.BuildConfig
import app.nastavnik.R
import app.nastavnik.ai.Mark
import app.nastavnik.ai.QuickAction
import app.nastavnik.app
import app.nastavnik.ink.PageDrawer
import app.nastavnik.ink.Paper
import app.nastavnik.ink.Tool
import app.nastavnik.overlay.NoteColors
import app.nastavnik.overlay.SpeechInput
import app.nastavnik.session.AnswerUi
import app.nastavnik.session.AskKind
import app.nastavnik.study.ruPlural
import app.nastavnik.study.PracticeTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------- верхняя панель ----------------

@Composable
internal fun NotebookTopBar(
    ctl: NotebookController,
    panel: Boolean,
    dockOn: Boolean,
    listening: Boolean,
    voiceRms: Float,
    gazeTarget: Offset?,
    onBack: () -> Unit,
    onOpenNotebook: (Long) -> Unit,
    onToggleVoice: () -> Unit,
    onTogglePanel: () -> Unit,
    onPages: () -> Unit,
    onLibrary: () -> Unit,
    hasBook: Boolean,
    onExportPdf: (() -> Unit)? = null,
    onBuildClean: () -> Unit = {},
    importers: Importers,
) {
    var renaming by remember { mutableStateOf(false) }
    var choosingSubject by remember { mutableStateOf(false) }
    var switchNotebookMenu by remember { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var paperDialog by remember { mutableStateOf(false) }
    var examDialog by remember { mutableStateOf(false) }
    var focusDialog by remember { mutableStateOf(false) }
    var focusTimer by remember { mutableStateOf(app.nastavnik.study.FocusTimerState()) }
    var focusMenu by remember { mutableStateOf(false) }
    LaunchedEffect(focusTimer.active, focusTimer.running) {
        while (focusTimer.active && focusTimer.running) {
            delay(1000L)
            focusTimer = focusTimer.tick(1)
        }
    }
    var deletePageConfirm by remember { mutableStateOf(false) }
    var clearPageConfirm by remember { mutableStateOf(false) }
    var customizeBarDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var existingSubjects by remember { mutableStateOf<List<String>>(emptyList()) }
    var recentNotebooks by remember { mutableStateOf<List<app.nastavnik.ink.NotebookMeta>>(emptyList()) }
    LaunchedEffect(ctl.notebookId) {
        val (recent, subjects) = withContext(Dispatchers.IO) {
            val all = runCatching { context.app.notebooks.store.list() }.getOrDefault(emptyList())
            all.take(8) to all.map { it.subject.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        }
        recentNotebooks = recent
        existingSubjects = subjects
    }
    if (paperDialog) PaperDialog(ctl) { paperDialog = false }
    if (examDialog) ExamDialog(onStart = { m -> examDialog = false; ctl.startExam(m) }, onDismiss = { examDialog = false })
    if (focusDialog) {
        FocusTimerDialog(
            state = focusTimer,
            onStart = { work, brk ->
                focusTimer = focusTimer.start(work, brk)
                focusDialog = false
            },
            onStop = {
                focusTimer = focusTimer.stop()
                focusDialog = false
            },
            onDismiss = { focusDialog = false },
        )
    }
    if (customizeBarDialog) {
        NotebookTopBarEditorDialog(
            items = ctl.topBarItems,
            onSave = { ctl.updateTopBarItems(it) },
            onReset = { ctl.resetTopBarItems() },
            onDismiss = { customizeBarDialog = false },
        )
    }
    val meta = ctl.meta
    val subj = meta?.subject?.trim().orEmpty()
    val mentorState by ctl.mentor.state.collectAsState()
    val effectiveBusy = mentorState.busy || (ctl.debugVisionAnswer?.streaming == true)
    val rowScroll = rememberScrollState()
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val isWide = screenWidthDp >= 900
    val inlineTools = isWide

    @Composable
    fun renderBarItem(item: NotebookBarItem) {
        when (item) {
            NotebookBarItem.TITLE -> {
                Box {
                    Row(
                        Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { switchNotebookMenu = true }
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            meta?.title ?: "Тетрадь",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(
                                max = when {
                                    !inlineTools -> 210.dp
                                    screenWidthDp < 1100 -> 114.dp
                                    else -> 150.dp
                                },
                            ),
                        )
                        if (subj.isNotEmpty() && (!inlineTools || screenWidthDp >= 1060)) {
                            Text(
                                subj,
                                style = MaterialTheme.typography.labelSmall,
                                color = Brand.Accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .widthIn(max = if (inlineTools) 76.dp else 120.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Brand.Accent.copy(alpha = 0.12f))
                                    .clickable { choosingSubject = true }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Icon(
                            painterResource(R.drawable.ic_chevron),
                            contentDescription = "Меню тетради",
                            tint = Brand.InkSoft,
                            modifier = Modifier.size(13.dp).graphicsLayer { rotationZ = 90f },
                        )
                    }
                    DropdownMenu(
                        expanded = switchNotebookMenu,
                        onDismissRequest = { switchNotebookMenu = false },
                        containerColor = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        if (recentNotebooks.size > 1) {
                            MenuSectionHeader("Недавние тетради")
                            recentNotebooks.forEach { nb ->
                                val current = nb.id == ctl.notebookId
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            (if (current) "✓ " else "") + nb.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (current) Brand.Accent else Brand.Ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    onClick = {
                                        switchNotebookMenu = false
                                        onOpenNotebook(nb.id)
                                    },
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        MenuItem("Переименовать тетрадь", R.drawable.ic_pen) {
                            switchNotebookMenu = false
                            renaming = true
                        }
                        MenuItem(if (subj.isNotEmpty()) "Предмет: $subj" else "Задать предмет…", R.drawable.ic_layers) {
                            switchNotebookMenu = false
                            choosingSubject = true
                        }
                    }
                }
            }
            NotebookBarItem.PAGES -> {
                val pagesShape = if (Brand.experimental) RoundedCornerShape(11.dp) else CircleShape
                Row(
                    Modifier
                        .height(34.dp)
                        .glass(pagesShape, 4.dp, strong = true)
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BarIcon(R.drawable.ic_chevron_left, "Предыдущая страница", enabled = ctl.index > 0) { ctl.showPage(ctl.index - 1) }
                    Text(
                        "${ctl.index + 1} / ${ctl.pages.size.coerceAtLeast(1)}",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.clickable(onClick = onPages).semantics { contentDescription = "Все страницы" }.padding(horizontal = 3.dp),
                    )
                    BarIcon(R.drawable.ic_chevron, "Следующая страница", enabled = ctl.index < ctl.pages.lastIndex) { ctl.showPage(ctl.index + 1) }
                }
            }
            NotebookBarItem.ADD_PAGE -> {
                BarButton(R.drawable.ic_plus, "Новая страница") {
                    ctl.addPage(ctl.page?.paper ?: Paper.GRID)
                }
            }
            NotebookBarItem.LOCK -> {
                BarButton(
                    if (ctl.lockMode) R.drawable.ic_lock else R.drawable.ic_unlock,
                    if (ctl.lockMode) "Фиксация включена (только 2 пальца, зум зафиксирован)" else "Включить фиксацию листа",
                    active = ctl.lockMode,
                    onClick = { ctl.toggleLockMode() },
                )
            }
            NotebookBarItem.UNDO -> {
                BarButton(R.drawable.ic_undo, "Отменить", enabled = ctl.canUndo) { ctl.undo() }
            }
            NotebookBarItem.REDO -> {
                BarButton(R.drawable.ic_redo, "Вернуть", enabled = ctl.canRedo) { ctl.redo() }
            }
            NotebookBarItem.TOOL_BAR_TOGGLE -> {
                BarButton(
                    R.drawable.ic_pen,
                    if (ctl.toolBarExpanded) "Свернуть панель кистей" else "Развернуть панель кистей",
                    active = ctl.toolBarExpanded,
                ) {
                    ctl.toggleToolBarExpanded()
                }
            }
            NotebookBarItem.PAPER -> {
                BarButton(R.drawable.ic_notebook, "Бумага листа") { paperDialog = true }
            }
            NotebookBarItem.IMPORT -> {
                Box {
                    BarButton(R.drawable.ic_camera, "Добавить фото или PDF") { addMenu = true }
                }
            }
            NotebookBarItem.EXPORT_PDF -> {
                if (onExportPdf != null) {
                    BarButton(R.drawable.ic_pdf, "Экспорт в PDF", onClick = onExportPdf)
                }
            }
            NotebookBarItem.AUTO_CHECK -> {
                BarButton(
                    R.drawable.ic_eye,
                    if (ctl.autoCheck) "Выключить автопроверку" else "Включить автопроверку",
                    active = ctl.autoCheck,
                    onClick = { ctl.toggleAutoCheck() },
                )
            }
            NotebookBarItem.CLEAR -> {
                BarButton(R.drawable.ic_eraser, "Очистить страницу") { clearPageConfirm = true }
            }
            NotebookBarItem.AUDIO_INK -> {
                val activeAudio = ctl.audio.isRecording || ctl.audio.isPlaying || ctl.audioHudOpen
                BarButton(
                    icon = R.drawable.ic_mic,
                    description = if (ctl.audio.isRecording) "Идёт запись аудио-чернил" else "Аудио-чернила лекции",
                    active = activeAudio,
                    onClick = { ctl.toggleAudioHud() },
                )
            }
            NotebookBarItem.CHAT -> {
                val chatDesc = if (panel) "Скрыть чат" else "Открыть чат"
                if (dockOn) {
                    BarButton(
                        icon = R.drawable.ic_panel,
                        description = chatDesc,
                        active = panel,
                        onClick = onTogglePanel,
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            Modifier
                                .size(34.dp)
                                .then(
                                    if (listening) Modifier.clip(CircleShape).background(Brand.Accent)
                                    else Modifier.glass(CircleShape, 4.dp, strong = true)
                                )
                                .clickable(onClick = onToggleVoice)
                                .semantics { contentDescription = if (listening) "Остановить голос" else "Спросить голосом" },
                            contentAlignment = Alignment.Center,
                        ) {
                            val micScale = if (listening) 1f + voiceRms * 0.22f else 1f
                            Icon(
                                painterResource(R.drawable.ic_mic),
                                contentDescription = null,
                                tint = if (listening) Brand.OnAccent else Brand.Ink,
                                modifier = Modifier.size(17.dp).graphicsLayer { scaleX = micScale; scaleY = micScale },
                            )
                        }
                        MascotBarButton(
                            thinking = effectiveBusy,
                            autoCheckProgress = ctl.autoCheckProgress,
                            gazeTarget = gazeTarget,
                            description = chatDesc,
                            active = panel,
                            onClick = onTogglePanel,
                        )
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        // Единая тонкая верхняя строка на одном уровне (Назад слева, редактируемые элементы + кисти, Ещё справа)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            BarButton(R.drawable.ic_arrow_back, "Назад", onClick = onBack)

            if (inlineTools) {
                // На планшете — всё в ОДНУ тонкую строку на одном уровне; панель кистей занимает всё свободное пространство
                val hasSlot = NotebookBarItem.TOOL_BAR_TOGGLE in ctl.topBarItems
                ctl.topBarItems.forEach { item ->
                    if (item == NotebookBarItem.TOOL_BAR_TOGGLE) {
                        TopToolBar(ctl, Modifier.weight(1f))
                    } else {
                        renderBarItem(item)
                    }
                }
                if (!hasSlot) {
                    TopToolBar(ctl, Modifier.weight(1f))
                }
            } else {
                Row(
                    Modifier
                        .weight(1f)
                        .horizontalScroll(rowScroll),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val items = ctl.topBarItems
                    val titleIdx = items.indexOf(NotebookBarItem.TITLE)
                    items.forEachIndexed { idx, item ->
                        renderBarItem(item)
                        if (isWide && idx == titleIdx && items.size > 1) {
                            Spacer(Modifier.width(8.dp))
                        }
                    }
                }
            }

            if (focusTimer.active) {
                Box {
                    val accent = if (focusTimer.isBreak) Color(0xFF10B981) else Brand.Accent
                    Row(
                        Modifier
                            .height(34.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = if (focusTimer.running) 0.14f else 0.08f))
                            .border(1.dp, accent.copy(alpha = 0.45f), CircleShape)
                            .clickable { focusMenu = true }
                            .semantics {
                                contentDescription = if (focusTimer.isBreak) "Перерыв ${focusTimer.label}" else "Таймер фокуса ${focusTimer.label}"
                            }
                            .padding(horizontal = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (focusTimer.running) accent else Brand.InkSoft),
                        )
                        Text(
                            focusTimer.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = accent,
                        )
                    }
                    DropdownMenu(
                        expanded = focusMenu,
                        onDismissRequest = { focusMenu = false },
                        containerColor = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        MenuItem(if (focusTimer.running) "Пауза" else "Продолжить", R.drawable.ic_timer) {
                            focusMenu = false
                            focusTimer = focusTimer.togglePause()
                        }
                        MenuItem(if (focusTimer.isBreak) "К работе (${focusTimer.workMinutes} мин)" else "К перерыву (${focusTimer.breakMinutes} мин)", R.drawable.ic_refresh) {
                            focusMenu = false
                            focusTimer = focusTimer.skipPhase()
                        }
                        MenuItem("Остановить таймер", R.drawable.ic_close) {
                            focusMenu = false
                            focusTimer = focusTimer.stop()
                        }
                    }
                }
            }

            BarButton(R.drawable.ic_book, "Учебники", active = hasBook, onClick = onLibrary)

            // Закреплённое меню «Ещё»: настройка верхней панели + все действия всегда доступны.
            Box {
                BarButton(R.drawable.ic_more, "Ещё") { moreMenu = true }
                DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }, containerColor = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(18.dp)) {
                    MenuSectionHeader("Лист и экспорт")
                    MenuItem("Новая страница", R.drawable.ic_plus) { moreMenu = false; ctl.addPage(ctl.page?.paper ?: Paper.GRID) }
                    MenuItem("Все страницы (${ctl.pages.size})", R.drawable.ic_pages) { moreMenu = false; onPages() }
                    MenuItem("Лист и бумага…", R.drawable.ic_notebook) { moreMenu = false; paperDialog = true }
                    MenuItem("Фото или PDF как страница", R.drawable.ic_camera) { moreMenu = false; addMenu = true }
                    if (onExportPdf != null) {
                        MenuItem("Экспорт в PDF", R.drawable.ic_pdf) {
                            moreMenu = false
                            onExportPdf()
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MenuSectionHeader("Учёба и ИИ")
                    MenuItem("Учебники и материалы", R.drawable.ic_book) { moreMenu = false; onLibrary() }
                    MenuItem(
                        when {
                            ctl.audio.isRecording -> "Аудио-чернила · идёт запись"
                            ctl.audioTracks.isNotEmpty() -> "Аудио-чернила · ${ctl.audioTracks.size}"
                            else -> "Аудио-чернила лекции"
                        },
                        R.drawable.ic_mic,
                    ) { moreMenu = false; ctl.toggleAudioHud() }
                    MenuItem(
                        if (focusTimer.active) "Таймер фокуса · ${focusTimer.label}" else "Таймер фокуса (25/5)…",
                        R.drawable.ic_timer,
                    ) { moreMenu = false; focusDialog = true }
                    MenuItem("Контрольная на время…", R.drawable.ic_timer) { moreMenu = false; examDialog = true }
                    MenuItem((if (ctl.autoCheck) "✓ " else "") + "Проверять, когда остановлюсь", R.drawable.ic_eye) { moreMenu = false; ctl.toggleAutoCheck() }
                    if (!BuildConfig.MASS) {
                        MenuItem((if (ctl.subjectMemory) "✓ " else "") + "Память предмета", R.drawable.ic_layers) {
                            moreMenu = false
                            ctl.toggleSubjectMemory()
                        }
                        MenuItem(
                            ctl.indexingStatus ?: "Индексировать рукопись",
                            R.drawable.ic_search,
                        ) {
                            moreMenu = false
                            ctl.indexCurrentNotebookHandwriting()
                        }
                    }
                    MenuItem(if (panel) "Скрыть чат наставника" else "Открыть чат наставника", R.drawable.ic_panel) { moreMenu = false; onTogglePanel() }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MenuSectionHeader("Тетрадь и панель")
                    MenuItem("Настроить верхнюю панель…", R.drawable.ic_tune) {
                        moreMenu = false
                        customizeBarDialog = true
                    }
                    if (!isWide) {
                        MenuItem(if (ctl.toolBarExpanded) "Свернуть панель кистей" else "Развернуть панель кистей", R.drawable.ic_pen) {
                            moreMenu = false
                            ctl.toggleToolBarExpanded()
                        }
                    }
                    MenuItem(if (ctl.lockMode) "✓ Фиксация листа (2 пальца)" else "Фиксация листа (2 пальца)", if (ctl.lockMode) R.drawable.ic_lock else R.drawable.ic_unlock) {
                        moreMenu = false
                        ctl.toggleLockMode()
                    }
                    MenuItem(if (subj.isNotEmpty()) "Предмет: $subj" else "Задать предмет…", R.drawable.ic_layers) { moreMenu = false; choosingSubject = true }
                    MenuItem("Переименовать", R.drawable.ic_pen) { moreMenu = false; renaming = true }
                    if (ctl.pages.size > 1) {
                        MenuItem("Удалить текущую страницу", R.drawable.ic_trash) { moreMenu = false; deletePageConfirm = true }
                    }
                    MenuItem("Очистить страницу", R.drawable.ic_eraser) { moreMenu = false; clearPageConfirm = true }
                }
                DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }, containerColor = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(18.dp)) {
                    MenuItem("Открыть рядом с конспектом", R.drawable.ic_book) { addMenu = false; onLibrary() }
                    HorizontalDivider(color = Brand.Line)
                    MenuItem("Сфотографировать", R.drawable.ic_camera) { addMenu = false; importers.camera() }
                    MenuItem("Фото из галереи", R.drawable.ic_image) { addMenu = false; importers.gallery() }
                    MenuItem("Страницы из PDF", R.drawable.ic_pdf) { addMenu = false; importers.pdf() }
                }
            }
        }

        // Если не хватает места в верхней строке, тонкая полоса кистей 34.dp размещается сразу под верхней строкой
        if (!isWide && ctl.toolBarExpanded) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
                TopToolBar(ctl, Modifier.fillMaxWidth())
            }
        }
    }
    if (clearPageConfirm) {
        AlertDialog(
            onDismissRequest = { clearPageConfirm = false },
            title = { Text("Очистить страницу?") },
            text = {
                Text(
                    "Все записи и вырезки на текущем листе будут удалены. При необходимости их можно вернуть кнопкой «Отменить».",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                InkButton("Очистить", danger = true) {
                    ctl.clearPage()
                    clearPageConfirm = false
                }
            },
            dismissButton = { SoftButton("Отмена") { clearPageConfirm = false } },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
        )
    }
    if (deletePageConfirm) {
        AlertDialog(
            onDismissRequest = { deletePageConfirm = false },
            title = { Text("Удалить страницу ${ctl.index + 1}?") },
            text = { Text("Страница будет удалена из тетради.", color = MaterialTheme.colorScheme.onSurfaceVariant) },
            confirmButton = {
                InkButton("Удалить", danger = true) {
                    ctl.deletePage()
                    deletePageConfirm = false
                }
            },
            dismissButton = { SoftButton("Отмена") { deletePageConfirm = false } },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
        )
    }
    if (renaming && meta != null) {
        var text by remember { mutableStateOf(meta.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Название тетради") },
            text = { AppTextField(text, { text = it }, "Например: Матанализ, пределы") },
            confirmButton = { InkButton("Сохранить") { ctl.rename(text); renaming = false } },
            dismissButton = { SoftButton("Отмена") { renaming = false } },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(28.dp),
        )
    }
    if (choosingSubject && meta != null) {
        var subjectText by remember { mutableStateOf(meta.subject) }
        AlertDialog(
            onDismissRequest = { choosingSubject = false },
            title = { Text("Группа конспекта") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Выберите существующую группу или введите новую:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (existingSubjects.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ChipButton("Без группы", selected = subjectText.isBlank()) {
                                subjectText = ""
                            }
                            existingSubjects.forEach { s ->
                                ChipButton(s, selected = subjectText.trim() == s) {
                                    subjectText = s
                                }
                            }
                        }
                    }
                    AppTextField(subjectText, { subjectText = it }, "Название группы", placeholder = "Например: Физика, Матанализ")
                }
            },
            confirmButton = {
                InkButton("Сохранить") {
                    ctl.setSubject(subjectText)
                    choosingSubject = false
                }
            },
            dismissButton = { SoftButton("Отмена") { choosingSubject = false } },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(28.dp),
        )
    }
}

@Composable
private fun MenuSectionHeader(title: String) {
    Text(
        title.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = Brand.InkSoft,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
    )
}

@Composable
private fun MenuItem(text: String, icon: Int, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null, tint = Brand.Ink, modifier = Modifier.size(20.dp)) },
        onClick = onClick,
    )
}

/** Диалог редактирования верхней панели конспекта: перестановка элементов, добавление и скрытие. */
@Composable
internal fun NotebookTopBarEditorDialog(
    items: List<NotebookBarItem>,
    onSave: (List<NotebookBarItem>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(items) { mutableStateOf(items) }
    val hidden = remember(draft) { NotebookBarItem.entries.filter { it !in draft } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Верхняя панель конспекта") },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Меняй порядок кнопок стрелками, убирай лишние или добавляй нужные. Кнопки «Назад» и «Ещё ⋯» закреплены.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "На панели (${draft.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = Brand.Ink,
                )
                if (draft.isEmpty()) {
                    Text(
                        "Все дополнительные кнопки скрыты. Добавь нужные из списка ниже.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Brand.InkSoft,
                    )
                }
                draft.forEachIndexed { idx, item ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Brand.Ink.copy(alpha = 0.045f))
                            .border(0.7.dp, Brand.Line.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            painterResource(barItemIcon(item)),
                            contentDescription = null,
                            tint = Brand.Accent,
                            modifier = Modifier.size(17.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(item.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.description, style = MaterialTheme.typography.bodySmall, color = Brand.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        BarIcon(R.drawable.ic_chevron_left, "Сдвинуть влево", enabled = idx > 0) {
                            draft = NotebookBarItem.moveLeft(draft, item)
                            onSave(draft)
                        }
                        BarIcon(R.drawable.ic_chevron, "Сдвинуть вправо", enabled = idx < draft.lastIndex) {
                            draft = NotebookBarItem.moveRight(draft, item)
                            onSave(draft)
                        }
                        BarIcon(R.drawable.ic_close, "Убрать с панели") {
                            draft = NotebookBarItem.removeItem(draft, item)
                            onSave(draft)
                        }
                    }
                }
                if (hidden.isNotEmpty()) {
                    HorizontalDivider(color = Brand.Line.copy(alpha = 0.5f))
                    Text(
                        "Добавить на панель",
                        style = MaterialTheme.typography.labelLarge,
                        color = Brand.Ink,
                    )
                    hidden.forEach { item ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .border(0.7.dp, Brand.Line.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                                .clickable {
                                    draft = NotebookBarItem.addItem(draft, item)
                                    onSave(draft)
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painterResource(barItemIcon(item)),
                                contentDescription = null,
                                tint = Brand.InkSoft,
                                modifier = Modifier.size(17.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(item.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.description, style = MaterialTheme.typography.bodySmall, color = Brand.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(painterResource(R.drawable.ic_plus), contentDescription = "Добавить", tint = Brand.Accent, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { InkButton("Готово", onClick = onDismiss) },
        dismissButton = {
            SoftButton("Сбросить") {
                draft = NotebookBarItem.DEFAULT_ORDER
                onReset()
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(26.dp),
    )
}

private fun barItemIcon(item: NotebookBarItem): Int = when (item) {
    NotebookBarItem.TITLE -> R.drawable.ic_notebook
    NotebookBarItem.PAGES -> R.drawable.ic_pages
    NotebookBarItem.ADD_PAGE -> R.drawable.ic_plus
    NotebookBarItem.LOCK -> R.drawable.ic_lock
    NotebookBarItem.UNDO -> R.drawable.ic_undo
    NotebookBarItem.REDO -> R.drawable.ic_redo
    NotebookBarItem.TOOL_BAR_TOGGLE -> R.drawable.ic_pen
    NotebookBarItem.PAPER -> R.drawable.ic_notebook
    NotebookBarItem.IMPORT -> R.drawable.ic_camera
    NotebookBarItem.EXPORT_PDF -> R.drawable.ic_pdf
    NotebookBarItem.AUTO_CHECK -> R.drawable.ic_eye
    NotebookBarItem.CLEAR -> R.drawable.ic_eraser
    NotebookBarItem.AUDIO_INK -> R.drawable.ic_mic
    NotebookBarItem.CHAT -> R.drawable.ic_panel
}

/** Круглая стеклянная кнопка вызова наставника с живым маскотом (показывает отсчёт и размышление). */
@Composable
internal fun MascotBarButton(
    thinking: Boolean,
    autoCheckProgress: Float = 0f,
    gazeTarget: Offset? = null,
    description: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val stops = Brand.mascotColor.resolveStops(Brand.Accent.toArgb())
    val btnShape = if (Brand.experimental) RoundedCornerShape(11.dp) else CircleShape
    Box(
        Modifier
            .size(34.dp)
            .then(
                if (active) Modifier.clip(btnShape).background(Brand.Accent.copy(alpha = 0.22f))
                else Modifier.glass(btnShape, 4.dp, strong = true)
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (autoCheckProgress > 0.02f && !thinking) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize().padding(1.5.dp)) {
                drawArc(
                    color = Color(stops.midArgb),
                    startAngle = -90f,
                    sweepAngle = autoCheckProgress * 360f,
                    useCenter = false,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = 2.dp.toPx(),
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    ),
                )
            }
        }
        MascotIcon(thinking = thinking, sizeDp = 24.dp, gazeTarget = gazeTarget)
    }
}

/** Круглая стеклянная кнопка панели; [active] — включённое состояние (графитовая). */
@Composable
internal fun BarButton(icon: Int, description: String, enabled: Boolean = true, active: Boolean = false, onClick: () -> Unit) {
    val tint = when {
        active -> Brand.OnInk
        enabled -> Brand.Ink
        else -> Brand.Ink.copy(alpha = 0.3f)
    }
    val exp = Brand.experimental
    val btnShape = if (exp) RoundedCornerShape(11.dp) else CircleShape
    Box(
        Modifier
            .size(34.dp)
            .then(
                if (active) Modifier
                    .clip(btnShape)
                    .background(Brand.Accent)
                    .then(if (exp) Modifier.border(0.75.dp, Color.White.copy(alpha = 0.28f), btnShape) else Modifier)
                else Modifier.glass(btnShape, 4.dp, strong = true),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun BarIcon(icon: Int, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = if (enabled) Brand.Ink else Brand.Ink.copy(alpha = 0.25f), modifier = Modifier.size(16.dp))
    }
}

/** Бумага: превью и выбор — для этой страницы или для всей тетради. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PaperDialog(ctl: NotebookController, onDismiss: () -> Unit) {
    var all by remember { mutableStateOf(false) }
    val current = ctl.page?.paper
    val hasBg = ctl.page?.background != null
    val infinite = ctl.isInfinite
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Лист и бумага") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (!hasBg) {
                    Segmented(
                        options = listOf(false to "Лист A4", true to "Бесконечное"),
                        selected = infinite,
                        onSelect = { on -> ctl.setInfiniteCanvas(on, allPages = all) },
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Paper.entries.forEach { p ->
                        val on = p == current
                        Column(
                            Modifier
                                .width(92.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    if (all) ctl.setPaperAll(p) else ctl.setPaper(p)
                                    onDismiss()
                                }
                                .padding(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f / 1.414f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(PageDrawer.PAPER))
                                    .border(if (on) 2.dp else 1.dp, if (on) Brand.Accent else Brand.Line, RoundedCornerShape(10.dp)),
                            ) { PaperPreview(p) }
                            Text(p.label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { all = !all }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Для всей тетради", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    AppSwitch(all) { all = it }
                }
                if (ctl.page?.background != null) {
                    Text("На фото и страницах PDF разлиновка рисуется поверх картинки.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { SoftButton("Закрыть", onClick = onDismiss) },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(28.dp),
    )
}

@Composable
private fun FocusTimerDialog(
    state: app.nastavnik.study.FocusTimerState,
    onStart: (workMin: Int, breakMin: Int) -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit,
) {
    val presets = listOf(
        (25 to 5) to "25 / 5 мин",
        (50 to 10) to "50 / 10 мин",
        (15 to 3) to "15 / 3 мин",
    )
    var selected by remember { mutableStateOf(state.workMinutes to state.breakMinutes) }
    if (presets.none { it.first == selected }) selected = 25 to 5
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Таймер фокуса") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Компактный таймер Помодоро в верхней панели тетради — помогает не отвлекаться и делать короткие перерывы." +
                        if (state.completedSessions > 0) "\nЗавершено сессий: ${state.completedSessions}." else "",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Segmented(presets, selected) { selected = it }
            }
        },
        confirmButton = {
            InkButton(if (state.active) "Перезапустить" else "Запустить", icon = R.drawable.ic_timer) {
                onStart(selected.first, selected.second)
            }
        },
        dismissButton = {
            if (state.active) SoftButton("Остановить", onClick = onStop) else SoftButton("Отмена", onClick = onDismiss)
        },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(28.dp),
    )
}
