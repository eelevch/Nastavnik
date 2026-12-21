package app.nastavnik.ui.mass

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nastavnik.R
import app.nastavnik.theme.MascotColor
import app.nastavnik.ui.Brand
import app.nastavnik.ui.MascotIcon

enum class MassTab(val label: String, val icon: Int) {
    STUDY("Наставник", R.drawable.ic_sparkle),
    SHELF("Учебники", R.drawable.ic_book),
    NOTEBOOKS("Тетради", R.drawable.ic_notebook),
    ME("Профиль", R.drawable.ic_person),
}

/**
 * Изолированная семантическая цветовая палитра массовой редакции v2 — «Тихая полка».
 * Не изменяет общие `Brand` / `Palettes` Сириуса. Все текстовые пары проходят WCAG AA ≥ 4.5:1.
 */
@Immutable
data class MassPalette(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val line: Color,
    val lineStrong: Color,
    val ink: Color,
    val inkSoft: Color,
    val inkMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val accentText: Color,
    val success: Color,
    val successSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val focus: Color,
)

internal val LightMassPalette = MassPalette(
    dark = false,
    bg = Color(MassTokens.Light.bg),
    surface = Color(MassTokens.Light.surface),
    surfaceAlt = Color(MassTokens.Light.surfaceAlt),
    line = Color(MassTokens.Light.line),
    lineStrong = Color(MassTokens.Light.lineStrong),
    ink = Color(MassTokens.Light.ink),
    inkSoft = Color(MassTokens.Light.inkSoft),
    inkMuted = Color(MassTokens.Light.inkMuted),
    accent = Color(MassTokens.Light.accent),
    onAccent = Color(MassTokens.Light.onAccent),
    accentSoft = Color(MassTokens.Light.accentSoft),
    accentText = Color(MassTokens.Light.accentText),
    success = Color(MassTokens.Light.success),
    successSoft = Color(MassTokens.Light.successSoft),
    warning = Color(MassTokens.Light.warning),
    warningSoft = Color(MassTokens.Light.warningSoft),
    danger = Color(MassTokens.Light.danger),
    dangerSoft = Color(MassTokens.Light.dangerSoft),
    focus = Color(MassTokens.Light.focus),
)

internal val DarkMassPalette = MassPalette(
    dark = true,
    bg = Color(MassTokens.Dark.bg),
    surface = Color(MassTokens.Dark.surface),
    surfaceAlt = Color(MassTokens.Dark.surfaceAlt),
    line = Color(MassTokens.Dark.line),
    lineStrong = Color(MassTokens.Dark.lineStrong),
    ink = Color(MassTokens.Dark.ink),
    inkSoft = Color(MassTokens.Dark.inkSoft),
    inkMuted = Color(MassTokens.Dark.inkMuted),
    accent = Color(MassTokens.Dark.accent),
    onAccent = Color(MassTokens.Dark.onAccent),
    accentSoft = Color(MassTokens.Dark.accentSoft),
    accentText = Color(MassTokens.Dark.accentText),
    success = Color(MassTokens.Dark.success),
    successSoft = Color(MassTokens.Dark.successSoft),
    warning = Color(MassTokens.Dark.warning),
    warningSoft = Color(MassTokens.Dark.warningSoft),
    danger = Color(MassTokens.Dark.danger),
    dangerSoft = Color(MassTokens.Dark.dangerSoft),
    focus = Color(MassTokens.Dark.focus),
)

val LocalMassPalette = staticCompositionLocalOf<MassPalette?> { null }

object MassColors {
    val current: MassPalette
        @Composable get() = LocalMassPalette.current ?: if (Brand.dark) DarkMassPalette else LightMassPalette
}

val MassFontFamily = FontFamily(
    Font(R.font.onest_regular, FontWeight.Normal),
    Font(R.font.onest_medium, FontWeight.Medium),
    Font(R.font.onest_semibold, FontWeight.SemiBold),
    Font(R.font.onest_bold, FontWeight.Bold),
)

fun massTypography(scale: Float = 1f): Typography {
    val k = scale.coerceIn(0.85f, 1.25f)
    return Typography(
        displaySmall = TextStyle(
            fontFamily = MassFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (26f * k).sp,
            lineHeight = (32f * k).sp,
            letterSpacing = (-0.5f).sp,
            fontFeatureSettings = "tnum",
        ),
        headlineMedium = TextStyle(
            fontFamily = MassFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (21f * k).sp,
            lineHeight = (27f * k).sp,
            letterSpacing = (-0.4f).sp,
        ),
        headlineSmall = TextStyle(
            fontFamily = MassFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (18f * k).sp,
            lineHeight = (24f * k).sp,
            letterSpacing = (-0.3f).sp,
        ),
        titleLarge = TextStyle(
            fontFamily = MassFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (18f * k).sp,
            lineHeight = (24f * k).sp,
            letterSpacing = (-0.25f).sp,
        ),
        titleMedium = TextStyle(
            fontFamily = MassFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (15.5f * k).sp,
            lineHeight = (21f * k).sp,
            letterSpacing = (-0.15f).sp,
        ),
        titleSmall = TextStyle(
            fontFamily = MassFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = (14f * k).sp,
            lineHeight = (19f * k).sp,
        ),
        bodyLarge = TextStyle(
            fontFamily = MassFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (15.5f * k).sp,
            lineHeight = (23f * k).sp,
        ),
        bodyMedium = TextStyle(
            fontFamily = MassFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (14f * k).sp,
            lineHeight = (20f * k).sp,
        ),
        bodySmall = TextStyle(
            fontFamily = MassFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (12.5f * k).sp,
            lineHeight = (17.5f * k).sp,
        ),
        labelLarge = TextStyle(
            fontFamily = MassFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = (14f * k).sp,
            lineHeight = (19f * k).sp,
            fontFeatureSettings = "tnum",
        ),
        labelMedium = TextStyle(
            fontFamily = MassFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = (12.5f * k).sp,
            lineHeight = (16f * k).sp,
            fontFeatureSettings = "tnum",
        ),
        labelSmall = TextStyle(
            fontFamily = MassFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = (11.5f * k).sp,
            lineHeight = (15f * k).sp,
            fontFeatureSettings = "tnum",
        ),
    )
}

private val MassShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

private fun massColorScheme(p: MassPalette) = if (p.dark) {
    darkColorScheme(
        primary = p.accent,
        onPrimary = p.onAccent,
        primaryContainer = p.accentSoft,
        onPrimaryContainer = p.accentText,
        secondary = p.accentText,
        onSecondary = p.onAccent,
        secondaryContainer = p.surfaceAlt,
        onSecondaryContainer = p.ink,
        background = p.bg,
        onBackground = p.ink,
        surface = p.surface,
        onSurface = p.ink,
        surfaceVariant = p.surfaceAlt,
        onSurfaceVariant = p.inkSoft,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surface,
        surfaceContainerLow = p.surfaceAlt,
        outline = p.lineStrong,
        outlineVariant = p.line,
        error = p.danger,
        onError = p.onAccent,
        errorContainer = p.dangerSoft,
        onErrorContainer = p.danger,
    )
} else {
    lightColorScheme(
        primary = p.accent,
        onPrimary = p.onAccent,
        primaryContainer = p.accentSoft,
        onPrimaryContainer = p.accentText,
        secondary = p.accentText,
        onSecondary = p.onAccent,
        secondaryContainer = p.surfaceAlt,
        onSecondaryContainer = p.ink,
        background = p.bg,
        onBackground = p.ink,
        surface = p.surface,
        onSurface = p.ink,
        surfaceVariant = p.surfaceAlt,
        onSurfaceVariant = p.inkSoft,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surface,
        surfaceContainerLow = p.surfaceAlt,
        outline = p.lineStrong,
        outlineVariant = p.line,
        error = p.danger,
        onError = p.onAccent,
        errorContainer = p.dangerSoft,
        onErrorContainer = p.danger,
    )
}

/**
 * Обёртка темы массовой редакции: применяет семантическую палитру «Тихая полка» и типографику Onest
 * ко всем экранам, диалогам, меню, полям ввода и шитам Material 3 внутри `MassRoot`.
 */
@Composable
fun MassTheme(
    dark: Boolean = Brand.dark,
    textScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    val palette = if (dark) DarkMassPalette else LightMassPalette
    val scheme = remember(palette) { massColorScheme(palette) }
    val typography = remember(textScale) { massTypography(textScale) }
    CompositionLocalProvider(LocalMassPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            typography = typography,
            shapes = MassShapes,
            content = content,
        )
    }
}

fun darkenEdge(color: Color, factor: Float = 0.82f): Color = Color(
    red = (color.red * factor).coerceIn(0f, 1f),
    green = (color.green * factor).coerceIn(0f, 1f),
    blue = (color.blue * factor).coerceIn(0f, 1f),
    alpha = color.alpha,
)

enum class MassButtonKind { Primary, Secondary, Outline, Text, Danger }
enum class MassButtonSize { Large, Medium }

/**
 * Живой круглый маскот-сфера для массовой редакции: оборачивает 120 FPS `MascotIcon`
 * с разрешением пресета цвета под индиго-акцент темы (без правок исходного `MascotIcon.kt`).
 */
@Composable
fun MassMascot(
    modifier: Modifier = Modifier,
    sizeDp: Dp = 88.dp,
    mascotColorId: String? = null,
    writing: Boolean = false,
    thinking: Boolean = false,
    speaking: Boolean = false,
    listening: Boolean = false,
    happy: Boolean = false,
    alert: Boolean = false,
    voiceLevel: Float = 0f,
    gazeTarget: Offset? = null,
) {
    val raw = MascotColor.fromId(mascotColorId)
    val resolved = if (raw == MascotColor.THEME) MascotColor.VIOLET else raw
    MascotIcon(
        writing = writing,
        thinking = thinking,
        speaking = speaking,
        listening = listening,
        happy = happy,
        alert = alert,
        voiceLevel = voiceLevel,
        sizeDp = sizeDp,
        colorOverride = resolved,
        gazeTarget = gazeTarget,
        modifier = modifier,
    )
}

/**
 * Кнопка дизайн-системы (уровень Linear / Vercel): скругление 10.dp, ripple, зона нажатия ≥ 48.dp.
 */
@Composable
fun MassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: MassButtonKind = MassButtonKind.Primary,
    size: MassButtonSize = MassButtonSize.Large,
    icon: Int? = null,
    enabled: Boolean = true,
) {
    val mc = MassColors.current
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(10.dp)
    val minHeight = when (size) {
        MassButtonSize.Large -> 46.dp
        MassButtonSize.Medium -> 38.dp
    }

    val bg = when (kind) {
        MassButtonKind.Primary -> mc.accent
        MassButtonKind.Secondary -> mc.accentSoft
        MassButtonKind.Outline -> mc.surface
        MassButtonKind.Text -> Color.Transparent
        MassButtonKind.Danger -> mc.dangerSoft
    }
    val fg = when (kind) {
        MassButtonKind.Primary -> mc.onAccent
        MassButtonKind.Secondary -> mc.accentText
        MassButtonKind.Outline -> mc.ink
        MassButtonKind.Text -> mc.accentText
        MassButtonKind.Danger -> mc.danger
    }
    val borderColor = when (kind) {
        MassButtonKind.Outline -> mc.lineStrong
        MassButtonKind.Danger -> mc.danger.copy(alpha = 0.35f)
        else -> Color.Transparent
    }

    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = minHeight)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(bg)
            .then(if (borderColor != Color.Transparent) Modifier.border(1.dp, borderColor, shape) else Modifier)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(
                horizontal = if (kind == MassButtonKind.Text) 10.dp else 14.dp,
                vertical = 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (kind == MassButtonKind.Primary || kind == MassButtonKind.Secondary) {
                    FontWeight.SemiBold
                } else {
                    FontWeight.Medium
                },
            ),
            color = fg,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Архитектурная карточка без тени: скругление 12.dp, тонкая структурная линия `1.dp`.
 */
@Composable
fun MassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    backgroundColor: Color? = null,
    borderColor: Color? = null,
    cornerRadius: Dp = 12.dp,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val mc = MassColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val bg = backgroundColor ?: mc.surface
    val stroke = borderColor ?: mc.line
    val interaction = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, stroke, shape)
            .then(
                if (onClick != null) {
                    Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(
                            interactionSource = interaction,
                            indication = ripple(),
                            role = Role.Button,
                            onClick = onClick,
                        )
                } else {
                    Modifier
                },
            )
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides mc.ink) {
            content()
        }
    }
}

/**
 * Сгруппированный список в стиле Linear / Notion: единая плоскость `12.dp` с тонкими разделителями `1.dp`.
 */
@Composable
fun MassGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val mc = MassColors.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(mc.surface)
            .border(1.dp, mc.line, shape),
    ) {
        CompositionLocalProvider(LocalContentColor provides mc.ink) {
            content()
        }
    }
}

/** Строка внутри [MassGroupCard] со сдержанной монохромной иконкой и тонким разделителем. */
@Composable
fun MassGroupRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: Int? = null,
    iconTint: Color? = null,
    badgeText: String? = null,
    showDivider: Boolean = false,
    showChevron: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    val mc = MassColors.current
    val interaction = remember { MutableInteractionSource() }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(
                    interactionSource = interaction,
                    indication = ripple(),
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (icon != null) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = iconTint ?: mc.inkSoft,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = mc.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.inkSoft,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!badgeText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(mc.surfaceAlt)
                        .border(1.dp, mc.line, RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.inkSoft,
                        maxLines = 1,
                    )
                }
            }
            if (trailing != null) {
                trailing()
            } else if (showChevron) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron),
                    contentDescription = null,
                    tint = mc.inkMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = if (icon != null) 44.dp else 14.dp),
                thickness = 1.dp,
                color = mc.line,
            )
        }
    }
}

/**
 * Универсальная строка действия или списка (≥ 52.dp): компактный квадрат иконки 32.dp (8.dp), заголовок и шеврон.
 */
@Composable
fun MassListRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: Int? = null,
    iconTint: Color? = null,
    iconBg: Color? = null,
    badgeText: String? = null,
    badgeBg: Color? = null,
    badgeFg: Color? = null,
    showChevron: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    val mc = MassColors.current
    val shape = RoundedCornerShape(12.dp)
    val interaction = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(mc.surface)
            .border(1.dp, mc.line, shape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(iconBg ?: mc.surfaceAlt),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = iconTint ?: mc.inkSoft,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = mc.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.inkSoft,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!badgeText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(badgeBg ?: mc.surfaceAlt)
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeFg ?: mc.inkSoft,
                    maxLines = 1,
                )
            }
        }
        if (trailing != null) {
            trailing()
        } else if (showChevron) {
            Icon(
                painter = painterResource(R.drawable.ic_chevron),
                contentDescription = null,
                tint = mc.inkMuted,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/** Кнопка-иконка: компактная геометрия 38.dp (10.dp) при полной зоне касания ≥ 48.dp. */
@Composable
fun MassIconButton(
    icon: Int,
    contentDescription: String,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    backgroundColor: Color? = null,
    bordered: Boolean = true,
    size: Dp = 38.dp,
    onClick: () -> Unit,
) {
    val mc = MassColors.current
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(10.dp)
    val bg = backgroundColor ?: mc.surface

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(bg)
                .then(
                    if (bordered && backgroundColor == null) Modifier.border(1.dp, mc.line, shape)
                    else Modifier,
                )
                .indication(interaction, ripple()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = contentDescription,
                tint = tint ?: mc.ink,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** Верхняя панель экрана: кнопка «Назад» 48.dp, заголовок `titleLarge` до 2 строк и действия справа. */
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
            MassIconButton(
                icon = R.drawable.ic_arrow_back,
                contentDescription = "Назад",
                onClick = onBack,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = mc.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.inkSoft,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        actions()
    }
}

/** Базовый контейнер экранов массовой редакции: поля 20.dp, центровка maxWidth = 720.dp на планшете. */
@Composable
fun MassScaffold(
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    maxContentWidth: Dp = 720.dp,
    topBar: (@Composable () -> Unit)? = null,
    bottomBar: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val mc = MassColors.current
    CompositionLocalProvider(LocalContentColor provides mc.ink) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(mc.bg)
                .statusBarsPadding()
                .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (topBar != null) {
                Box(
                    modifier = Modifier
                        .widthIn(max = maxContentWidth)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                ) {
                    topBar()
                }
            }
            val bodyModifier = Modifier
                .weight(1f)
                .widthIn(max = maxContentWidth)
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

/**
 * Нижняя панель навигации («Учёба · Тетради · Я») один в один по геометрии и глубокому
 * прогрессивному размытию с `TabRowBar` редакции «Сириус»: значки и подписи парят без пилюли-подложки
 * поверх плотного матового размытия контента.
 */
@Composable
fun MassBottomBar(
    current: MassTab,
    onSelect: (MassTab) -> Unit,
    modifier: Modifier = Modifier,
    showLabels: Boolean = true,
    contentLayer: GraphicsLayer? = null,
    rootHeightPx: Int = 0,
) {
    val mc = MassColors.current
    val density = LocalDensity.current
    var barHeightPx by remember { mutableIntStateOf(0) }
    val hasBlur = contentLayer != null && rootHeightPx > 0 && barHeightPx > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val fade = Brush.verticalGradient(
        0.00f to Color.Transparent,
        0.14f to mc.bg.copy(alpha = if (hasBlur) 0.30f else 0.40f),
        0.34f to mc.bg.copy(alpha = if (hasBlur) 0.70f else 0.82f),
        0.56f to mc.bg.copy(alpha = if (hasBlur) 0.89f else 0.96f),
        0.78f to mc.bg.copy(alpha = if (hasBlur) 0.96f else 0.99f),
        1.00f to mc.bg.copy(alpha = if (hasBlur) 0.98f else 1.00f),
    )

    Box(
        modifier = modifier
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
                                0.16f to Color.Black.copy(alpha = 0.65f),
                                0.32f to Color.Black,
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
                            val r = with(density) { 42.dp.toPx() }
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
        Box(Modifier.matchParentSize().background(fade))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (showLabels) 58.dp else 52.dp)
                .navigationBarsPadding()
                .height(if (showLabels) 64.dp else 54.dp),
        ) {
            MassTab.entries.forEach { tab ->
                val isSelected = tab == current
                val fg by animateColorAsState(
                    targetValue = if (isSelected) mc.accentText else mc.inkSoft.copy(alpha = 0.72f),
                    animationSpec = tween(220),
                    label = "massTabColor",
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (isSelected) (if (showLabels) 1.08f else 1.10f) else 1f,
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 500f),
                    label = "massTabIconScale",
                )
                val interaction = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .minimumInteractiveComponentSize()
                        .selectable(
                            selected = isSelected,
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelect(tab) },
                        )
                        .then(if (showLabels) Modifier else Modifier.padding(bottom = 11.dp))
                        .semantics { contentDescription = tab.label },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = if (showLabels) Arrangement.Center else Arrangement.Bottom,
                ) {
                    Icon(
                        painter = painterResource(tab.icon),
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier
                            .size(if (showLabels) 24.dp else 29.dp)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            },
                    )
                    if (showLabels) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = fg,
                            maxLines = 1,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Доступный чип выбора (`selectable` + зона нажатия ≥ 48.dp + опциональная цветная точка предмета). */
@Composable
fun MassChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dotColor: Color? = null,
    icon: Int? = null,
) {
    val mc = MassColors.current
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(8.dp)
    val bg = if (selected) mc.accentSoft else mc.surface
    val border = if (selected) mc.accent else mc.line
    val fg = if (selected) mc.accentText else mc.ink

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(shape)
                .background(bg)
                .border(1.dp, border, shape)
                .indication(interaction, ripple())
                .padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        ) {
            if (dotColor != null) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
            if (icon != null) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = fg,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Заголовок секции с кнопкой действия ≥ 48.dp строго по правому краю. */
@Composable
fun MassSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    badge: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val mc = MassColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = mc.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (!badge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(mc.surfaceAlt)
                        .border(1.dp, mc.line, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.inkSoft,
                        maxLines = 1,
                    )
                }
            }
        }
        if (!actionText.isNullOrBlank() && onAction != null) {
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
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = actionText,
                    style = MaterialTheme.typography.labelLarge,
                    color = mc.accentText,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Спокойное пустое состояние с иконкой, пояснением и опциональным действием. */
@Composable
fun MassEmptyState(
    icon: Int,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val mc = MassColors.current
    MassCard(
        modifier = modifier,
        backgroundColor = mc.surface,
        contentPadding = PaddingValues(24.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(mc.surfaceAlt)
                    .border(1.dp, mc.line, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = mc.inkSoft,
                    modifier = Modifier.size(19.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = mc.ink,
                textAlign = TextAlign.Center,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = mc.inkSoft,
                textAlign = TextAlign.Center,
            )
            if (!actionText.isNullOrBlank() && onAction != null) {
                Spacer(Modifier.height(4.dp))
                MassButton(
                    text = actionText,
                    onClick = onAction,
                    kind = MassButtonKind.Primary,
                    size = MassButtonSize.Medium,
                )
            }
        }
    }
}

/** Блок ошибки на русском языке с кнопкой «Повторить» ≥ 48.dp. */
@Composable
fun MassErrorBox(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    val mc = MassColors.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(mc.dangerSoft)
            .border(1.dp, mc.danger.copy(alpha = 0.30f), shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = mc.danger,
            modifier = Modifier.weight(1f),
        )
        if (onRetry != null) {
            MassButton(
                text = "Повторить",
                onClick = onRetry,
                kind = MassButtonKind.Outline,
                size = MassButtonSize.Medium,
            )
        }
    }
}

/** Статичный блок скелетона без анимации мерцания — не нагружает недорогие телефоны. */
@Composable
fun MassSkeleton(
    modifier: Modifier = Modifier,
    height: Dp = 64.dp,
    cornerRadius: Dp = 10.dp,
) {
    val mc = MassColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(cornerRadius))
            .background(mc.surfaceAlt),
    )
}

/** Нижний шит в палитре «Тихая полка». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MassSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val mc = MassColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = mc.surface,
        contentColor = mc.ink,
        dragHandle = { BottomSheetDefaults.DragHandle(color = mc.lineStrong) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!title.isNullOrBlank()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = mc.ink,
                )
            }
            content()
        }
    }
}

/** Диалог подтверждения в палитре «Тихая полка». */
@Composable
fun MassDialog(
    onDismiss: () -> Unit,
    title: String,
    body: String? = null,
    bodyContent: (@Composable () -> Unit)? = null,
    confirmText: String,
    onConfirm: () -> Unit,
    dismissText: String = "Отмена",
    destructive: Boolean = false,
) {
    val mc = MassColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = mc.surface,
        titleContentColor = mc.ink,
        textContentColor = mc.inkSoft,
        title = {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = mc.ink)
        },
        text = {
            if (bodyContent != null) {
                bodyContent()
            } else if (!body.isNullOrBlank()) {
                Text(text = body, style = MaterialTheme.typography.bodyMedium, color = mc.inkSoft)
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Text(
                    text = confirmText,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (destructive) mc.danger else mc.accentText,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Text(
                    text = dismissText,
                    style = MaterialTheme.typography.labelLarge,
                    color = mc.inkSoft,
                )
            }
        },
    )
}

/** Текстовое поле «Тихой полки» с кнопкой очистки 48.dp. */
@Composable
fun MassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 4,
    leadingIcon: Int? = null,
    onClear: (() -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val mc = MassColors.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        maxLines = maxLines,
        shape = RoundedCornerShape(10.dp),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = mc.ink),
        placeholder = if (placeholder.isNotBlank()) {
            { Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = mc.inkMuted) }
        } else {
            null
        },
        leadingIcon = if (leadingIcon != null) {
            {
                Icon(
                    painter = painterResource(leadingIcon),
                    contentDescription = null,
                    tint = mc.inkMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            null
        },
        trailingIcon = if (onClear != null && value.isNotEmpty()) {
            {
                IconButton(onClick = onClear) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Очистить",
                        tint = mc.inkSoft,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            null
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = mc.surface,
            unfocusedContainerColor = mc.surface,
            focusedBorderColor = mc.focus,
            unfocusedBorderColor = mc.lineStrong,
            cursorColor = mc.accent,
            focusedTextColor = mc.ink,
            unfocusedTextColor = mc.ink,
        ),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
    )
}
