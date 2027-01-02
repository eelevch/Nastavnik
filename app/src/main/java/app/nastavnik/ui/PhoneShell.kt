package app.nastavnik.ui

import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import app.nastavnik.ink.NotebookMeta
import app.nastavnik.ink.PageDrawer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.schedule.Lesson
import app.nastavnik.schedule.ScheduleNow
import app.nastavnik.study.ruPlural
import app.nastavnik.theme.TabBarPosition
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class PhoneTab(val title: String, val icon: Int) {
    TODAY("Сегодня", R.drawable.ic_home),
    SCHEDULE("Расписание", R.drawable.ic_calendar),
    GRADES("Оценки", R.drawable.ic_chart),
    SETTINGS("Настройки", R.drawable.ic_tune),
}

/**
 * Телефон: только то, что нужно в дороге и между парами — сегодня (с конспектами), расписание, оценки и настройки.
 */
@Composable
fun PhoneShell(
    tab: PhoneTab,
    onTab: (PhoneTab) -> Unit,
    tabBarPosition: TabBarPosition = TabBarPosition.BOTTOM,
    sideCapsuleBias: Float = 0.78f,
    showSideCapsuleLabels: Boolean = true,
    showBottomTabLabels: Boolean = true,
    resumeTick: Int,
    go: (String) -> Unit,
    openNotebook: (Long) -> Unit = {},
    onRunDiagnostic: () -> Unit = {},
) {
    val context = LocalContext.current
    val isLowRam = remember(context) {
        (context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice == true
    }
    val useRealBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isLowRam && tabBarPosition == TabBarPosition.BOTTOM
    val contentLayer = rememberGraphicsLayer()
    var rootHeightPx by remember { mutableIntStateOf(0) }

    val bottomInset = when (tabBarPosition) {
        TabBarPosition.BOTTOM -> if (showBottomTabLabels) 96.dp else 80.dp
        TabBarPosition.BOTTOM_CAPSULE -> if (showBottomTabLabels) 88.dp else 76.dp
        TabBarPosition.LEFT, TabBarPosition.RIGHT, TabBarPosition.BOTH -> 24.dp
    }
    val capsuleItems = PhoneTab.entries.map { entry ->
        CapsuleTabItem(
            title = entry.title,
            icon = entry.icon,
            isSelected = entry == tab,
            onClick = { onTab(entry) },
        )
    }

    Box(Modifier.fillMaxSize().paperBackdrop()) {
        CompositionLocalProvider(LocalBottomBarInset provides bottomInset) {
            Box(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { rootHeightPx = it.height }
                    .then(
                        if (useRealBlur) {
                            Modifier.drawWithContent {
                                contentLayer.record {
                                    this@drawWithContent.drawContent()
                                }
                                drawLayer(contentLayer)
                            }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        // Вкладки — упругий скользящий параллакс в стиле Telegram.
                        val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        (fadeIn(tween(240, easing = Motion.TelegramOut)) + slideInHorizontally(tween(280, easing = Motion.TelegramOut)) { (it * 0.14f * dir).toInt() })
                            .togetherWith(fadeOut(tween(150, easing = Motion.Accelerate)) + slideOutHorizontally(tween(260, easing = Motion.TelegramOut)) { (-it * 0.12f * dir).toInt() })
                    },
                    label = "tab",
                    modifier = Modifier.fillMaxSize(),
                ) { t ->
                    when (t) {
                        PhoneTab.TODAY -> TodayTab(resumeTick, go, onTab = onTab, openNotebook = openNotebook)
                        PhoneTab.SCHEDULE -> ScheduleScreen(onBack = null)
                        PhoneTab.GRADES -> GradesScreen(onBack = null, onSettings = { onTab(PhoneTab.SETTINGS) }, onLks = { go(MainActivity.SCREEN_LKS) })
                        PhoneTab.SETTINGS -> SettingsScreen(
                            onBack = null,
                            onAppearance = { go(MainActivity.SCREEN_APPEARANCE) },
                            onOnboarding = { go(MainActivity.SCREEN_ONBOARDING) },
                            onLks = { go(MainActivity.SCREEN_LKS) },
                            go = go,
                            onRunDiagnostic = onRunDiagnostic,
                        )
                    }
                }
            }
        }
        when (tabBarPosition) {
            TabBarPosition.BOTTOM -> TabBar(
                tab = tab,
                onTab = onTab,
                showLabels = showBottomTabLabels,
                modifier = Modifier.align(Alignment.BottomCenter),
                contentLayer = if (useRealBlur) contentLayer else null,
                rootHeightPx = rootHeightPx,
            )
            TabBarPosition.BOTTOM_CAPSULE -> PhoneBottomCapsule(
                items = capsuleItems,
                showLabels = showBottomTabLabels,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
            TabBarPosition.LEFT, TabBarPosition.RIGHT, TabBarPosition.BOTH -> EdgeBezelCapsule(
                items = capsuleItems,
                enableLeft = tabBarPosition.hasLeftEdge(),
                enableRight = tabBarPosition.hasRightEdge(),
                showLabels = showSideCapsuleLabels,
                verticalBias = sideCapsuleBias,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Нижняя панель без подложки сзади (как в Яндекс Музыке): значки и подписи парят поверх
 * глубокого прогрессивного размытия контента без сплошной карточки и пилюли.
 */
@Composable
private fun TabBar(
    tab: PhoneTab,
    onTab: (PhoneTab) -> Unit,
    showLabels: Boolean = true,
    modifier: Modifier,
    contentLayer: GraphicsLayer? = null,
    rootHeightPx: Int = 0,
) {
    TabRowBar(
        items = PhoneTab.entries.map { Triple(it.title, it.icon, it == tab) },
        onClick = { onTab(PhoneTab.entries[it]) },
        showLabels = showLabels,
        modifier = modifier,
        contentLayer = contentLayer,
        rootHeightPx = rootHeightPx,
    )
}

/** Панель вкладок без подложки с прогрессивным размытием; [onClick] — номер вкладки. */
@Composable
fun TabRowBar(
    items: List<Triple<String, Int, Boolean>>,
    onClick: (Int) -> Unit,
    modifier: Modifier,
    showLabels: Boolean = true,
    contentLayer: GraphicsLayer? = null,
    rootHeightPx: Int = 0,
) {
    val density = LocalDensity.current
    var barHeightPx by remember { mutableIntStateOf(0) }
    val hasBlur = Brand.iosStyle.blur > 0 && contentLayer != null && rootHeightPx > 0 && barHeightPx > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val fade = Brush.verticalGradient(
        0.00f to Color.Transparent,
        0.14f to Brand.Paper.copy(alpha = if (hasBlur) 0.28f else 0.38f),
        0.34f to Brand.Paper.copy(alpha = if (hasBlur) 0.68f else 0.80f),
        0.56f to Brand.Paper.copy(alpha = if (hasBlur) 0.88f else 0.95f),
        0.78f to Brand.Paper.copy(alpha = if (hasBlur) 0.95f else 0.99f),
        1.00f to Brand.Paper.copy(alpha = if (hasBlur) 0.98f else 1.00f),
    )
    Box(
        modifier
            .fillMaxWidth()
            .onSizeChanged { barHeightPx = it.height },
    ) {
        if (hasBlur) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            Brush.verticalGradient(
                                0.00f to Color.Transparent,
                                0.16f to if (Brand.telegramIos) Color.Transparent else Color.Black.copy(alpha = 0.65f),
                                0.32f to if (Brand.telegramIos) Color.Transparent else Color.Black,
                                0.40f to Color.Black,
                                1.00f to Color.Black,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                Box(
                    Modifier
                        .matchParentSize()
                        .clipToBounds()
                        .graphicsLayer {
                            val r = with(density) { Brand.iosStyle.blur.dp.toPx() }
                            renderEffect = BlurEffect(r, r, TileMode.Mirror)
                        }
                        .drawWithContent {
                            if (contentLayer.size.width > 0 && contentLayer.size.height > 0) {
                                translate(top = -(rootHeightPx - barHeightPx).toFloat()) {
                                    drawLayer(contentLayer)
                                }
                            }
                        },
                )
            }
        }
        val ios = Brand.telegramIos
        if (!ios) Box(Modifier.matchParentSize().background(fade))
        val exp = Brand.experimental
        val tg = Brand.telegram
        val haptic = LocalHapticFeedback.current
        val selIdx = items.indexOfFirst { it.third }.coerceAtLeast(0)
        var prevIdx by remember { mutableIntStateOf(selIdx) }
        var movingForward by remember { mutableStateOf(true) }
        if (selIdx != prevIdx) {
            movingForward = selIdx > prevIdx
            prevIdx = selIdx
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = if (tg) 26.dp else if (showLabels) 58.dp else 52.dp)
                .navigationBarsPadding(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                Modifier
                    .then(
                        when {
                            tg -> Modifier
                                .widthIn(max = 420.dp)
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                                .then(
                                    if (ios) Modifier.shadow(10.dp, CircleShape)
                                        .background(Brand.Glass.copy(alpha = if (hasBlur) Brand.iosStyle.opacity / 100f else maxOf(0.96f, Brand.iosStyle.opacity / 100f)))
                                        .border(0.7.dp, Color.White.copy(alpha = if (Brand.dark) 0.24f else 0.95f), CircleShape)
                                    else Modifier.glass(CircleShape, 16.dp, strong = true),
                                )
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                            exp -> Modifier
                                .widthIn(max = 460.dp)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .glass(RoundedCornerShape(22.dp), 12.dp, strong = true)
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                            else -> Modifier.fillMaxWidth()
                        },
                    )
                    .height(if (tg) (if (showLabels) 56.dp else 48.dp) else if (showLabels) 60.dp else 52.dp),
            ) {
            if ((exp || tg) && items.isNotEmpty()) {
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                    val slotW = maxWidth / items.size
                    val fastSpec = remember { spring<androidx.compose.ui.unit.Dp>(dampingRatio = 0.78f, stiffness = 600f) }
                    val tailSpec = remember { spring<androidx.compose.ui.unit.Dp>(dampingRatio = 0.74f, stiffness = 340f) }
                    val targetStart = slotW * selIdx
                    val targetEnd = slotW * (selIdx + 1)
                    val animStart by androidx.compose.animation.core.animateDpAsState(
                        targetValue = targetStart,
                        animationSpec = if (tg) (if (movingForward) tailSpec else fastSpec) else spring(dampingRatio = 0.80f, stiffness = 520f),
                        label = "tabPillStart",
                    )
                    val animEnd by androidx.compose.animation.core.animateDpAsState(
                        targetValue = targetEnd,
                        animationSpec = if (tg) (if (movingForward) fastSpec else tailSpec) else spring(dampingRatio = 0.80f, stiffness = 520f),
                        label = "tabPillEnd",
                    )
                    val pillWidth = (animEnd - animStart).coerceAtLeast(slotW)
                    Box(
                        Modifier
                            .offset { androidx.compose.ui.unit.IntOffset(animStart.roundToPx(), 0) }
                            .width(pillWidth)
                            .fillMaxHeight()
                            .padding(horizontal = if (tg) 2.dp else 4.dp, vertical = if (tg) 2.dp else 5.dp),
                    ) {
                        if (ios) {
                            Box(Modifier.fillMaxSize().background(Brand.Ink.copy(alpha = if (Brand.dark) 0.15f else 0.07f), CircleShape))
                        } else {
                            val pillShape = if (tg) CircleShape else RoundedCornerShape(14.dp)
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .clip(pillShape)
                                    .background(
                                        if (tg) {
                                            Brush.verticalGradient(
                                                listOf(
                                                    Brand.Accent.copy(alpha = if (Brand.dark) 0.28f else 0.16f),
                                                    Brand.Accent.copy(alpha = if (Brand.dark) 0.16f else 0.09f),
                                                ),
                                            )
                                        } else {
                                            Brush.verticalGradient(
                                                listOf(
                                                    Brand.Accent.copy(alpha = if (Brand.dark) 0.24f else 0.14f),
                                                    Brand.Accent.copy(alpha = if (Brand.dark) 0.10f else 0.06f),
                                                ),
                                            )
                                        },
                                    )
                                    .border(
                                        0.75.dp,
                                        if (tg) Brand.Accent.copy(alpha = if (Brand.dark) 0.42f else 0.24f)
                                        else Brand.Accent.copy(alpha = if (Brand.dark) 0.38f else 0.22f),
                                        pillShape,
                                    ),
                            )
                        }
                        if (exp) {
                            // Светящаяся студийная полоска активной вкладки снизу
                            Box(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 2.dp)
                                    .width(22.dp)
                                    .height(2.5.dp)
                                    .clip(CircleShape)
                                    .background(Brand.Accent),
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxSize()) {
                items.forEachIndexed { i, (title, icon, sel) ->
                    val fg by animateColorAsState(
                        if (sel) Brand.Accent else if (ios) Brand.Ink else Brand.InkSoft.copy(alpha = if (tg) 0.80f else 0.68f),
                        tween(220, easing = Motion.Emphasized),
                        label = "tabColor",
                    )
                    val iconScale by animateFloatAsState(
                        if (sel && !ios) (if (tg) 1.12f else if (showLabels) 1.08f else 1.10f) else 1f,
                        spring(dampingRatio = if (tg) 0.56f else 0.88f, stiffness = 560f),
                        label = "tabIconScale",
                    )
                    val source = remember { MutableInteractionSource() }
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pressable(source)
                            .clickable(source, indication = null) {
                                if (!sel && Brand.iosStyle.vibration) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClick(i)
                            }
                            .then(if (showLabels || exp || tg) Modifier else Modifier.padding(bottom = 11.dp))
                            .semantics { contentDescription = title; selected = sel },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = if (showLabels || exp || tg) Arrangement.Center else Arrangement.Bottom,
                    ) {
                        Icon(
                            painterResource(icon),
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier
                                .size(if (ios) 25.dp else if (showLabels) 23.dp else 27.dp)
                                .graphicsLayer { scaleX = iconScale; scaleY = iconScale },
                        )
                        if (showLabels) {
                            Text(
                                title,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = if (ios) 10.sp else MaterialTheme.typography.labelSmall.fontSize,
                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = fg,
                                maxLines = 1,
                                modifier = Modifier.padding(top = 3.dp),
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

/** «Сегодня»: шапка с тем, что сейчас, и блоки из конструктора (кнопка «Изменить главную»). */
@Composable
private fun TodayTab(
    resumeTick: Int,
    go: (String) -> Unit,
    onTab: (PhoneTab) -> Unit,
    openNotebook: (Long) -> Unit,
) {
    val context = LocalContext.current
    val app = context.app
    val version by app.schedule.version.collectAsStateWithLifecycle()
    val now by produceState(LocalDateTime.now(), resumeTick) { while (true) { value = LocalDateTime.now(); delay(30_000) } }
    val lessons by produceState<List<Lesson>?>(null, version, resumeTick, now.toLocalDate()) { value = app.schedule.day(LocalDate.now()) }
    val sync by app.sync.status.collectAsStateWithLifecycle()
    val hasGroup = app.settings.scheduleGroup().isNotBlank()
    val journal by app.grades.journal.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { app.grades.refreshLks() }
    val avgGrade = journal?.averageMark
    var editing by remember { mutableStateOf(false) }

    ScreenScaffold(title = "", onBack = null) {
        HomeHeader(now, dayStatus(lessons, now, hasGroup)) {
            RoundIconButton(R.drawable.ic_pen, "Изменить главную") { editing = !editing }
            if (app.sync.configured) SyncDot(sync.running, sync.ok) { app.sync.soon(0) }
            RoundIconButton(R.drawable.ic_search, "Поиск") { go(MainActivity.SCREEN_SEARCH) }
        }
        InAppUpdateBanner()
        QuickActionsStrip(
            onSchedule = { onTab(PhoneTab.SCHEDULE) },
            onGrades = { onTab(PhoneTab.GRADES) },
            onNotebooks = { go(MainActivity.SCREEN_NOTEBOOKS) },
            avgGrade = avgGrade,
        )
        HomeBoard(
            tablet = false,
            editing = editing,
            onDoneEditing = { editing = false },
            resumeTick = resumeTick,
            go = go,
            onSchedule = { onTab(PhoneTab.SCHEDULE) },
            extra = mapOf(
                "notebooks" to { PhoneNotebooksCard(resumeTick, go, openNotebook) },
            ),
        )
    }
}

/** Быстрые действия на телефоне: расписание, средний балл и конспекты. */
@Composable
private fun QuickActionsStrip(
    onSchedule: () -> Unit,
    onGrades: () -> Unit,
    onNotebooks: () -> Unit,
    avgGrade: Double?,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QuickChip(icon = R.drawable.ic_calendar, title = "Пары", onClick = onSchedule)
        QuickChip(
            icon = R.drawable.ic_chart,
            title = if (avgGrade != null) "Балл %.2f".format(Locale.forLanguageTag("ru"), avgGrade) else "Оценки",
            badgeColor = avgGrade?.let { markColor("%.1f".format(Locale.US, it)) },
            onClick = onGrades,
        )
        QuickChip(icon = R.drawable.ic_notebook, title = "Конспекты", onClick = onNotebooks)
    }
}

@Composable
private fun QuickChip(
    icon: Int,
    title: String,
    badgeColor: Color? = null,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val chipShape = RoundedCornerShape(if (Brand.experimental) 13.dp else 16.dp)
    Row(
        Modifier
            .pressable(src)
            .clip(chipShape)
            .glass(chipShape, 6.dp)
            .clickable(src, indication = ripple(), onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = badgeColor ?: if (accent) Brand.Accent else Brand.Ink,
            modifier = Modifier.size(16.dp),
        )
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = badgeColor ?: if (accent) Brand.Accent else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

/** Точка синхронизации: дышит, пока идёт; зелёная — всё хорошо, красная — ошибка. */
@Composable
private fun SyncDot(running: Boolean, ok: Boolean, onClick: () -> Unit) {
    val pulse by animateFloatAsState(if (running) 1.4f else 1f, spring(dampingRatio = 0.3f, stiffness = 120f), label = "syncPulse")
    Box(Modifier.size(44.dp).glass(CircleShape, 6.dp, strong = true).clickable(onClick = onClick).semantics { contentDescription = "Синхронизировать" }, contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_cloud), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
        Box(
            Modifier.align(Alignment.TopEnd).padding(9.dp).size(8.dp).graphicsLayer { scaleX = pulse; scaleY = pulse }
                .clip(CircleShape).background(if (running) Brand.Accent else if (ok) Brand.Ok else Brand.Error),
        )
    }
}

/** Конспекты прямо на главном экране телефона в том же стеклянном стиле, что и «Расписание». */
@Composable
private fun PhoneNotebooksCard(
    resumeTick: Int,
    go: (String) -> Unit,
    openNotebook: (Long) -> Unit,
) {
    val context = LocalContext.current
    val nbs = context.app.notebooks
    val recent by produceState(emptyList<NotebookMeta>(), resumeTick) {
        value = withContext(Dispatchers.IO) { runCatching { nbs.store.list().take(6) }.getOrDefault(emptyList()) }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .enter()
            .glass(RoundedCornerShape(28.dp), 12.dp)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Конспекты", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            LinkText(if (recent.isNotEmpty()) "Все" else "Открыть") { go(MainActivity.SCREEN_NOTEBOOKS) }
        }
        if (recent.isEmpty()) {
            Text(
                "Тетради с планшета и PDF-конспекты появятся здесь.",
                style = MaterialTheme.typography.bodyMedium,
                color = Brand.InkSoft,
            )
            InkButton("Открыть конспекты", icon = R.drawable.ic_notebook) {
                go(MainActivity.SCREEN_NOTEBOOKS)
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                recent.forEach { m ->
                    PhoneNotebookMiniCard(m) { openNotebook(m.id) }
                }
            }
        }
    }
}

@Composable
private fun PhoneNotebookMiniCard(m: NotebookMeta, onOpen: () -> Unit) {
    val context = LocalContext.current
    val nbs = context.app.notebooks
    val thumb by produceState<ImageBitmap?>(null, m.id, m.updatedAt) {
        value = withContext(Dispatchers.IO) {
            val file = nbs.store.thumb(m.id)
            if (!file.exists()) runCatching { nbs.store.loadPages(m).firstOrNull()?.let { nbs.saveThumb(m, it) } }
            file.takeIf { it.exists() }?.let { runCatching { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }.getOrNull() }
        }
    }
    Column(
        Modifier
            .width(132.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f / 1.25f)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(PageDrawer.PAPER))
                .border(0.7.dp, Color(0x1A16161A), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val t = thumb
            if (t != null) {
                Image(
                    t,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    painterResource(R.drawable.ic_notebook),
                    contentDescription = null,
                    tint = Color(0x4D16161A),
                    modifier = Modifier.size(26.dp),
                )
            }
            if (m.audioTracks.isNotEmpty()) {
                Row(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xD90D1321))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_mic), contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                    Text("${m.audioTracks.size}", style = MaterialTheme.typography.labelSmall, color = Color.White)
                }
            }
            val subj = m.subject.trim()
            if (subj.isNotEmpty()) {
                Text(
                    subj,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Brand.Accent.copy(alpha = 0.92f))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
        Column(Modifier.padding(horizontal = 2.dp)) {
            Text(m.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${m.pages.size} стр.",
                style = MaterialTheme.typography.bodySmall,
                color = Brand.InkSoft,
                maxLines = 1,
            )
        }
    }
}

