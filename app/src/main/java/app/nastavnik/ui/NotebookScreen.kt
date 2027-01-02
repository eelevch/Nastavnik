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

/**
 * Тетрадь: пишешь стилусом прямо в приложении, а наставник рядом — в панели справа. Его заметки не закрывают
 * записи: на листе только подсветка и номер, а текст — в панели под тем же номером.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotebookScreen(
    notebookId: Long,
    onBack: () -> Unit,
    onCleanReady: () -> Unit,
    onSettings: () -> Unit,
    onOpenNotebook: (Long) -> Unit = {},
    debugDemoTick: Int = 0,
    pendingAsk: String? = null,
    onPendingAskConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ctl = remember(notebookId) { NotebookController(context.app, notebookId, scope) }
    var tips by remember { mutableStateOf(false) }
    LaunchedEffect(notebookId, debugDemoTick) {
        if (!ctl.loaded) {
            ctl.load()
            // Первый раз — коротко, как устроен лист.
            if (ctl.loaded && !context.app.settings.editorTipsShown()) tips = true
        } else if (BuildConfig.DEBUG) {
            NotebookVisionDemoStart.take(notebookId)?.let { mode ->
                ctl.applyDebugVisionDemoWhenReady(mode)
            }
        }
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(ctl, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) ctl.flushSave()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            ctl.close()
        }
    }
    val close = {
        ctl.close(discardUnused = true)
        onBack()
    }
    ctl.loadError?.let { problem ->
        AlertDialog(
            onDismissRequest = close,
            title = { Text("Не удалось открыть тетрадь") },
            text = { Text(problem) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { scope.launch { ctl.load() } }) { Text("Повторить") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = close) { Text("Назад") } },
        )
    }
    if (ctl.saveFailed) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Правки ещё не сохранены") },
            text = { Text("Проверьте свободное место на устройстве. При выходе можно потерять последние изменения.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { ctl.flushSave() }) { Text("Повторить") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = close) { Text("Выйти") } },
        )
    }
    BackHandler(onBack = close)

    val state by ctl.mentor.state.collectAsState()
    val effectiveAnswer = state.answer ?: ctl.debugVisionAnswer
    val effectiveSilentOkAt = if (ctl.debugSilentOkAt > 0L) ctl.debugSilentOkAt else state.silentOkAt
    LaunchedEffect(state.answer, ctl.index) { ctl.refreshMarks(state.answer) }

    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val wide = screenWidthDp >= 840
    // Окно чата больше не открывается само: с наставником можно общаться прямо на листе.
    var panel by rememberSaveable(notebookId) { mutableStateOf(false) }
    BackHandler(enabled = ctl.selection != null) { ctl.clearSelection() }
    BackHandler(enabled = panel) { panel = false }
    val dock = rememberReferenceDock(notebookId) { if (!wide) panel = false }
    DisposableEffect(ctl, dock, wide) {
        ctl.onOpenReferencePage = { bookId, pageIndex ->
            scope.launch {
                val book = context.app.references.find(bookId)
                if (book != null) {
                    if (!wide) panel = false
                    dock.openAt(book, pageIndex)
                } else {
                    ctl.showHint("Учебник не найден на этом устройстве")
                }
            }
        }
        onDispose { ctl.onOpenReferencePage = null }
    }
    var quickProblem by remember { mutableStateOf<String?>(null) }
    val settingsRepo = context.app.settings
    val appSettings by remember { settingsRepo.flow() }.collectAsStateWithLifecycle(initialValue = settingsRepo.load())
    val dockOn = appSettings.showAmbientMentor

    val speaker = context.app.speaker
    val isSpeaking by speaker.isSpeaking.collectAsState()
    var listening by remember { mutableStateOf(false) }
    var voiceRms by remember { mutableFloatStateOf(0f) }
    var partialVoiceText by remember { mutableStateOf("") }
    var speechProblem by remember { mutableStateOf<String?>(null) }

    fun askMentor(text: String, kind: AskKind) {
        val reason = context.app.settings.notReadyReason()
        if (reason != null) {
            quickProblem = if (app.nastavnik.BuildConfig.MASS) {
                "$reason. Открой «Настройки» → «ИИ-наставник»."
            } else {
                "$reason. Открой настройки → «Нейросеть»."
            }
            return
        }
        quickProblem = null
        speechProblem = null
        ctl.ask(text, kind)
    }

    LaunchedEffect(notebookId, ctl.loaded, pendingAsk) {
        val ask = pendingAsk
        if (ctl.loaded && !ask.isNullOrBlank()) {
            delay(250)
            onPendingAskConsumed()
            askMentor(ask, AskKind.QUICK)
        }
    }

    val speech = remember(ctl) {
        SpeechInput(context, object : SpeechInput.Callback {
            override fun onListening(active: Boolean) {
                listening = active
                if (!active) {
                    voiceRms = 0f
                    partialVoiceText = ""
                }
            }
            override fun onPartial(text: String) {
                partialVoiceText = text
            }
            override fun onResult(text: String) {
                listening = false
                voiceRms = 0f
                val query = text.trim()
                partialVoiceText = ""
                if (query.isNotBlank()) {
                    askMentor(query, AskKind.USER)
                }
            }
            override fun onError(message: String, needsPermission: Boolean) {
                listening = false
                voiceRms = 0f
                partialVoiceText = ""
                speechProblem = message
            }
            override fun onRmsChanged(rmsdB: Float) {
                voiceRms = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            }
        })
    }
    DisposableEffect(speech) {
        onDispose {
            speech.destroy()
            speaker.stop()
        }
    }

    LaunchedEffect(ctl.debugForcePanel) {
        ctl.debugForcePanel?.let { panel = it }
    }
    var panelWidthDp by rememberSaveable { mutableFloatStateOf(390f) }
    val minPanelWidthDp = 340f
    val maxPanelWidthDp = (screenWidthDp - 380f).coerceAtMost(screenWidthDp * 0.7f).coerceAtLeast(minPanelWidthDp)
    val effectivePanelWidth = panelWidthDp.coerceIn(minPanelWidthDp, maxPanelWidthDp)
    var pagesOpen by rememberSaveable { mutableStateOf(false) }
    val importers = rememberImporters(onImages = { ctl.addImages(it) }, onPdf = { ctl.addPdf(it) })
        // Лист всегда белый, как бумага; от темы зависит только стол вокруг него.
    val dark = Brand.dark
    val desk = Brand.Desk.toArgb()
    SideEffect { ctl.ink.setTheme(dark, desk) }

    val pdfExporter = rememberNotebookPdfExporter()
    val audioPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            ctl.startLectureRecording()
        } else {
            ctl.showHint("Нужен доступ к микрофону для «Аудио-чернил»")
        }
    }
    val requestLectureRecord: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            ctl.startLectureRecording()
        } else {
            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    val topBarScope = rememberCoroutineScope()
    val buildClean: () -> Unit = {
        topBarScope.launch {
            val images = ctl.pageImages()
            val clean = context.app.clean
            clean.cancel()
            clean.addImages(images)
            clean.build()
            onCleanReady()
        }
    }
    if (tips) EditorTips { tips = false; context.app.settings.setEditorTipsShown() }
    if (pagesOpen) {
        PagesOverview(
            ctl = ctl,
            onAdd = { ctl.addPage(ctl.page?.paper ?: Paper.GRID) },
            onExportPdf = { pdfExporter.exportController(ctl) },
        ) { pagesOpen = false }
    }
    TextDialog(ctl)

    val mentorGaze: Offset? = when {
        effectiveAnswer?.streaming == true && ctl.detectedPageLines.isNotEmpty() -> {
            val l = ctl.detectedPageLines[(ctl.debugVisionFocusIdx ?: 0).coerceIn(0, ctl.detectedPageLines.lastIndex)]
            Offset(
                x = -0.82f,
                y = (((l.centerY() / 1414f) - 0.35f) * 1.15f).coerceIn(-0.85f, 0.85f),
            )
        }
        else -> null
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(desk))
            .systemBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            NotebookTopBar(
                ctl = ctl,
                panel = panel,
                dockOn = dockOn,
                listening = listening,
                voiceRms = voiceRms,
                gazeTarget = mentorGaze,
                onBack = close,
                onOpenNotebook = { targetId ->
                    if (targetId != notebookId) {
                        ctl.close()
                        onOpenNotebook(targetId)
                    }
                },
                onToggleVoice = {
                    if (isSpeaking) speaker.stop()
                    speech.toggle()
                },
                onTogglePanel = { panel = !panel },
                onPages = { pagesOpen = true },
                onLibrary = { dock.choosing = true },
                hasBook = dock.reading != null,
                onExportPdf = { pdfExporter.exportController(ctl) },
                onBuildClean = buildClean,
                importers = importers,
            )
            val panelSlideState = animateFloatAsState(
                targetValue = if (panel && wide) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.92f, stiffness = 380f),
                label = "panelSlide",
            )
            // Наставник не закрывает лист, а сдвигает его: лист вписывается в оставшуюся слева часть.
            val insetPx = with(LocalDensity.current) { if (panel && wide) (effectivePanelWidth.dp + 12.dp).toPx() else 0f }
            LaunchedEffect(insetPx) { ctl.ink.setRightInset(insetPx) }
            ReferenceWorkspace(
                dock = dock,
                modifier = Modifier.fillMaxWidth().weight(1f),
                obstructed = panel && !wide,
                lassoFromEditor = ctl.editTool == app.nastavnik.ink.EditTool.LASSO,
                onExpand = { if (!wide) panel = false },
                onExplainSnippet = { crop, title, pg ->
                    ctl.askReferenceSnippet(crop, title, pg)
                    if (!dockOn) panel = true
                },
                onPasteSnippet = { crop, bookId, title, pgIdx ->
                    ctl.pasteReferenceSnippet(crop, bookId, title, pgIdx)
                },
            ) {
                BoxWithConstraints(
                    Modifier
                        .fillMaxSize()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                        // Обрезка обязательна: без неё лист (AndroidView) рисует стол поверх панели инструментов.
                        .clip(RoundedCornerShape(24.dp)),
                ) {
                    androidx.compose.runtime.key(ctl) {
                        AndroidView(
                            factory = { ctx ->
                                (ctl.ink.parent as? android.view.ViewGroup)?.removeView(ctl.ink)
                                ctl.attachContext(ctx)
                                ctl.ink
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    MentorVisionLayer(
                        ctl = ctl,
                        mentorAnswer = effectiveAnswer,
                        silentOkAt = effectiveSilentOkAt,
                        style = Brand.visionStyle,
                        modifier = Modifier.fillMaxSize(),
                    )
                    SelectionMenu(ctl, maxWidth, maxHeight)
                    EditorHint(ctl, Modifier.align(Alignment.TopCenter).padding(top = 14.dp))
                    if (ctl.loaded) {
                        LectureAudioHud(
                            ctl = ctl,
                            onRequestRecord = requestLectureRecord,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 12.dp, end = 12.dp)
                                .graphicsLayer {
                                    if (wide) {
                                        translationX = -panelSlideState.value * (effectivePanelWidth.dp.toPx() + 16.dp.toPx())
                                    }
                                },
                        )
                    }

                    val busyNow = state.busy || (ctl.debugVisionAnswer?.streaming == true)
                    if (!panel && dockOn && ctl.loaded) {
                        MentorDock(
                            ctl = ctl,
                            answer = effectiveAnswer,
                            busy = busyNow,
                            listening = listening,
                            voiceRms = voiceRms,
                            partialVoiceText = partialVoiceText,
                            problem = quickProblem ?: speechProblem,
                            isSpeaking = isSpeaking,
                            onToggleVoice = {
                                if (isSpeaking) speaker.stop()
                                speech.toggle()
                            },
                            onAsk = ::askMentor,
                            onSpeak = { ans ->
                                ans.marks.joinToString(". ") { it.text }
                                    .takeIf { it.isNotBlank() }
                                    ?.let(speaker::speak)
                            },
                            onOpenChat = { panel = true },
                            onOpenSettings = onSettings,
                            gazeTarget = mentorGaze,
                        )
                    }
                    // Скрытая навигация и закладки для бесконечного полотна (нижний левый угол)
                    if (ctl.isInfinite && ctl.loaded) {
                        InfiniteCanvasHud(
                            ctl = ctl,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 14.dp, bottom = 14.dp),
                        )
                    }
                    // На обычном листе A4 при изменении зума — компактная пилюля возврата к 100%.
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !ctl.isInfinite && abs(ctl.zoom - 1f) > 0.04f,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 16.dp)
                            .graphicsLayer {
                                if (wide) {
                                    translationX = -panelSlideState.value * (effectivePanelWidth.dp.toPx() + 16.dp.toPx()) * 0.5f
                                }
                            },
                        enter = fadeIn() + scaleIn(initialScale = 0.8f),
                        exit = fadeOut() + scaleOut(targetScale = 0.8f),
                    ) {
                        Text(
                            "${(ctl.zoom * 100).roundToInt()} %",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier
                                .glass(CircleShape, 6.dp, strong = true)
                                .clickable { ctl.fitWidth() }
                                .semantics { contentDescription = "По ширине листа" }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }

                    // Страница задачи ДЗ — плашка с проверкой.
                    HomeworkBar(
                        ctl,
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = 16.dp, end = 16.dp, bottom = 56.dp)
                            .graphicsLayer {
                                if (wide) {
                                    translationX = -panelSlideState.value * (effectivePanelWidth.dp.toPx() + 16.dp.toPx()) * 0.5f
                                }
                            },
                    )

                    androidx.compose.animation.AnimatedVisibility(
                        visible = (!ctl.loaded && ctl.loadError == null) || ctl.importing,
                        modifier = Modifier.align(Alignment.Center),
                        exit = fadeOut(),
                    ) { CircularProgressIndicator(color = Brand.Accent) }
                }
                if (wide) {
                    val fullPanelWidth = effectivePanelWidth.dp + 16.dp
                    Row(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .requiredWidth(fullPanelWidth)
                            .graphicsLayer {
                                val s = panelSlideState.value
                                translationX = (1f - s) * (size.width + 24.dp.toPx())
                                alpha = (s * 1.4f).coerceIn(0f, 1f)
                                compositingStrategy = if (s in 0.001f..0.999f) {
                                    CompositingStrategy.Offscreen
                                } else {
                                    CompositingStrategy.Auto
                                }
                            }
                            .then(if (!panel) Modifier.clearAndSetSemantics {} else Modifier),
                    ) {
                        PanelSplitter(
                            onDragDeltaDp = { deltaDp ->
                                panelWidthDp = (panelWidthDp - deltaDp).coerceIn(minPanelWidthDp, maxPanelWidthDp)
                            },
                        )
                        MentorPanel(
                            ctl = ctl,
                            listening = listening,
                            voiceRms = voiceRms,
                            partialVoiceText = partialVoiceText,
                            speechProblem = speechProblem,
                            onToggleVoice = {
                                if (isSpeaking) speaker.stop()
                                speech.toggle()
                            },
                            onAskExternal = ::askMentor,
                            onClose = { panel = false },
                            onCleanReady = onCleanReady,
                            onSettings = onSettings,
                            modifier = Modifier
                                .width(effectivePanelWidth.dp)
                                .fillMaxHeight()
                                .padding(top = 0.dp, end = 12.dp, bottom = 12.dp)
                                .imePadding(),
                        )
                    }
                }
            }
        }
        if (!wide) {
            val panelBottomSlideState = animateFloatAsState(
                targetValue = if (panel) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.92f, stiffness = 380f),
                label = "panelBottomSlide",
            )
            val panelHeight = (LocalConfiguration.current.screenHeightDp * 0.65f).dp
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(panelHeight)
                    .padding(12.dp)
                    .imePadding()
                    .graphicsLayer {
                        val s = panelBottomSlideState.value
                        translationY = (1f - s) * (size.height + 24.dp.toPx())
                        alpha = (s * 1.4f).coerceIn(0f, 1f)
                        compositingStrategy = if (s in 0.001f..0.999f) {
                            CompositingStrategy.Offscreen
                        } else {
                            CompositingStrategy.Auto
                        }
                    }
                    .then(if (!panel) Modifier.clearAndSetSemantics {} else Modifier),
            ) {
                MentorPanel(
                    ctl = ctl,
                    listening = listening,
                    voiceRms = voiceRms,
                    partialVoiceText = partialVoiceText,
                    speechProblem = speechProblem,
                    onToggleVoice = {
                        if (isSpeaking) speaker.stop()
                        speech.toggle()
                    },
                    onAskExternal = ::askMentor,
                    onClose = { panel = false },
                    onCleanReady = onCleanReady,
                    onSettings = onSettings,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/**
 * Интерактивный сплиттер (разделитель) между рабочей областью заметок и окном наставника на планшете.
 * Позволяет плавно регулировать ширину окна наставника пальцем или стилусом.
 */
@Composable
private fun PanelSplitter(
    onDragDeltaDp: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isDragging by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val onDrag by androidx.compose.runtime.rememberUpdatedState(onDragDeltaDp)
    val lineWidth by animateDpAsState(if (isDragging) 3.dp else 1.5.dp, label = "splitterLine")
    val handleWidth by animateDpAsState(if (isDragging) 8.dp else 5.dp, label = "splitterHandleW")
    val handleColor by animateColorAsState(if (isDragging) Brand.Accent else Brand.InkSoft.copy(alpha = 0.5f), label = "splitterHandleColor")
    val lineColor by animateColorAsState(if (isDragging) Brand.Accent else Brand.Line.copy(alpha = 0.65f), label = "splitterLineColor")

    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(20.dp)
            .pointerInput(density) {
                detectHorizontalDragGestures(
                    onDragStart = { isDragging = true },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        onDrag(dragAmount / density.density)
                    }
                )
            }
            .semantics { contentDescription = "Разделитель окна наставника" },
        contentAlignment = Alignment.Center,
    ) {
        // Тонкая линия-разделитель
        Box(
            Modifier
                .width(lineWidth)
                .fillMaxHeight()
                .padding(vertical = 12.dp)
                .clip(CircleShape)
                .background(lineColor)
        )
        // Ручка-ползунок для перетаскивания стилусом или пальцем
        Box(
            Modifier
                .size(handleWidth, 48.dp)
                .clip(CircleShape)
                .background(handleColor)
        )
    }
}

