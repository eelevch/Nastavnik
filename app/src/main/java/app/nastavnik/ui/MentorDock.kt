package app.nastavnik.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.nastavnik.BuildConfig
import app.nastavnik.R
import app.nastavnik.ai.QuickAction
import app.nastavnik.session.AnswerUi
import app.nastavnik.session.AskKind
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private enum class DockMode { IDLE, COMPOSE }

/**
 * Живой наставник-компаньон прямо в углу листа тетради:
 * - tap — быстрый вопрос / возврат скрытого ответа;
 * - long press — голосовой вопрос;
 * - double tap — открыть полный чат;
 * положение можно изменить перетаскиванием.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BoxScope.MentorDock(
    ctl: NotebookController,
    answer: AnswerUi?,
    busy: Boolean,
    listening: Boolean,
    voiceRms: Float,
    partialVoiceText: String,
    problem: String?,
    isSpeaking: Boolean,
    onToggleVoice: () -> Unit,
    onAsk: (String, AskKind) -> Unit,
    onSpeak: (AnswerUi) -> Unit,
    onOpenChat: () -> Unit,
    onOpenSettings: () -> Unit,
    gazeTarget: Offset?,
) {
    var mode by rememberSaveable(ctl.notebookId) { mutableStateOf(DockMode.IDLE) }
    var dismissedSeq by rememberSaveable(ctl.notebookId) { mutableLongStateOf(0L) }
    var unreadSeq by rememberSaveable(ctl.notebookId) { mutableLongStateOf(0L) }
    var bubbleTouchedAt by remember { mutableLongStateOf(0L) }
    var expandedText by remember(answer?.seq) { mutableStateOf(false) }
    var moreChips by remember(mode) { mutableStateOf(false) }
    var question by rememberSaveable(ctl.notebookId) { mutableStateOf("") }
    var dragDismissPx by remember(answer?.seq) { mutableFloatStateOf(0f) }

    val density = LocalDensity.current

    // Убрано автоматическое уклонение (penNearBottom / dodge), из-за которого при письме маркером внизу
    // кнопка хаотично прыгала из стороны в сторону. Теперь кнопка стабильна и свободно перетаскивается куда удобно.
    val alignEnd = ctl.dockX >= 0.5f
    val openBelow = ctl.dockY < 0.34f

    val pending = answer != null && answer.actions.isNotEmpty() && ctl.actionStates[answer.seq] == "PENDING"
    val hasContent = answer != null && (answer.marks.isNotEmpty() || answer.errorText != null || pending)
    val showReply = mode != DockMode.COMPOSE &&
        answer != null &&
        answer.seq != dismissedSeq &&
        hasContent &&
        !(ctl.writing && !pending)

    // Короткий «кивок» орба при поступлении нового ответа и сброс dismissedSeq.
    val nodY = remember { Animatable(0f) }
    var prevSeq by rememberSaveable(ctl.notebookId) { mutableLongStateOf(0L) }
    LaunchedEffect(answer?.seq, hasContent) {
        val seq = answer?.seq ?: 0L
        if (seq != 0L && seq != prevSeq && hasContent) {
            prevSeq = seq
            dismissedSeq = 0L
            unreadSeq = 0L
            dragDismissPx = 0f
            nodY.animateTo(-4f, spring(dampingRatio = 0.55f, stiffness = 700f))
            nodY.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 450f))
        }
    }

    // Автоскрытие обычного ответа через 14 с после завершения стриминга и последнего касания
    // (если студент развернул длинный ответ — не прячем его, пока читает).
    LaunchedEffect(showReply, answer?.seq, answer?.streaming, pending, answer?.errorText, bubbleTouchedAt, expandedText) {
        val current = answer ?: return@LaunchedEffect
        if (showReply && !expandedText && !current.streaming && !pending && current.errorText == null) {
            delay(14_000L)
            dismissedSeq = current.seq
            unreadSeq = current.seq
        }
    }

    BackHandler(enabled = mode == DockMode.COMPOSE) { mode = DockMode.IDLE }

    val origin = TransformOrigin(if (alignEnd) 1f else 0f, if (openBelow) 0f else 1f)
    val enterAnim = fadeIn(tween(160, easing = Motion.TelegramOut)) +
        scaleIn(spring(dampingRatio = 0.68f, stiffness = 520f), initialScale = 0.80f, transformOrigin = origin) +
        slideInVertically(spring(dampingRatio = 0.78f, stiffness = 480f)) { if (openBelow) -it / 7 else it / 7 }
    val exitAnim = fadeOut(tween(130, easing = Motion.Accelerate)) +
        scaleOut(tween(140, easing = Motion.Accelerate), targetScale = 0.88f, transformOrigin = origin)

    val stops = Brand.mascotColor.resolveStops(Brand.Accent.toArgb())
    val glowColor = Color(stops.midArgb)
    val glowAlpha by animateFloatAsState(
        targetValue = if (busy || listening) 0.35f else 0.18f,
        animationSpec = tween(260),
        label = "orbGlow",
    )

    val pulse = rememberInfiniteTransition(label = "orbPulse")
    val breatheScaleState = pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.035f,
        animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "orbBreathe",
    )
    val badgeAlphaState = pulse.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "badgePulse",
    )

    val latestToggleVoice by rememberUpdatedState(onToggleVoice)
    val latestOpenChat by rememberUpdatedState(onOpenChat)

    var orbPressed by remember { mutableStateOf(false) }
    var draggingOrb by remember { mutableStateOf(false) }
    var dragPosX by remember { mutableFloatStateOf(0f) }
    var dragPosY by remember { mutableFloatStateOf(0f) }
    val pressScaleState = animateFloatAsState(
        targetValue = when {
            draggingOrb -> 1.08f
            orbPressed -> 0.90f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 560f),
        label = "orbPress",
    )
    val shouldBreathe = mode == DockMode.IDLE && !busy && !draggingOrb
    val showBadge = !showReply && ((unreadSeq != 0L && answer?.seq == unreadSeq) || pending)
    val colAlign = if (alignEnd) Alignment.End else Alignment.Start

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(3f),
    ) {
        val scale = ctl.dockScale / 100f
        val orbSizeDp = 62.dp * scale
        val padDp = 12.dp
        val orbPx = with(density) { orbSizeDp.toPx() }
        val padPx = with(density) { padDp.toPx() }
        val maxWpx = with(density) { maxWidth.toPx() }
        val maxHpx = with(density) { maxHeight.toPx() }
        val minX = padPx
        val maxX = (maxWpx - orbPx - padPx).coerceAtLeast(minX)
        val minY = padPx
        val maxY = (maxHpx - orbPx - padPx).coerceAtLeast(minY)
        val spanX = (maxX - minX).coerceAtLeast(1f)
        val spanY = (maxY - minY).coerceAtLeast(1f)

        val orbX = if (draggingOrb) dragPosX else (minX + spanX * ctl.dockX).coerceIn(minX, maxX)
        val orbY = if (draggingOrb) dragPosY else (minY + spanY * ctl.dockY).coerceIn(minY, maxY)

        // Всплывающие элементы (голос, статус, композер, ответ) — рядом с орбом, не двигая его.
        val popupMaxW = (maxWidth - 24.dp).coerceAtMost(356.dp).coerceAtLeast(220.dp)
        val popupHorizontalBias = ((ctl.dockX * 2f) - 1f).coerceIn(-1f, 1f)
        val popupVerticalBias = if (openBelow) -1f else 1f
        val popupTopPad = if (openBelow) with(density) { (orbY + orbPx + 8.dp.toPx()).toDp() }.coerceAtLeast(12.dp) else 12.dp
        val popupBottomPad = if (!openBelow) with(density) { (maxHpx - orbY + 8.dp.toPx()).toDp() }.coerceAtLeast(12.dp) else 12.dp

        Column(
            modifier = Modifier
                .align(BiasAlignment(popupHorizontalBias, popupVerticalBias))
                .padding(start = 12.dp, end = 12.dp, top = popupTopPad, bottom = popupBottomPad)
                .widthIn(max = popupMaxW),
            horizontalAlignment = colAlign,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 1. Живая фраза голосового ввода
            AnimatedVisibility(visible = listening, enter = enterAnim, exit = exitAnim) {
                Row(
                    Modifier
                        .glass(CircleShape, 8.dp, strong = true)
                        .border(0.8.dp, Brand.Accent.copy(alpha = 0.45f), CircleShape)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val b1 by animateDpAsState((6 + voiceRms * 12).dp, label = "dv1")
                        val b2 by animateDpAsState((9 + voiceRms * 15).dp, label = "dv2")
                        val b3 by animateDpAsState((5 + voiceRms * 10).dp, label = "dv3")
                        Box(Modifier.width(2.5.dp).height(b1).clip(CircleShape).background(Brand.Accent))
                        Box(Modifier.width(2.5.dp).height(b2).clip(CircleShape).background(Brand.Accent))
                        Box(Modifier.width(2.5.dp).height(b3).clip(CircleShape).background(Brand.Accent))
                    }
                    Text(
                        if (partialVoiceText.isNotBlank()) "«$partialVoiceText»" else "Слушаю…",
                        style = MaterialTheme.typography.bodySmall,
                        color = Brand.Ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 2. Компактный статус размышления при busy
            AnimatedVisibility(visible = busy && mode != DockMode.COMPOSE && !showReply, enter = enterAnim, exit = exitAnim) {
                val statusText = answer?.status ?: "Смотрю на лист…"
                Box(
                    Modifier
                        .glass(CircleShape, 8.dp, strong = true)
                        .border(0.7.dp, Brand.Line, CircleShape)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    AnimatedContent(
                        targetState = statusText,
                        transitionSpec = {
                            (fadeIn(tween(160)) + slideInVertically { it / 3 })
                                .togetherWith(fadeOut(tween(120)) + slideOutVertically { -it / 3 })
                        },
                        label = "dockStatus",
                    ) { txt ->
                        Text(txt, style = MaterialTheme.typography.bodySmall, color = Brand.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // 3. Композер быстрого вопроса
            AnimatedVisibility(visible = mode == DockMode.COMPOSE && !busy, enter = enterAnim, exit = exitAnim) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .glass(RoundedCornerShape(26.dp), 12.dp, strong = true)
                        .border(0.8.dp, Brand.Line, RoundedCornerShape(26.dp))
                        .animateContentSize(spring(dampingRatio = 0.85f, stiffness = 400f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    problem?.let { p ->
                        StatusLine(p, Tone.ERROR)
                        if (p.contains("настройки", ignoreCase = true)) LinkText("Открыть настройки", onClick = onOpenSettings)
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NoScreenshotToggleButton(
                            active = ctl.textOnlyChat,
                            onClick = { ctl.toggleTextOnlyChat() },
                        )
                        VoiceWaveButton(listening = listening, voiceRms = voiceRms, onClick = onToggleVoice)
                        CompactInputField(
                            value = question,
                            onValueChange = { question = it },
                            onSend = {
                                if (question.isNotBlank()) {
                                    val q = question.trim()
                                    question = ""
                                    mode = DockMode.IDLE
                                    onAsk(q, AskKind.USER)
                                }
                            },
                            enabled = !busy,
                            placeholder = if (ctl.textOnlyChat) "Без скрина…" else "Свой вопрос…",
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Brand.Ink.copy(alpha = if (Brand.dark) 0.14f else 0.06f))
                                .clickable {
                                    mode = DockMode.IDLE
                                    onOpenChat()
                                }
                                .semantics { contentDescription = "Открыть чат" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(painterResource(R.drawable.ic_panel), contentDescription = null, tint = Brand.InkSoft, modifier = Modifier.size(16.dp))
                        }
                    }

                    val primaryActions = remember {
                        val wanted = setOf(QuickAction.NEXT_STEP, QuickAction.FIND_ERROR, QuickAction.CHECK_ANSWER)
                        ASKS.filter { it.action in wanted }
                    }
                    val extraActions = remember {
                        val wanted = setOf(QuickAction.NEXT_STEP, QuickAction.FIND_ERROR, QuickAction.CHECK_ANSWER)
                        ASKS.filter { it.action !in wanted }
                    }
                    val shownChips = if (moreChips) primaryActions + extraActions else primaryActions

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        shownChips.forEachIndexed { idx, a ->
                            StaggeredDockChip(index = idx) {
                                QuickChip(
                                    title = a.title,
                                    icon = a.icon,
                                    highlight = false,
                                    enabled = !busy,
                                    onClick = {
                                        mode = DockMode.IDLE
                                        onAsk(a.action.prompt, AskKind.QUICK)
                                    },
                                )
                            }
                        }
                        if (!moreChips && extraActions.isNotEmpty()) {
                            StaggeredDockChip(index = primaryActions.size) {
                                QuickChip(
                                    title = "Ещё",
                                    icon = R.drawable.ic_chevron,
                                    highlight = false,
                                    enabled = !busy,
                                    onClick = { moreChips = true },
                                )
                            }
                        }
                    }

                    // Нижняя служебная строка: память предмета (Сириус) и компактный размер сферы
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!BuildConfig.MASS) {
                            Row(
                                Modifier
                                    .clip(CircleShape)
                                    .background(if (ctl.subjectMemory) Brand.Accent.copy(alpha = 0.14f) else Brand.Ink.copy(alpha = 0.05f))
                                    .border(
                                        0.7.dp,
                                        if (ctl.subjectMemory) Brand.Accent.copy(alpha = 0.4f) else Brand.Line.copy(alpha = 0.5f),
                                        CircleShape,
                                    )
                                    .clickable { ctl.toggleSubjectMemory() }
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                                    .semantics {
                                        contentDescription = if (ctl.subjectMemory) "Память предмета включена" else "Память предмета выключена"
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_layers),
                                    contentDescription = null,
                                    tint = if (ctl.subjectMemory) Brand.Accent else Brand.InkSoft,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    "Предмет",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (ctl.subjectMemory) Brand.Accent else Brand.InkSoft,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Row(
                            Modifier
                                .height(26.dp)
                                .clip(CircleShape)
                                .background(Brand.Ink.copy(alpha = 0.05f))
                                .border(0.6.dp, Brand.Line.copy(alpha = 0.65f), CircleShape),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(24.dp)
                                    .clickable { ctl.resizeDock(ctl.dockScale - 25) }
                                    .semantics { contentDescription = "Уменьшить кнопку наставника" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("−", style = MaterialTheme.typography.labelMedium, color = Brand.InkSoft)
                            }
                            Text(
                                "${ctl.dockScale}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = Brand.InkSoft,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clickable { ctl.resizeDock(100) }
                                    .padding(horizontal = 4.dp)
                                    .semantics { contentDescription = "Сбросить размер кнопки наставника" },
                            )
                            Box(
                                Modifier
                                    .size(24.dp)
                                    .clickable { ctl.resizeDock(ctl.dockScale + 25) }
                                    .semantics { contentDescription = "Увеличить кнопку наставника" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("+", style = MaterialTheme.typography.labelMedium, color = Brand.InkSoft)
                            }
                        }
                    }

                    Text(
                        "Удерживай — голос · двойной тап — чат",
                        style = MaterialTheme.typography.labelSmall,
                        color = Brand.InkSoft.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 4. Речевой пузырь ответа / разрешения с хвостиком к орбу
            AnimatedVisibility(visible = showReply, enter = enterAnim, exit = exitAnim) {
                val a = answer ?: return@AnimatedVisibility
                val shape = remember(alignEnd, openBelow) { bubbleShape(tailEnd = alignEnd, tailTop = openBelow) }
                val dismissThresholdPx = with(density) { 60.dp.toPx() }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .offset { IntOffset(0, dragDismissPx.roundToInt()) }
                        .pointerInput(a.seq) {
                            detectDragGestures(
                                onDragEnd = {
                                    if (dragDismissPx > dismissThresholdPx) {
                                        dismissedSeq = a.seq
                                        unreadSeq = 0L
                                    }
                                    dragDismissPx = 0f
                                },
                                onDragCancel = { dragDismissPx = 0f },
                            ) { change, dragAmount ->
                                change.consume()
                                bubbleTouchedAt = System.currentTimeMillis()
                                val delta = dragAmount.y + if (alignEnd) dragAmount.x * 0.5f else -dragAmount.x * 0.5f
                                dragDismissPx = (dragDismissPx + delta).coerceIn(0f, dismissThresholdPx * 1.6f)
                            }
                        }
                        .glass(shape, 12.dp, strong = true)
                        .border(0.8.dp, Brand.Line, shape)
                        .animateContentSize(spring(dampingRatio = 0.85f, stiffness = 400f))
                        .padding(
                            start = 14.dp,
                            end = 14.dp,
                            top = if (openBelow) 22.dp else 12.dp,
                            bottom = if (openBelow) 12.dp else 22.dp,
                        ),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        a.errorText?.let { err ->
                            StatusLine(err, Tone.ERROR)
                            if (a.error?.needsSettings == true) LinkText("Настройки", onClick = onOpenSettings)
                        }

                        val firstMark = a.marks.firstOrNull()
                        if (firstMark != null) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                var textOverflow by remember(firstMark.text) { mutableStateOf(false) }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    val displayText = if (a.streaming) "${firstMark.text} ▍" else firstMark.text
                                    RichText(
                                        text = displayText,
                                        sizePx = 15,
                                        streaming = a.streaming,
                                        maxLines = if (expandedText) Int.MAX_VALUE else 4,
                                        overflow = TextOverflow.Ellipsis,
                                        onTextLayout = { res -> if (!expandedText) textOverflow = res.hasVisualOverflow },
                                    )
                                    if (textOverflow || expandedText) {
                                        Text(
                                            if (expandedText) "Свернуть ↑" else "Ещё ▾",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Brand.Accent,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier
                                                .clickable {
                                                    bubbleTouchedAt = System.currentTimeMillis()
                                                    expandedText = !expandedText
                                                }
                                                .padding(vertical = 2.dp),
                                        )
                                    }
                                    if (a.marks.size > 1) {
                                        Text(
                                            "+${a.marks.size - 1} в чате",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Brand.InkSoft,
                                            modifier = Modifier.clickable(onClick = onOpenChat).padding(vertical = 2.dp),
                                        )
                                    }
                                }
                                Box(
                                    Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            dismissedSeq = a.seq
                                            unreadSeq = 0L
                                        }
                                        .semantics { contentDescription = "Закрыть ответ" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(painterResource(R.drawable.ic_close), contentDescription = null, tint = Brand.InkSoft, modifier = Modifier.size(14.dp))
                                }
                            }
                        } else if (pending) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Box(
                                    Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            dismissedSeq = a.seq
                                            unreadSeq = 0L
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(painterResource(R.drawable.ic_close), contentDescription = null, tint = Brand.InkSoft, modifier = Modifier.size(14.dp))
                                }
                            }
                        }

                        if (pending) {
                            PermissionCard(
                                actions = a.actions,
                                state = "PENDING",
                                onApprove = { ctl.approveActions(a) },
                                onDismiss = { ctl.dismissActions(a) },
                            )
                        } else if (!a.streaming && firstMark != null) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (firstMark.box != null) {
                                    Text(
                                        "Показать",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Brand.InkSoft,
                                        modifier = Modifier.clickable {
                                            bubbleTouchedAt = System.currentTimeMillis()
                                            ctl.focusMark(1)
                                        }.padding(vertical = 2.dp),
                                    )
                                }
                                Box(
                                    Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            bubbleTouchedAt = System.currentTimeMillis()
                                            onSpeak(a)
                                        }
                                        .semantics { contentDescription = "Озвучить" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(painterResource(R.drawable.ic_volume), contentDescription = null, tint = Brand.InkSoft, modifier = Modifier.size(15.dp))
                                }
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "Чат",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Brand.Accent,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.clickable(onClick = onOpenChat).padding(vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Сам живой орб: свободно перетаскивается в любую точку листа и запоминает позицию.
        Box(
            modifier = Modifier
                .offset { IntOffset(orbX.roundToInt(), (orbY + nodY.value.dp.toPx()).roundToInt()) }
                .size(orbSizeDp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp * scale)
                    .graphicsLayer {
                        val b = if (shouldBreathe) breatheScaleState.value else 1f
                        val s = b * pressScaleState.value
                        scaleX = s
                        scaleY = s
                    }
                    .drawBehind {
                        val glowR = (size.minDimension * 0.85f).coerceAtLeast(1f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(glowColor.copy(alpha = if (draggingOrb) 0.45f else glowAlpha), Color.Transparent),
                                radius = glowR,
                            ),
                            radius = glowR,
                        )
                    }
                    .glass(CircleShape, 10.dp, strong = true)
                    .then(if (draggingOrb) Modifier.border(1.5.dp, Brand.Accent.copy(alpha = 0.7f), CircleShape) else Modifier)
                    .pointerInput(minX, maxX, minY, maxY, spanX, spanY) {
                        detectDragGestures(
                            onDragStart = {
                                draggingOrb = true
                                orbPressed = false
                                mode = DockMode.IDLE
                                dragPosX = (minX + spanX * ctl.dockX).coerceIn(minX, maxX)
                                dragPosY = (minY + spanY * ctl.dockY).coerceIn(minY, maxY)
                            },
                            onDragEnd = {
                                val nx = ((dragPosX - minX) / spanX).coerceIn(0f, 1f)
                                val ny = ((dragPosY - minY) / spanY).coerceIn(0f, 1f)
                                draggingOrb = false
                                ctl.moveDock(nx, ny)
                            },
                            onDragCancel = {
                                draggingOrb = false
                            },
                        ) { change, dragAmount ->
                            change.consume()
                            dragPosX = (dragPosX + dragAmount.x).coerceIn(minX, maxX)
                            dragPosY = (dragPosY + dragAmount.y).coerceIn(minY, maxY)
                        }
                    }
                    .pointerInput(answer?.seq, listening, unreadSeq, dismissedSeq) {
                        detectTapGestures(
                            onPress = {
                                orbPressed = true
                                tryAwaitRelease()
                                orbPressed = false
                            },
                            onTap = {
                                if (draggingOrb) return@detectTapGestures
                                if (listening) {
                                    latestToggleVoice()
                                } else if (unreadSeq != 0L && answer != null && unreadSeq == answer.seq && dismissedSeq == answer.seq) {
                                    dismissedSeq = 0L
                                    unreadSeq = 0L
                                } else {
                                    mode = if (mode == DockMode.IDLE) DockMode.COMPOSE else DockMode.IDLE
                                }
                            },
                            onLongPress = {
                                if (!draggingOrb) latestToggleVoice()
                            },
                            onDoubleTap = {
                                if (!draggingOrb) {
                                    mode = DockMode.IDLE
                                    latestOpenChat()
                                }
                            },
                        )
                    }
                    .semantics {
                        contentDescription = "Наставник: нажми — вопрос, потяни — перенести, удерживай — голос, двойное нажатие — чат"
                    },
                contentAlignment = Alignment.Center,
            ) {
                val writingNow = ctl.writing
                if (!busy && !writingNow) {
                    Canvas(Modifier.fillMaxSize().padding(2.dp)) {
                        val progress = ctl.autoCheckProgress
                        if (progress > 0.02f) {
                            drawArc(
                                color = glowColor,
                                startAngle = -90f,
                                sweepAngle = progress * 360f,
                                useCenter = false,
                                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
                            )
                        }
                    }
                }
                val hasError = answer?.errorText != null || answer?.marks?.any { it.kind == app.nastavnik.ai.MarkKind.ERROR } == true
                val isHappy = answer?.done == true || answer?.allGood == true
                MascotIcon(
                    thinking = busy,
                    speaking = isSpeaking,
                    listening = listening,
                    happy = !busy && isHappy,
                    alert = !busy && hasError,
                    voiceLevel = voiceRms,
                    sizeDp = 46.dp * scale,
                    gazeTarget = gazeTarget,
                )
            }

            if (showBadge) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(9.dp)
                        .graphicsLayer { alpha = badgeAlphaState.value }
                        .clip(CircleShape)
                        .background(Brand.Accent),
                )
            }
        }
    }
}

@Composable
private fun StaggeredDockChip(index: Int, content: @Composable () -> Unit) {
    val alpha = remember(index) { Animatable(0f) }
    val ty = remember(index) { Animatable(8f) }
    LaunchedEffect(index) {
        delay(index * 30L)
        alpha.animateTo(1f, tween(150))
    }
    LaunchedEffect(index) {
        delay(index * 30L)
        ty.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 500f))
    }
    Box(
        Modifier.graphicsLayer {
            this.alpha = alpha.value
            translationY = ty.value
        },
    ) {
        content()
    }
}

private fun bubbleShape(tailEnd: Boolean, tailTop: Boolean = false): Shape = GenericShape { size, _ ->
    val w = size.width
    val tailH = (size.height * 0.07f).coerceIn(14f, 24f)
    val bodyH = (size.height - tailH).coerceAtLeast(32f)
    val r = minOf(38f, w * 0.14f, bodyH * 0.42f)
    val tipX = (if (tailEnd) w - 42f else 42f).coerceIn(r + 16f, (w - r - 16f).coerceAtLeast(r + 16f))
    val halfBase = 12f

    if (tailTop) {
        val topY = tailH
        moveTo(r, topY)
        lineTo((tipX - halfBase).coerceAtLeast(r), topY)
        lineTo(tipX, 0f)
        lineTo((tipX + halfBase).coerceAtMost(w - r), topY)
        lineTo(w - r, topY)
        arcTo(Rect(w - 2 * r, topY, w, topY + 2 * r), -90f, 90f, false)
        lineTo(w, size.height - r)
        arcTo(Rect(w - 2 * r, size.height - 2 * r, w, size.height), 0f, 90f, false)
        lineTo(r, size.height)
        arcTo(Rect(0f, size.height - 2 * r, 2 * r, size.height), 90f, 90f, false)
        lineTo(0f, topY + r)
        arcTo(Rect(0f, topY, 2 * r, topY + 2 * r), 180f, 90f, false)
        close()
    } else {
        moveTo(r, 0f)
        lineTo(w - r, 0f)
        arcTo(Rect(w - 2 * r, 0f, w, 2 * r), -90f, 90f, false)
        lineTo(w, bodyH - r)
        arcTo(Rect(w - 2 * r, bodyH - 2 * r, w, bodyH), 0f, 90f, false)

        lineTo((tipX + halfBase).coerceAtMost(w - r), bodyH)
        lineTo(tipX, size.height)
        lineTo((tipX - halfBase).coerceAtLeast(r), bodyH)

        lineTo(r, bodyH)
        arcTo(Rect(0f, bodyH - 2 * r, 2 * r, bodyH), 90f, 90f, false)
        lineTo(0f, r)
        arcTo(Rect(0f, 0f, 2 * r, 2 * r), 180f, 90f, false)
        close()
    }
}
