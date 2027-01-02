package app.nastavnik.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.nastavnik.R

/** Карточка без тени — как в приложении для родителя; [color] — фон (без него только скругление). */
@Suppress("UNUSED_PARAMETER")
fun Modifier.softCard(shape: Shape = RoundedCornerShape(24.dp), elevation: Dp = 14.dp, color: Color? = null): Modifier =
    this
        .clip(shape)
        .then(if (color != null) Modifier.background(color) else Modifier)

/**
 * Карточка: в стандартном стиле — ровная белая поверхность; в экспериментальном («Spatial Atelier») —
 * студийная поверхность с направленной верхней specular-кромкой, тонким бликом и калиброванной глубиной.
 */
@Suppress("UNUSED_PARAMETER")
fun Modifier.glass(shape: Shape = RoundedCornerShape(24.dp), elevation: Dp = 10.dp, strong: Boolean = false): Modifier {
    val exp = Brand.experimental
    val tg = Brand.telegram
    if (Brand.telegramIos && !strong) {
        val block = when (shape) {
            RoundedCornerShape(24.dp) -> RoundedCornerShape(Brand.iosStyle.radius.dp)
            RoundedCornerShape(28.dp) -> if (Brand.iosStyle.radius == 16) shape else RoundedCornerShape(Brand.iosStyle.radius.dp)
            else -> shape
        }
        return clip(block).background(Brand.Glass)
    }
    val actualShape = if (exp && (shape == RoundedCornerShape(24.dp) || shape == RoundedCornerShape(28.dp) || shape == RoundedCornerShape(26.dp))) {
        RoundedCornerShape(18.dp)
    } else {
        shape
    }
    return when {
        tg -> {
            val topRim = if (Brand.dark) Color.White.copy(alpha = if (strong) 0.22f else 0.14f) else Color.White.copy(alpha = 0.96f)
            val bottomRim = if (Brand.dark) Color.White.copy(alpha = 0.04f) else Color(0x18102030)
            val fill = if (Brand.dark) {
                Brush.verticalGradient(
                    0f to lerp(Brand.Glass, Color.White, if (strong) 0.06f else 0.03f).copy(alpha = 0.95f),
                    1f to Brand.Glass.copy(alpha = 0.93f),
                )
            } else {
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (strong) 0.97f else 0.95f),
                    1f to lerp(Color.White, Brand.Paper, if (strong) 0.05f else 0.08f).copy(alpha = 0.94f),
                )
            }
            this
                .shadow(
                    elevation = if (Brand.dark) (if (strong) 6.dp else 2.dp) else (if (strong) 9.dp else 4.dp),
                    shape = shape,
                    ambientColor = Color(0x1617212B),
                    spotColor = Color(0x1A17212B),
                )
                .clip(shape)
                .background(fill)
                .border(0.85.dp, Brush.verticalGradient(listOf(topRim, bottomRim)), shape)
        }
        exp -> {
            val topRim = if (Brand.dark) Color.White.copy(alpha = if (strong) 0.22f else 0.16f) else Color.White.copy(alpha = 0.96f)
            val bottomRim = if (Brand.dark) Color.White.copy(alpha = 0.04f) else Color(0x1E0F172A)
            val surfaceBrush = if (Brand.dark) {
                Brush.verticalGradient(
                    0f to lerp(Brand.Glass, Color.White, if (strong) 0.055f else 0.032f),
                    0.32f to Brand.Glass,
                    1f to lerp(Brand.Glass, Color.Black, 0.08f),
                )
            } else {
                Brush.verticalGradient(
                    0f to Brand.Glass,
                    1f to lerp(Brand.Glass, Brand.Paper, if (strong) 0.14f else 0.24f),
                )
            }
            this
                .shadow(
                    elevation = if (Brand.dark) 0.dp else if (strong) 6.dp else 3.dp,
                    shape = actualShape,
                    ambientColor = Color(0x140D1321),
                    spotColor = Brand.Accent.copy(alpha = 0.10f),
                )
                .clip(actualShape)
                .background(surfaceBrush)
                .border(0.85.dp, Brush.verticalGradient(listOf(topRim, bottomRim)), actualShape)
        }
        else -> this
            .clip(shape)
            .background(Brand.Glass)
    }
}

/**
 * Фон всех экранов под стеклом — по настройке «Фон»: мягкие пятна, «живые» (медленно плывут),
 * градиент или ровный цвет темы. В экспериментальном стиле «Spatial Atelier» рисует тонкую
 * чертёжную сетку точек (26 dp) и двойное асимметричное свечение авроры.
 */
fun Modifier.paperBackdrop(): Modifier = drawBehind {
    drawRect(Brand.Paper)
    val w = size.width
    val h = size.height
    val m = maxOf(w, h)
    if (Brand.telegram && !Brand.telegramIos && Brand.backdrop == Backdrop.PLAIN) {
        // Нежное атмосферное свечение в стиле новейшего Telegram (без точек и сетки)
        val rTop = (m * 0.58f).coerceAtLeast(1f)
        val cTop = Offset(w * 0.88f, h * 0.04f)
        drawCircle(
            Brush.radialGradient(
                0.0f to Brand.Accent.copy(alpha = if (Brand.dark) 0.14f else 0.075f),
                0.6f to Brand.Accent.copy(alpha = if (Brand.dark) 0.04f else 0.02f),
                1.0f to Color.Transparent,
                center = cTop,
                radius = rTop,
            ),
            radius = rTop,
            center = cTop,
        )
        val rBot = (m * 0.48f).coerceAtLeast(1f)
        val cBot = Offset(w * 0.12f, h * 0.92f)
        val skyTint = lerp(Brand.Accent, Color(0xFF45D0FF), 0.35f)
        drawCircle(
            Brush.radialGradient(
                0.0f to skyTint.copy(alpha = if (Brand.dark) 0.10f else 0.055f),
                1.0f to Color.Transparent,
                center = cBot,
                radius = rBot,
            ),
            radius = rBot,
            center = cBot,
        )
    }
    if (Brand.experimental && Brand.backdrop == Backdrop.PLAIN) {
        val primaryAlpha = if (Brand.dark) 0.16f else 0.085f
        val secondaryAlpha = if (Brand.dark) 0.10f else 0.055f
        val r1 = (m * 0.62f).coerceAtLeast(1f)
        val c1 = Offset(w * 0.86f, h * 0.06f)
        drawCircle(
            Brush.radialGradient(
                0.0f to Brand.Accent.copy(alpha = primaryAlpha),
                0.55f to Brand.Accent.copy(alpha = primaryAlpha * 0.28f),
                1.0f to Color.Transparent,
                center = c1,
                radius = r1,
            ),
            radius = r1,
            center = c1,
        )
        val r2 = (m * 0.54f).coerceAtLeast(1f)
        val c2 = Offset(w * 0.08f, h * 0.88f)
        val coolTint = lerp(Brand.Accent, Color(0xFF38BDF8), 0.45f)
        drawCircle(
            Brush.radialGradient(
                0.0f to coolTint.copy(alpha = secondaryAlpha),
                1.0f to Color.Transparent,
                center = c2,
                radius = r2,
            ),
            radius = r2,
            center = c2,
        )
        // Архитектурная чертёжная сетка точек с шагом 26 dp
        val pitch = 26.dp.toPx().coerceAtLeast(12f)
        val dotColor = if (Brand.dark) Color.White.copy(alpha = 0.055f) else Color(0xFF0F172A).copy(alpha = 0.065f)
        val dotR = 1.dp.toPx()
        var gy = pitch * 0.5f
        while (gy < h) {
            var gx = pitch * 0.5f
            while (gx < w) {
                drawCircle(dotColor, radius = dotR, center = Offset(gx, gy))
                gx += pitch
            }
            gy += pitch
        }
    }
    when (Brand.backdrop) {
        Backdrop.PLAIN -> Unit
        Backdrop.IMAGE -> Brand.backdropImage?.let { img ->
            // По размеру экрана с обрезкой (как обои) и лёгкая вуаль цвета темы — чтобы текст читался.
            val k = maxOf(w / img.width, h / img.height)
            val dw = (img.width * k).toInt()
            val dh = (img.height * k).toInt()
            drawImage(
                img,
                dstOffset = androidx.compose.ui.unit.IntOffset(((w - dw) / 2).toInt(), ((h - dh) / 2).toInt()),
                dstSize = androidx.compose.ui.unit.IntSize(dw, dh),
            )
            drawRect(Brand.Paper.copy(alpha = if (Brand.dark) 0.45f else 0.35f))
        }
        Backdrop.GRADIENT -> {
            drawRect(Brush.linearGradient(listOf(Brand.BlobCool, Brand.Paper.copy(alpha = 0f)), Offset(w, 0f), Offset(w * 0.2f, h * 0.7f)))
            drawRect(Brush.linearGradient(listOf(Brand.BlobWarm.copy(alpha = 0.9f), Brand.Paper.copy(alpha = 0f)), Offset(0f, h), Offset(w * 0.6f, h * 0.3f)))
        }
        Backdrop.BLOBS, Backdrop.LIVE -> {
            fun blob(c: Color, x: Float, y: Float, r: Float) {
                val safeR = r.coerceAtLeast(1f)
                drawCircle(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), center = Offset(x, y), radius = safeR), safeR, Offset(x, y))
            }
            val t = if (Brand.backdrop == Backdrop.LIVE) Brand.phase * 2 * PI.toFloat() else 0f
            blob(Brand.BlobCool, w * (0.88f + 0.07f * sin(t)), h * (0.06f + 0.05f * cos(t)), m * (0.5f + 0.04f * sin(t * 2)))
            blob(Brand.BlobWarm, w * (0.04f + 0.08f * cos(t + 2.1f)), h * (0.42f + 0.07f * sin(t + 2.1f)), m * 0.42f)
            blob(Brand.BlobMint, w * (0.92f + 0.06f * sin(t + 4.2f)), h * (0.9f + 0.05f * cos(t + 4.2f)), m * (0.45f + 0.03f * cos(t)))
        }
    }
}

/**
 * Движение по правилам Material 3: выразительные кривые без «пружинных прыжков». Появление — быстро
 * разгоняется и мягко тормозит, уход — коротко и с ускорением. Пружины — с малым отскоком.
 */
object Motion {
    val Emphasized = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val Decelerate = androidx.compose.animation.core.CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val Accelerate = androidx.compose.animation.core.CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    /** Фирменная кривая Telegram: мгновенный старт и шелковистое торможение без «вязкого» хвоста. */
    val TelegramOut = androidx.compose.animation.core.CubicBezierEasing(0.19f, 1f, 0.22f, 1f)
    fun <T> enter(ms: Int = 340, delay: Int = 0) = androidx.compose.animation.core.tween<T>(ms, delay, TelegramOut)
    fun <T> exit(ms: Int = 160) = androidx.compose.animation.core.tween<T>(ms, easing = Accelerate)
    /** Перемещение (индикатор вкладки, подложка дня): быстро и без раскачки. */
    fun <T> spatial() = spring<T>(dampingRatio = 0.86f, stiffness = 520f)
    /** Мелочи: цвет, прозрачность. */
    fun <T> effects() = spring<T>(dampingRatio = 1f, stiffness = 1600f)
    /** Плавная сочная физика в стиле Telegram для карточек и переходов. */
    fun <T> smooth() = spring<T>(dampingRatio = 0.80f, stiffness = 440f)
    /** Упругий «живой» отклик для всплывающих пузырей, чипов и кнопок. */
    fun <T> bounce() = spring<T>(dampingRatio = 0.62f, stiffness = 580f)
}

/** Счётчик появлений на экране: каждая следующая карточка появляется чуть позже — каскадом. */
val LocalEnterOrder = androidx.compose.runtime.staticCompositionLocalOf<java.util.concurrent.atomic.AtomicInteger?> { null }

/** Нижний отступ под прозрачной панелью вкладок на телефоне (0 dp на остальных экранах). */
val LocalBottomBarInset = androidx.compose.runtime.staticCompositionLocalOf { 0.dp }

/**
 * Появление: карточка проявляется и чуть поднимается (12 dp) по кривой Material 3. На одном экране — каскадом
 * (по 30 мс, не дольше 0,2 с), чтобы взгляд шёл сверху вниз. Только при первом показе.
 */
@Composable
fun Modifier.enter(): Modifier {
    if (!Brand.iosStyle.animateCards || !android.animation.ValueAnimator.areAnimatorsEnabled()) return this
    val order = LocalEnterOrder.current
    val index = remember { order?.getAndIncrement() ?: 0 }
    val progress = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay((index * 15L).coerceAtMost(75L))
        progress.animateTo(1f, Motion.smooth())
    }
    val p = progress.value
    if (p >= 0.999f) return this
    val ty = with(androidx.compose.ui.platform.LocalDensity.current) { (1f - p) * 10.dp.toPx() }
    val s = 0.975f + 0.025f * p
    return this.graphicsLayer(
        alpha = p.coerceIn(0f, 1f),
        translationY = ty,
        scaleX = s,
        scaleY = s,
    )
}

/** Кнопка «проседает» под пальцем — мгновенная упругая физика, как в Telegram. */
@Composable
fun Modifier.pressable(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val k by animateFloatAsState(if (pressed) 0.955f else 1f, spring(dampingRatio = 0.62f, stiffness = 620f), label = "pressScale")
    val a by animateFloatAsState(if (pressed) 0.90f else 1f, spring(dampingRatio = 0.82f, stiffness = 640f), label = "pressAlpha")
    return this.graphicsLayer {
        scaleX = k
        scaleY = k
        alpha = a
    }
}

@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)?,
    scrollable: Boolean = true,
    maxWidth: Dp = 760.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val order = remember { java.util.concurrent.atomic.AtomicInteger(0) }
    androidx.compose.runtime.CompositionLocalProvider(LocalEnterOrder provides order) {
    Scaffold(modifier = Modifier.paperBackdrop(), containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { inner ->
        val base = Modifier
            .fillMaxSize()
            .padding(inner)
        Column(
            modifier = (if (scrollable) base.verticalScroll(rememberScrollState()) else base)
                .padding(PaddingValues(start = if (Brand.telegramIos) 16.dp else 20.dp, end = if (Brand.telegramIos) 16.dp else 20.dp, top = 12.dp, bottom = 32.dp + LocalBottomBarInset.current)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = maxWidth).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (onBack != null || title.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (onBack != null) RoundIconButton(R.drawable.ic_arrow_back, "Назад", onBack)
                        Text(title, style = if (Brand.telegramIos && onBack == null) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineMedium, maxLines = 2)
                    }
                }
                content()
            }
        }
    }
    }
}

/** Круглая (или в экспериментальном стиле скруглённо-квадратная) кнопка-значок. */
@Composable
fun RoundIconButton(icon: Int, description: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val shape = if (Brand.experimental) RoundedCornerShape(14.dp) else CircleShape
    Box(
        Modifier
            .size(44.dp)
            .pressable(source)
            .glass(shape, 6.dp, strong = true)
            .clickable(interactionSource = source, indication = ripple(bounded = false, radius = 22.dp), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = description, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(21.dp))
    }
}

/** Раздел: маленькая подпись над белой карточкой. */
@Composable
fun SectionCard(title: String?, content: @Composable ColumnScope.() -> Unit) {
    val ios = Brand.telegramIos
    Column(verticalArrangement = Arrangement.spacedBy(if (ios) 6.dp else 10.dp)) {
        if (title != null) SectionLabel(title)
        Column(
            Modifier
                .fillMaxWidth()
                .enter()
                .glass()
                .padding(horizontal = if (ios) 16.dp else 20.dp, vertical = if (ios) (14 + Brand.iosStyle.spacing * 3).dp else 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            content()
        }
    }
}

@Composable
fun SectionLabel(text: String) {
    when {
        Brand.telegramIos -> Text(
            text.uppercase(), style = MaterialTheme.typography.bodySmall,
            color = if (Brand.dark) Color(0xFF8D8E93) else Color(0xFF6D6D72),
            modifier = Modifier.padding(start = 16.dp, top = 6.dp),
        )
        Brand.telegram -> Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            color = Brand.Accent,
            modifier = Modifier.padding(start = 12.dp, top = 6.dp),
        )
        Brand.experimental -> Row(
            modifier = Modifier.padding(start = 4.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(width = 3.dp, height = 12.dp)
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(Brand.Accent, Brand.Accent.copy(alpha = 0.45f)))),
            )
            Text(
                text.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        else -> Text(
            text.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, top = 6.dp),
        )
    }
}

/** Подзаголовок внутри карточки с пояснением. */
@Composable
fun FieldLabel(text: String, hint: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Главная кнопка-пилюля: графитовая; [danger] — красная, для удаления; [color] — явный смысловой цвет. */
@Composable
fun InkButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    icon: Int? = null,
    color: Color? = null,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        when {
            !enabled -> Brand.Ink.copy(alpha = 0.18f)
            danger -> Brand.Error
            color != null -> color
            else -> Brand.Accent
        },
        tween(220),
        label = "inkBtn",
    )
    val fg = if (danger || !enabled || color != null) Color.White else Brand.OnAccent
    val source = remember { MutableInteractionSource() }
    val exp = Brand.experimental
    val shape = if (exp) RoundedCornerShape(14.dp) else CircleShape
    Row(
        modifier
            .pressable(source)
            .heightIn(min = if (exp) 48.dp else 50.dp)
            .shadow(
                if (enabled && !Brand.telegramIos) (if (exp) 6.dp else 8.dp) else 0.dp,
                shape,
                ambientColor = bg.copy(alpha = 0.28f),
                spotColor = bg.copy(alpha = 0.40f),
            )
            .clip(shape)
            .then(
                if (Brand.telegramIos) Modifier.background(bg)
                else if (exp) Modifier
                    .background(Brush.verticalGradient(listOf(lerp(bg, Color.White, 0.16f), bg)))
                    .border(0.85.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.Transparent)), shape)
                else Modifier.background(Brush.verticalGradient(listOf(lerp(bg, Color.White, 0.12f), bg)))
            )
            .clickable(interactionSource = source, indication = ripple(), enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge)
    }
}

/** Второстепенная кнопка из стекла. */
@Composable
fun SoftButton(text: String, modifier: Modifier = Modifier, icon: Int? = null, onClick: () -> Unit) {
    val fg = MaterialTheme.colorScheme.onSurface
    val source = remember { MutableInteractionSource() }
    val exp = Brand.experimental
    val shape = if (exp) RoundedCornerShape(14.dp) else CircleShape
    Row(
        modifier
            .pressable(source)
            .heightIn(min = if (exp) 48.dp else 50.dp)
            .glass(shape, 4.dp, strong = true)
            .then(if (!exp && Brand.compact) Modifier.border(0.85.dp, Brand.Line, shape) else Modifier)
            .clickable(interactionSource = source, indication = ripple(), onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge)
    }
}

/** Пилюля состояния с точкой: зелёная — всё хорошо, красная — нужно внимание. */
@Composable
fun StatusPill(text: String, ok: Boolean) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Brand.Glass.copy(alpha = 0.6f))
            .border(0.6.dp, Brand.Line, CircleShape)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (ok) Brand.Ok else Brand.Error),
        )
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Градиентная заливка для цветных иконок разделов в стиле Telegram. */
internal fun telegramIconGradient(icon: Int): List<Color> = when (icon) {
    R.drawable.ic_calendar -> listOf(Color(0xFF45B2FF), Color(0xFF2481E0))
    R.drawable.ic_chart -> listOf(Color(0xFF4AD97B), Color(0xFF28B85A))
    R.drawable.ic_flame -> listOf(Color(0xFFFF9F38), Color(0xFFF06424))
    R.drawable.ic_target -> listOf(Color(0xFFD15BFF), Color(0xFF9836EB))
    R.drawable.ic_sparkle, R.drawable.ic_bulb -> listOf(Color(0xFF9B6BFF), Color(0xFF6E48F5))
    R.drawable.ic_book -> listOf(Color(0xFF35D0DC), Color(0xFF189FB5))
    R.drawable.ic_cloud -> listOf(Color(0xFF47B9FF), Color(0xFF2788EA))
    R.drawable.ic_tune -> listOf(Color(0xFF8E9BAE), Color(0xFF647285))
    R.drawable.ic_mic -> listOf(Color(0xFFFF6B6B), Color(0xFFE53E3E))
    R.drawable.ic_history -> listOf(Color(0xFFFFB830), Color(0xFFE68A00))
    else -> listOf(Color(0xFF579BFF), Color(0xFF2D6EE6))
}

/** Значок в скруглённом квадрате: в стиле Telegram — яркий градиент с белой иконкой, иначе — спокойный графит. */
@Composable
fun IconBadge(icon: Int, size: Int = 42) {
    val shape = RoundedCornerShape((size * 0.32f).dp)
    if (Brand.telegram) {
        Box(
            Modifier
                .size(size.dp)
                .clip(shape)
                .background(Brush.verticalGradient(telegramIconGradient(icon))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size((size * 0.50f).dp))
        }
        return
    }
    Box(
        Modifier
            .size(size.dp)
            .clip(shape)
            .background(Brand.Ink.copy(alpha = 0.06f))
            .border(0.8.dp, Brand.Glass.copy(alpha = 0.9f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Brand.Ink, modifier = Modifier.size((size * 0.48f).dp))
    }
}

/** Переключатель с физически скользящим плавным индикатором (включая стиль Telegram Liquid Glass). */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    if (options.isEmpty()) return
    val exp = Brand.experimental
    val tg = Brand.telegram
    val outerShape = when {
        tg -> CircleShape
        exp -> RoundedCornerShape(14.dp)
        else -> RoundedCornerShape(16.dp)
    }
    val thumbShape = when {
        tg -> CircleShape
        exp -> RoundedCornerShape(10.dp)
        else -> RoundedCornerShape(12.dp)
    }
    val selIdx = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val trackBg = when {
        tg -> Brand.Ink.copy(alpha = if (Brand.dark) 0.16f else 0.06f)
        exp -> Brand.Ink.copy(alpha = if (Brand.dark) 0.14f else 0.06f)
        else -> Brand.Line
    }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(outerShape)
            .background(trackBg)
            .padding(4.dp),
    ) {
        val segW = maxWidth / options.size
        val thumbOffset by animateDpAsState(
            targetValue = segW * selIdx,
            animationSpec = spring(dampingRatio = 0.84f, stiffness = 520f),
            label = "segSlide",
        )
        Box(
            Modifier
                .offset { androidx.compose.ui.unit.IntOffset(thumbOffset.roundToPx(), 0) }
                .width(segW)
                .fillMaxHeight()
                .shadow(
                    if ((exp || tg) && !Brand.dark) 3.dp else 0.dp,
                    thumbShape,
                    ambientColor = Brand.Ink.copy(alpha = 0.10f),
                )
                .clip(thumbShape)
                .background(
                    when {
                        Brand.telegramIos && Brand.dark -> Color(0xFF636366)
                        tg && Brand.dark -> Brand.Accent.copy(alpha = 0.28f)
                        exp && Brand.dark -> Brand.Accent.copy(alpha = 0.24f)
                        else -> Brand.Glass
                    },
                )
                .then(
                    if (exp || (tg && !Brand.telegramIos)) Modifier.border(
                        0.6.dp,
                        if (Brand.dark) Brand.Accent.copy(alpha = 0.40f) else Color.White.copy(alpha = 0.8f),
                        thumbShape,
                    ) else Modifier,
                ),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEach { (value, label) ->
                val on = value == selected
                val fg by animateColorAsState(
                    when {
                        Brand.telegramIos -> Brand.Ink
                        on && tg -> Brand.Accent
                        on -> if (exp) Brand.Ink else MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    tween(180),
                    label = "segFg",
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(thumbShape)
                        .selectable(selected = on, role = Role.RadioButton) { onSelect(value) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** Выбор одного варианта из списка: своё круглое «радио» в фирменном цвете. */
@Composable
fun RadioRow(selected: Boolean, label: String, hint: String? = null, onClick: () -> Unit) {
    val ringColor by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        tween(200),
        label = "radioColor",
    )
    val borderWidth by animateDpAsState(
        if (selected) 7.dp else 2.dp,
        spring(dampingRatio = 0.72f, stiffness = 550f),
        label = "radioWidth",
    )
    val scale by animateFloatAsState(
        if (selected) 1.05f else 1f,
        spring(dampingRatio = 0.65f, stiffness = 600f),
        label = "radioScale",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .heightIn(min = 48.dp)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(CircleShape)
                .border(borderWidth, ringColor, CircleShape),
        )
        Column(Modifier.padding(start = 14.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Поле ввода в общем стиле: скруглённое, с фирменной рамкой в фокусе. */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val tg = Brand.telegram
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
        shape = if (tg) RoundedCornerShape(24.dp) else RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = if (tg) Brand.Line else MaterialTheme.colorScheme.outline,
            focusedBorderColor = if (tg) Brand.Accent else MaterialTheme.colorScheme.primary,
            unfocusedContainerColor = if (tg) Brand.Glass else MaterialTheme.colorScheme.surfaceContainerLow,
            focusedContainerColor = if (tg) Brand.Glass else MaterialTheme.colorScheme.surface,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Небольшая кнопка-«таблетка»: варианты адреса, второстепенные действия в строке. */
@Composable
fun ChipButton(text: String, selected: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Brand.Accent else Brand.Glass.copy(alpha = 0.62f), tween(220), label = "chipBg")
    val fg by animateColorAsState(
        when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            selected -> Brand.OnAccent
            else -> MaterialTheme.colorScheme.onSurface
        },
        tween(220),
        label = "chipFg",
    )
    val scale by animateFloatAsState(if (selected) 1.04f else 1f, spring(dampingRatio = 0.65f, stiffness = 600f), label = "chipScale")
    val source = remember { MutableInteractionSource() }
    val exp = Brand.experimental
    val chipShape = if (exp) RoundedCornerShape(12.dp) else CircleShape
    Box(
        Modifier
            .pressable(source)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .heightIn(min = 40.dp)
            .clip(chipShape)
            .background(bg)
            .then(
                if (exp && selected) Modifier.border(
                    0.85.dp,
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.Transparent)),
                    chipShape,
                ) else Modifier.border(0.6.dp, Brand.Line, chipShape),
            )
            .clickable(interactionSource = source, indication = ripple(), enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1)
    }
}

/** Текстовая ссылка фирменного цвета. */
@Composable
fun LinkText(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
    )
}

/** Короткий итог действия: зелёный — получилось, красный — нет, серый — просто сообщение. */
enum class Tone { OK, ERROR, INFO }

@Composable
fun StatusLine(text: String, tone: Tone) {
    val (bg, fg) = when (tone) {
        Tone.OK -> Brand.OkSoft to Brand.Ok
        Tone.ERROR -> Brand.ErrorSoft to Color(0xFFB4232A)
        Tone.INFO -> Brand.Ink.copy(alpha = 0.05f) to MaterialTheme.colorScheme.onSurface
    }
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = fg,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

/** Номер шага в скруглённом квадрате фирменного цвета. */
@Composable
fun NumberBadge(n: Int) {
    Box(
        Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(n.toString(), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
    }
}

/** Ползунок в общем стиле: графитовая дорожка и ручка, пустая часть дорожки видна и на стекле. */
@Composable
fun AppSlider(value: Float, onValueChange: (Float) -> Unit, onValueChangeFinished: () -> Unit, valueRange: ClosedFloatingPointRange<Float>, steps: Int = 0) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        valueRange = valueRange,
        steps = steps,
        colors = SliderDefaults.colors(
            thumbColor = Brand.Accent,
            activeTrackColor = Brand.Accent,
            inactiveTrackColor = Brand.Ink.copy(alpha = 0.12f),
            activeTickColor = Color.White.copy(alpha = 0.7f),
            inactiveTickColor = Brand.Ink.copy(alpha = 0.3f),
        ),
    )
}

@Composable
internal fun TelegramSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val track by animateColorAsState(
        if (checked) {
            if (Brand.iosStyle.switchAccent) Brand.Accent else if (Brand.dark) Color(0xFF08A723) else Color(0xFF00C900)
        } else if (Brand.dark) Color(0xFF39393D) else Color(0xFFE9E9EA),
        tween(180), label = "switchTrack",
    )
    val x by animateDpAsState(if (checked) 20.dp else 0.dp, Motion.spatial(), label = "switchThumb")
    Box(
        Modifier.size(51.dp, 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(51.dp, 31.dp).background(track, CircleShape).padding(2.dp)) {
            Box(Modifier.offset(x = x).size(27.dp).shadow(2.dp, CircleShape).background(Color.White, CircleShape))
        }
    }
}
