package app.nastavnik.ui.mass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.nastavnik.R
import app.nastavnik.ui.Brand

/** Вкладки нижней навигации массовой редакции. */
enum class MassTab(val label: String, val icon: Int) {
    STUDY("Учёба", R.drawable.ic_book),
    NOTEBOOKS("Тетради", R.drawable.ic_notebook),
    ME("Я", R.drawable.ic_person),
}

/**
 * Изолированная цветовая система массовой редакции (не изменяет общие `Brand` / `Palettes` Сириуса).
 * Чистый белый фон (или глубокий `#131F24` в тёмной теме), сочные акценты и тактильные 3D-границы.
 */
@Immutable
data class MassPalette(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val border: Color,
    val borderEdge: Color,
    val ink: Color,
    val inkSoft: Color,
    val green: Color,
    val greenEdge: Color,
    val greenSoft: Color,
    val blue: Color,
    val blueEdge: Color,
    val blueSoft: Color,
    val orange: Color,
    val orangeEdge: Color,
    val orangeSoft: Color,
    val purple: Color,
    val purpleEdge: Color,
    val red: Color,
    val redEdge: Color,
    val redSoft: Color,
    val teal: Color,
    val tealEdge: Color,
) {
    val greenText: Color get() = if (dark) green else greenEdge
    val blueText: Color get() = if (dark) blue else blueEdge
    val orangeText: Color get() = if (dark) orange else orangeEdge
}

private val LightMassPalette = MassPalette(
    dark = false,
    bg = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    surfaceAlt = Color(0xFFF6F7F9),
    border = Color(0xFFE5E7EB),
    borderEdge = Color(0xFFD1D5DB),
    ink = Color(0xFF1F2937),
    inkSoft = Color(0xFF6B7280),
    green = Color(0xFF58CC02),
    greenEdge = Color(0xFF46A302),
    greenSoft = Color(0xFFEAF9DE),
    blue = Color(0xFF1CB0F6),
    blueEdge = Color(0xFF1899D6),
    blueSoft = Color(0xFFE4F6FF),
    orange = Color(0xFFFF9600),
    orangeEdge = Color(0xFFD97D00),
    orangeSoft = Color(0xFFFFF3DF),
    purple = Color(0xFFCE82FF),
    purpleEdge = Color(0xFFA560D4),
    red = Color(0xFFFF4B4B),
    redEdge = Color(0xFFD93636),
    redSoft = Color(0xFFFFEAEA),
    teal = Color(0xFF00CD9C),
    tealEdge = Color(0xFF00A880),
)

private val DarkMassPalette = MassPalette(
    dark = true,
    bg = Color(0xFF131F24),
    surface = Color(0xFF1C2D35),
    surfaceAlt = Color(0xFF17262D),
    border = Color(0xFF2D4550),
    borderEdge = Color(0xFF0C1519),
    ink = Color(0xFFF3F6F8),
    inkSoft = Color(0xFF9FB4BF),
    green = Color(0xFF58CC02),
    greenEdge = Color(0xFF3E8E02),
    greenSoft = Color(0xFF1D3620),
    blue = Color(0xFF1CB0F6),
    blueEdge = Color(0xFF127FB5),
    blueSoft = Color(0xFF143345),
    orange = Color(0xFFFFA51F),
    orangeEdge = Color(0xFFC97300),
    orangeSoft = Color(0xFF382A14),
    purple = Color(0xFFCE82FF),
    purpleEdge = Color(0xFF924CC4),
    red = Color(0xFFFF5C5C),
    redEdge = Color(0xFFC93232),
    redSoft = Color(0xFF3C1E22),
    teal = Color(0xFF00CD9C),
    tealEdge = Color(0xFF008F6D),
)

object MassColors {
    val current: MassPalette
        @Composable get() = if (Brand.dark) DarkMassPalette else LightMassPalette
}

/** Затемнение цвета на ~22% для нижней тактильной грани 3D-кнопок и обложек. */
fun darkenEdge(color: Color, factor: Float = 0.78f): Color = Color(
    red = (color.red * factor).coerceIn(0f, 1f),
    green = (color.green * factor).coerceIn(0f, 1f),
    blue = (color.blue * factor).coerceIn(0f, 1f),
    alpha = color.alpha,
)

enum class ChunkyStyle { Filled, Outline }

/**
 * Тактильная кнопка в ярком игровом стиле: скругление 16.dp и нижняя грань 4.dp,
 * которая ощутимо «прожимается» вниз при нажатии.
 */
@Composable
fun ChunkyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ChunkyStyle = ChunkyStyle.Filled,
    color: Color? = null,
    edgeColor: Color? = null,
    textColor: Color? = null,
    icon: Int? = null,
    enabled: Boolean = true,
    minHeight: Dp = 54.dp,
) {
    val mc = MassColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val faceColor = when (style) {
        ChunkyStyle.Filled -> color ?: mc.green
        ChunkyStyle.Outline -> mc.surface
    }
    val lipColor = when (style) {
        ChunkyStyle.Filled -> edgeColor ?: color?.let { darkenEdge(it) } ?: mc.greenEdge
        ChunkyStyle.Outline -> edgeColor ?: mc.borderEdge
    }
    val strokeColor = when (style) {
        ChunkyStyle.Filled -> Color.Transparent
        ChunkyStyle.Outline -> color ?: mc.border
    }
    val labelColor = when (style) {
        ChunkyStyle.Filled -> textColor ?: Color.White
        ChunkyStyle.Outline -> textColor ?: color ?: mc.ink
    }

    val shape = RoundedCornerShape(16.dp)
    val lipHeight = if (pressed && enabled) 1.dp else 4.dp
    val topShift = if (pressed && enabled) 3.dp else 0.dp

    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.48f)
            .padding(top = topShift)
            .clip(shape)
            .background(lipColor)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(bottom = lipHeight),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight - 4.dp)
                .clip(shape)
                .background(faceColor)
                .then(
                    if (style == ChunkyStyle.Outline) Modifier.border(2.dp, strokeColor, shape)
                    else Modifier,
                )
                .padding(horizontal = if (minHeight <= 48.dp) 12.dp else 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        ) {
            if (icon != null) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = labelColor,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Тактильная карточка с обводкой 2.dp и мягкой 3D-гранью снизу (4.dp).
 */
@Composable
fun ChunkyCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    backgroundColor: Color? = null,
    borderColor: Color? = null,
    edgeColor: Color? = null,
    cornerRadius: Dp = 20.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val mc = MassColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val interactive = onClick != null

    val face = backgroundColor ?: mc.surface
    val border = borderColor ?: mc.border
    val lip = edgeColor ?: mc.borderEdge
    val shape = RoundedCornerShape(cornerRadius)
    val lipHeight = if (interactive && pressed) 1.dp else 4.dp
    val topShift = if (interactive && pressed) 3.dp else 0.dp

    Box(
        modifier = modifier
            .padding(top = topShift)
            .clip(shape)
            .background(lip)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(bottom = lipHeight),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(face)
                .border(2.dp, border, shape)
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CompositionLocalProvider(LocalContentColor provides mc.ink) {
                content()
            }
        }
    }
}

/** Компактная тактильная кнопка-иконка (назад, меню `⋯`, камера). */
@Composable
fun MassIconButton(
    icon: Int,
    contentDescription: String,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    backgroundColor: Color? = null,
    size: Dp = 44.dp,
    onClick: () -> Unit,
) {
    val mc = MassColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val shape = RoundedCornerShape(14.dp)
    val face = backgroundColor ?: mc.surface
    val lip = if (backgroundColor != null) darkenEdge(backgroundColor) else mc.borderEdge
    val lipH = if (pressed) 1.dp else 3.dp
    val shift = if (pressed) 2.dp else 0.dp

    Box(
        modifier = modifier
            .size(size)
            .padding(top = shift)
            .clip(shape)
            .background(lip)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(bottom = lipH),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(face)
                .border(2.dp, if (backgroundColor != null) Color.Transparent else mc.border, shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = contentDescription,
                tint = tint ?: mc.ink,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Чистая верхняя шапка экранов массовой редакции. */
@Composable
fun MassTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val mc = MassColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (onBack != null) {
            MassIconButton(R.drawable.ic_arrow_back, "Назад", onClick = onBack)
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = mc.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = mc.inkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        actions()
    }
}

/** Базовый чистый контейнер массовых экранов: без размытых пятен, с единым макс. столбцом 840.dp. */
@Composable
fun MassScaffold(
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    topBar: (@Composable () -> Unit)? = null,
    bottomBar: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val mc = MassColors.current
    CompositionLocalProvider(LocalContentColor provides mc.ink) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(mc.bg)
                .statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (topBar != null) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 840.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                ) {
                    topBar()
                }
            }
            val bodyModifier = Modifier
                .weight(1f)
                .widthIn(max = 840.dp)
                .fillMaxWidth()
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(contentPadding)

            Column(
                modifier = bodyModifier,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                content()
                if (bottomBar == null) {
                    Spacer(Modifier.navigationBarsPadding().height(8.dp))
                }
            }

            if (bottomBar != null) {
                bottomBar()
            }
        }
    }
}

/** Нижняя навигационная панель массовой редакции: ровно 3 вкладки («Учёба · Тетради · Я»). */
@Composable
fun MassBottomBar(
    current: MassTab,
    onSelect: (MassTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val mc = MassColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(mc.surface),
    ) {
        HorizontalDivider(thickness = 2.dp, color = mc.border)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MassTab.entries.forEach { tab ->
                val isSelected = tab == current
                val tint = if (isSelected) mc.blue else mc.inkSoft
                val pillShape = RoundedCornerShape(14.dp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(pillShape)
                        .background(if (isSelected) mc.blueSoft else Color.Transparent)
                        .then(
                            if (isSelected) Modifier.border(2.dp, mc.blue.copy(alpha = 0.45f), pillShape)
                            else Modifier,
                        )
                        .clickable(role = Role.Tab) { onSelect(tab) }
                        .semantics { selected = isSelected }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        painter = painterResource(tab.icon),
                        contentDescription = tab.label,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                        ),
                        color = tint,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
