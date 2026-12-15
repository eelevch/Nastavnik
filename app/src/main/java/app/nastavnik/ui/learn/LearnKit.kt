package app.nastavnik.ui.learn

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.nastavnik.learn.TopicStatus
import app.nastavnik.ui.Brand
import app.nastavnik.ui.LinkText
import app.nastavnik.ui.glass
import app.nastavnik.ui.pressable
import kotlin.math.roundToInt

/**
 * Кольцо прогресса в стиле Apple Fitness: дуга с круглыми концами от −90° и контентом по центру.
 */
@Composable
fun ProgressRing(
    progress: Float,
    size: Dp,
    stroke: Dp,
    color: Color,
    track: Color = Brand.Line,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) {
    val clamped = progress.coerceIn(0f, 1f)
    val animated by animateFloatAsState(clamped, tween(450), label = "ringProgress")
    val pct = (clamped * 100).roundToInt()

    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "Прогресс $pct%" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val strokePx = stroke.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            if (animated > 0.005f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * animated,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }
        content()
    }
}

/**
 * Сегментированная шкала освоения программы (10dp) + лаконичная легенда без нулевых пунктов.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MasteryBar(
    mastered: Int,
    learning: Int,
    gaps: Int,
    unknown: Int,
    modifier: Modifier = Modifier,
) {
    val total = (mastered + learning + gaps + unknown).coerceAtLeast(0)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(CircleShape)
                .background(Brand.Line),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (total > 0) {
                if (mastered > 0) Box(Modifier.weight(mastered.toFloat()).height(10.dp).background(Brand.Ok))
                if (learning > 0) Box(Modifier.weight(learning.toFloat()).height(10.dp).background(Brand.Theory))
                if (gaps > 0) Box(Modifier.weight(gaps.toFloat()).height(10.dp).background(Brand.Error))
                if (unknown > 0) Box(Modifier.weight(unknown.toFloat()).height(10.dp).background(Brand.Line))
            }
        }

        val items = buildList {
            if (mastered > 0) add(Triple("Освоено $mastered", Brand.Ok, mastered))
            if (learning > 0) add(Triple("В процессе $learning", Brand.Theory, learning))
            if (gaps > 0) add(Triple("Пробелы $gaps", Brand.Error, gaps))
            if (unknown > 0 && mastered + learning + gaps == 0) add(Triple("Не проверено $unknown", Brand.InkSoft, unknown))
        }
        if (items.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items.forEach { (label, dotColor, _) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/**
 * Главная акцентная карточка экрана с мягким градиентом, кольцом прогресса и контрастной кнопкой.
 */
@Composable
fun HeroCard(
    title: String,
    subtitle: String,
    ctaText: String,
    ctaIcon: Int? = null,
    progress: Float? = null,
    ringLabel: String? = null,
    onCta: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gradient = Brush.linearGradient(
        listOf(Brand.Accent, lerp(Brand.Accent, Color.Black, 0.28f)),
    )
    val fg = Brand.OnAccent
    val source = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(gradient)
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = fg,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = fg.copy(alpha = 0.85f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (progress != null) {
                val pct = (progress.coerceIn(0f, 1f) * 100).roundToInt()
                ProgressRing(
                    progress = progress,
                    size = 76.dp,
                    stroke = 8.dp,
                    color = fg,
                    track = fg.copy(alpha = 0.22f),
                ) {
                    Text(
                        ringLabel ?: "$pct%",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = fg,
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .pressable(source)
                .clip(CircleShape)
                .background(fg)
                .clickable(interactionSource = source, indication = ripple(), onClick = onCta)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            if (ctaIcon != null) {
                Icon(painterResource(ctaIcon), contentDescription = null, tint = Brand.Accent, modifier = Modifier.size(18.dp))
            }
            Text(
                ctaText,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Brand.Accent,
            )
        }
    }
}

/**
 * Компактная плитка действия (ставится по две в ряд через Modifier.weight(1f)).
 */
@Composable
fun ActionTile(
    icon: Int,
    title: String,
    caption: String,
    tint: Color,
    tintSoft: Color,
    badge: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .heightIn(min = 136.dp)
            .pressable(source)
            .glass(RoundedCornerShape(24.dp))
            .clickable(interactionSource = source, indication = ripple(), onClick = onClick)
            .padding(18.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(tintSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            }
            if (!badge.isNullOrBlank()) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(Brand.Ink.copy(alpha = 0.07f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(badge, style = MaterialTheme.typography.labelSmall, color = Brand.InkSoft, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Карточка темы для горизонтальной ленты «Что подтянуть» без повторяющихся процентов.
 */
@Composable
fun TopicFocusCard(
    title: String,
    status: TopicStatus,
    detail: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColor = topicStatusColor(status)
    val source = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .width(196.dp)
            .heightIn(min = 128.dp)
            .pressable(source)
            .glass(RoundedCornerShape(24.dp))
            .clickable(interactionSource = source, indication = ripple(), onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(statusColor),
            )
            Text(
                status.shortLabel(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = statusColor,
                maxLines = 1,
            )
        }
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!detail.isNullOrBlank()) {
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val WEEK_DAY_LABELS = listOf("П", "В", "С", "Ч", "П", "С", "В")

/**
 * Спокойный недельный ритм: 7 точек без цифр и навязчивых «стриков».
 * [active] — индексы активных дней недели (0 = пн … 6 = вс), [today] — текущий день.
 */
@Composable
fun WeekDots(
    active: Set<Int>,
    today: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WEEK_DAY_LABELS.forEachIndexed { i, label ->
            val isActive = i in active
            val isToday = i == today
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isToday) Brand.Accent else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (isActive) Brand.Accent else Brand.Line)
                        .then(
                            if (isToday) Modifier.border(1.5.dp, Brand.Accent, CircleShape) else Modifier,
                        ),
                )
            }
        }
    }
}

/** Спокойный заголовок секции в обычном регистре с опциональной ссылкой справа. */
@Composable
fun SectionHeader(
    title: String,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (trailing != null) trailing()
        if (action != null && onAction != null) {
            LinkText(action, onClick = onAction)
        }
    }
}

/** Прижатая к низу панель ввода/действий с учётом навигационной панели и клавиатуры. */
@Composable
fun BottomBar(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Brand.Paper,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            HorizontalDivider(color = Brand.Line)
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}

internal fun topicStatusColor(status: TopicStatus): Color = when (status) {
    TopicStatus.MASTERED -> Brand.Ok
    TopicStatus.LEARNING -> Brand.Theory
    TopicStatus.GAP -> Brand.Error
    TopicStatus.NO_DATA -> Brand.InkSoft
}

internal fun TopicStatus.shortLabel(): String = when (this) {
    TopicStatus.MASTERED -> "Освоено"
    TopicStatus.LEARNING -> "В процессе"
    TopicStatus.GAP -> "Пробел"
    TopicStatus.NO_DATA -> "Не проверено"
}
