package app.nastavnik.ui

import android.graphics.RectF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nastavnik.R
import app.nastavnik.ink.CanvasBookmark
import app.nastavnik.ink.PAGE_W
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * Скрытная и компактная навигация для бесконечного полотна:
 * - в покое: тонкая полупрозрачная капсула в левом нижнем углу (во время письма почти невидима),
 * - при уходе далеко от записей: мягкая кнопка-компас «К записям» с направлением к содержимому,
 * - по касанию: выдвижная мини-карта содержимого (тап/перетаскивание перемещает камеру) и список закладок.
 */
@Composable
internal fun InfiniteCanvasHud(
    ctl: NotebookController,
    modifier: Modifier = Modifier,
) {
    if (!ctl.isInfinite) return
    val p = ctl.page ?: return
    val rev = ctl.canvasRevision
    val vp = ctl.viewport
    val bookmarks = remember(p, rev) { ctl.bookmarks }
    val contentBounds = remember(p, p.version, rev) { p.contentBounds() }
    var open by remember(p.id) { mutableStateOf(false) }
    var addingBookmark by remember { mutableStateOf(false) }

    val hudAlpha by animateFloatAsState(
        targetValue = if (ctl.writing && !open) 0.20f else 0.94f,
        animationSpec = tween(if (ctl.writing) 140 else 360),
        label = "infiniteHudAlpha",
    )

    val offContent = remember(vp, contentBounds) {
        if (vp == null || contentBounds == null) false
        else !RectF.intersects(vp, RectF(contentBounds[0], contentBounds[1], contentBounds[2], contentBounds[3]))
    }
    val arrowDeg = remember(vp, contentBounds) {
        if (vp == null || contentBounds == null) 0f
        else {
            val dx = (contentBounds[0] + contentBounds[2]) * 0.5f - vp.centerX()
            val dy = (contentBounds[1] + contentBounds[3]) * 0.5f - vp.centerY()
            Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        }
    }

    Column(
        modifier = modifier.graphicsLayer { alpha = hudAlpha },
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        AnimatedVisibility(
            visible = open,
            enter = fadeIn(tween(180)) + scaleIn(spring(dampingRatio = 0.82f, stiffness = 480f), initialScale = 0.88f),
            exit = fadeOut(tween(130)) + scaleOut(tween(140), targetScale = 0.90f),
        ) {
            Column(
                Modifier
                    .width(244.dp)
                    .shadow(12.dp, RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .background(Brand.Glass.copy(alpha = 0.96f))
                    .border(0.8.dp, Brand.Line, RoundedCornerShape(20.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Карта и закладки",
                        style = MaterialTheme.typography.labelLarge,
                        color = Brand.Ink,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .clickable { open = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.ic_close), "Скрыть", Modifier.size(14.dp), tint = Brand.InkSoft)
                    }
                }

                // Интерактивная мини-карта содержимого и закладок
                InfiniteMiniMap(
                    page = p,
                    contentBounds = contentBounds,
                    viewport = vp,
                    bookmarks = bookmarks,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(106.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brand.Paper)
                        .border(0.7.dp, Brand.Line, RoundedCornerShape(14.dp)),
                    onNavigate = { x, y -> ctl.panCanvasTo(x, y) },
                )

                // Быстрые действия камеры + добавление закладки
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    HudMiniChip("Всё", Modifier.weight(1f)) { ctl.fitAllCanvas() }
                    HudMiniChip("100%", Modifier.weight(1f)) { ctl.fitWidth() }
                    HudMiniChip("+ Метка", Modifier.weight(1.3f), accent = true) { addingBookmark = true }
                }

                // Список закладок
                if (bookmarks.isNotEmpty()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 156.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        bookmarks.forEach { bm ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Brand.Ink.copy(alpha = 0.04f))
                                    .clickable {
                                        ctl.goToBookmark(bm)
                                        open = false
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(Brand.Accent))
                                Text(
                                    bm.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Brand.Ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .clickable { ctl.removeBookmark(bm.id) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(painterResource(R.drawable.ic_close), "Удалить закладку", Modifier.size(12.dp), tint = Brand.InkSoft)
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        "Ставь закладки в нужных местах полотна — они скрыты до нажатия.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Brand.InkSoft,
                    )
                }
            }
        }

        // Компактная скрытная капсула в углу + стрелка «К записям» при уходе в сторону
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                Modifier
                    .height(34.dp)
                    .shadow(4.dp, CircleShape)
                    .clip(CircleShape)
                    .background(if (open) Brand.Accent else Brand.Glass.copy(alpha = 0.92f))
                    .border(0.75.dp, if (open) Brand.Accent else Brand.Line, CircleShape)
                    .clickable { open = !open }
                    .semantics { contentDescription = "Карта полотна и закладки" }
                    .padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_target),
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = if (open) Brand.OnAccent else Brand.Accent,
                )
                Text(
                    "${(ctl.zoom * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (open) Brand.OnAccent else Brand.Ink,
                )
                if (bookmarks.isNotEmpty()) {
                    Text(
                        "· ${bookmarks.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (open) Brand.OnAccent.copy(alpha = 0.85f) else Brand.Accent,
                    )
                }
            }

            AnimatedVisibility(
                visible = offContent && !open,
                enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.85f),
                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.88f),
            ) {
                Row(
                    Modifier
                        .height(34.dp)
                        .shadow(4.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Brand.Accent)
                        .clickable { ctl.fitAllCanvas() }
                        .padding(horizontal = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_chevron),
                        contentDescription = null,
                        tint = Brand.OnAccent,
                        modifier = Modifier.size(14.dp).graphicsLayer { rotationZ = arrowDeg },
                    )
                    Text("К записям", style = MaterialTheme.typography.labelMedium, color = Brand.OnAccent)
                }
            }
        }
    }

    if (addingBookmark) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addingBookmark = false },
            title = { Text("Новая закладка") },
            text = {
                AppTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = "Название (например: Теорема 2)",
                    placeholder = "Закладка ${bookmarks.size + 1}",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    ctl.addBookmark(name)
                    addingBookmark = false
                }) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(onClick = { addingBookmark = false }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun HudMiniChip(text: String, modifier: Modifier = Modifier, accent: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier
            .height(30.dp)
            .clip(CircleShape)
            .background(if (accent) Brand.Accent else Brand.Ink.copy(alpha = 0.06f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (accent) Brand.OnAccent else Brand.Ink,
            maxLines = 1,
        )
    }
}

@Composable
private fun InfiniteMiniMap(
    page: app.nastavnik.ink.InkPage,
    contentBounds: FloatArray?,
    viewport: RectF?,
    bookmarks: List<CanvasBookmark>,
    modifier: Modifier,
    onNavigate: (Float, Float) -> Unit,
) {
    val cb = contentBounds
    val world = remember(cb, viewport, bookmarks) {
        var l = cb?.get(0) ?: 0f
        var t = cb?.get(1) ?: 0f
        var r = cb?.get(2) ?: PAGE_W
        var b = cb?.get(3) ?: (PAGE_W * 0.7f)
        viewport?.let {
            if (it.left < l) l = it.left; if (it.top < t) t = it.top
            if (it.right > r) r = it.right; if (it.bottom > b) b = it.bottom
        }
        bookmarks.forEach { bm ->
            if (bm.x < l) l = bm.x; if (bm.y < t) t = bm.y
            if (bm.x > r) r = bm.x; if (bm.y > b) b = bm.y
        }
        val pad = maxOf((r - l), (b - t), 600f) * 0.14f
        RectF(l - pad, t - pad, r + pad, b + pad)
    }
    val inkColor = Brand.Ink.copy(alpha = 0.55f)
    val accent = Brand.Accent
    val nav by rememberUpdatedState(onNavigate)
    val currentWorld by rememberUpdatedState(world)

    fun mapPoint(pos: Offset, w: Float, h: Float): Pair<Float, Float> {
        val wr = currentWorld
        val sx = w / wr.width().coerceAtLeast(1f)
        val sy = h / wr.height().coerceAtLeast(1f)
        val s = minOf(sx, sy).coerceAtLeast(1e-5f)
        val ox = (w - wr.width() * s) * 0.5f
        val oy = (h - wr.height() * s) * 0.5f
        val px = wr.left + (pos.x - ox) / s
        val py = wr.top + (pos.y - oy) / s
        return px to py
    }

    Canvas(
        modifier
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    val (px, py) = mapPoint(pos, size.width.toFloat(), size.height.toFloat())
                    nav(px, py)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val (px, py) = mapPoint(change.position, size.width.toFloat(), size.height.toFloat())
                    nav(px, py)
                }
            },
    ) {
        val sx = size.width / world.width().coerceAtLeast(1f)
        val sy = size.height / world.height().coerceAtLeast(1f)
        val s = minOf(sx, sy)
        val ox = (size.width - world.width() * s) * 0.5f
        val oy = (size.height - world.height() * s) * 0.5f
        fun tx(x: Float) = ox + (x - world.left) * s
        fun ty(y: Float) = oy + (y - world.top) * s

        // Отрисовка упрощённых контуров записей (шаг прореживания для 120 FPS даже при 5000 штрихов)
        val stride = (page.strokes.size / 400).coerceAtLeast(1)
        var i = 0
        while (i < page.strokes.size) {
            val st = page.strokes[i]
            val n = st.size
            if (n >= 2) {
                val pStep = (n / 8).coerceAtLeast(1)
                var j = 0
                while (j + pStep < n) {
                    drawLine(
                        color = Color(st.color).copy(alpha = 0.7f),
                        start = Offset(tx(st.x(j)), ty(st.y(j))),
                        end = Offset(tx(st.x(j + pStep)), ty(st.y(j + pStep))),
                        strokeWidth = 1.4.dp.toPx(),
                    )
                    j += pStep
                }
            } else if (n == 1) {
                drawCircle(inkColor, 1.5.dp.toPx(), Offset(tx(st.x(0)), ty(st.y(0))))
            }
            i += stride
        }
        // Закладки на карте
        bookmarks.forEach { bm ->
            val center = Offset(tx(bm.x), ty(bm.y))
            drawCircle(Color.White, 4.5.dp.toPx(), center)
            drawCircle(accent, 3.2.dp.toPx(), center)
        }
        // Рамка текущего экрана
        viewport?.let { v ->
            val l = tx(v.left)
            val t = ty(v.top)
            val w = (v.width() * s).coerceAtLeast(8f)
            val h = (v.height() * s).coerceAtLeast(8f)
            drawRoundRect(
                color = accent.copy(alpha = 0.14f),
                topLeft = Offset(l, t),
                size = Size(w, h),
                cornerRadius = CornerRadius(4.dp.toPx()),
            )
            drawRoundRect(
                color = accent,
                topLeft = Offset(l, t),
                size = Size(w, h),
                cornerRadius = CornerRadius(4.dp.toPx()),
                style = Stroke(width = 1.4.dp.toPx()),
            )
        }
    }
}
