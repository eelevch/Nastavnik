package app.nastavnik.ui.learn

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.nastavnik.learn.TopicStatus
import app.nastavnik.ui.mass.MassButton
import app.nastavnik.ui.mass.MassButtonKind
import app.nastavnik.ui.mass.MassCard
import app.nastavnik.ui.mass.MassColors
import kotlin.math.roundToInt

/**
 * Кольцо прогресса с круглыми концами от −90° и контентом по центру.
 */
@Composable
fun ProgressRing(
    progress: Float,
    size: Dp,
    stroke: Dp,
    color: Color,
    track: Color? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) {
    val mc = MassColors.current
    val trackColor = track ?: mc.line
    val clamped = progress.coerceIn(0f, 1f)
    val animated by animateFloatAsState(clamped, tween(350), label = "ringProgress")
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
                color = trackColor,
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
 * Сегментированная шкала освоения программы (8dp) + спокойная легенда без нулевых пунктов.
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
    val mc = MassColors.current
    val total = (mastered + learning + gaps + unknown).coerceAtLeast(0)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(CircleShape)
                .background(mc.surfaceAlt),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (total > 0) {
                if (mastered > 0) Box(Modifier.weight(mastered.toFloat()).height(8.dp).background(mc.success))
                if (learning > 0) Box(Modifier.weight(learning.toFloat()).height(8.dp).background(mc.warning))
                if (gaps > 0) Box(Modifier.weight(gaps.toFloat()).height(8.dp).background(mc.danger))
                if (unknown > 0) Box(Modifier.weight(unknown.toFloat()).height(8.dp).background(mc.line))
            }
        }

        val items = buildList {
            if (mastered > 0) add(Triple("Освоено $mastered", mc.success, mastered))
            if (learning > 0) add(Triple("В процессе $learning", mc.warning, learning))
            if (gaps > 0) add(Triple("Пробелы $gaps", mc.danger, gaps))
            if (unknown > 0 && mastered + learning + gaps == 0) add(Triple("Не проверено $unknown", mc.inkMuted, unknown))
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
                        Text(label, style = MaterialTheme.typography.bodySmall, color = mc.inkSoft)
                    }
                }
            }
        }
    }
}

/**
 * Спокойная акцентная карточка действия в стиле «Тихая полка».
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
    val mc = MassColors.current
    MassCard(
        modifier = modifier,
        backgroundColor = mc.surface,
        contentPadding = PaddingValues(18.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = mc.ink,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = mc.inkSoft,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (progress != null) {
                val pct = (progress.coerceIn(0f, 1f) * 100).roundToInt()
                ProgressRing(
                    progress = progress,
                    size = 68.dp,
                    stroke = 6.dp,
                    color = mc.accent,
                    track = mc.line,
                ) {
                    Text(
                        ringLabel ?: "$pct%",
                        style = MaterialTheme.typography.titleSmall,
                        color = mc.ink,
                    )
                }
            }
        }

        MassButton(
            text = ctaText,
            onClick = onCta,
            modifier = Modifier.fillMaxWidth(),
            kind = MassButtonKind.Primary,
            icon = ctaIcon,
        )
    }
}

/**
 * Компактная плитка действия в палитре «Тихая полка».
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
    val mc = MassColors.current
    MassCard(
        modifier = modifier.heightIn(min = 128.dp),
        onClick = onClick,
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(tintSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            if (!badge.isNullOrBlank()) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(mc.surfaceAlt)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(badge, style = MaterialTheme.typography.labelSmall, color = mc.inkSoft, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = mc.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                caption,
                style = MaterialTheme.typography.bodySmall,
                color = mc.inkSoft,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Карточка темы для горизонтальной ленты «Что подтянуть».
 */
@Composable
fun TopicFocusCard(
    title: String,
    status: TopicStatus,
    detail: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val mc = MassColors.current
    val statusColor = topicStatusColor(status)
    MassCard(
        modifier = modifier
            .width(196.dp)
            .heightIn(min = 120.dp),
        onClick = onClick,
        contentPadding = PaddingValues(14.dp),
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
                style = MaterialTheme.typography.labelSmall,
                color = statusColor,
                maxLines = 1,
            )
        }
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = mc.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!detail.isNullOrBlank()) {
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = mc.inkSoft,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val WEEK_DAY_LABELS = listOf("П", "В", "С", "Ч", "П", "С", "В")

/**
 * Спокойный недельный ритм: 7 точек без цифр и навязчивых «стриков».
 */
@Composable
fun WeekDots(
    active: Set<Int>,
    today: Int,
    modifier: Modifier = Modifier,
) {
    val mc = MassColors.current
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
                    color = if (isToday) mc.accentText else mc.inkMuted,
                )
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (isActive) mc.accent else mc.line)
                        .then(
                            if (isToday) Modifier.border(1.5.dp, mc.accent, CircleShape) else Modifier,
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
    val mc = MassColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = mc.ink,
        )
        if (trailing != null) trailing()
        if (action != null && onAction != null) {
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(
                        interactionSource = interaction,
                        indication = ripple(),
                        role = Role.Button,
                        onClick = onAction,
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = action,
                    style = MaterialTheme.typography.labelLarge,
                    color = mc.accentText,
                )
            }
        }
    }
}

/** Прижатая к низу панель ввода/действий с учётом навигационной панели и клавиатуры. */
@Composable
fun BottomBar(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val mc = MassColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = mc.surface,
        contentColor = mc.ink,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            HorizontalDivider(thickness = 1.dp, color = mc.line)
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

@Composable
internal fun topicStatusColor(status: TopicStatus): Color {
    val mc = MassColors.current
    return when (status) {
        TopicStatus.MASTERED -> mc.success
        TopicStatus.LEARNING -> mc.warning
        TopicStatus.GAP -> mc.danger
        TopicStatus.NO_DATA -> mc.inkMuted
    }
}

internal fun TopicStatus.shortLabel(): String = when (this) {
    TopicStatus.MASTERED -> "Освоено"
    TopicStatus.LEARNING -> "В процессе"
    TopicStatus.GAP -> "Пробел"
    TopicStatus.NO_DATA -> "Не проверено"
}
