package app.nastavnik.ui.learn

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.nastavnik.math.Expr
import app.nastavnik.math.Figure
import app.nastavnik.ui.mass.MassColors
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Детерминированный рендер геометрических чертежей и графиков функций на Canvas
 * без WebView и без затрат на генерацию изображений.
 */
@Composable
fun FigureView(
    figure: Figure,
    modifier: Modifier = Modifier,
) {
    val desc = when (figure) {
        is Figure.Polygon -> "Геометрический чертёж: многоугольник ${figure.vertexLabels.joinToString("")}"
        is Figure.FunctionPlot -> "График функции y = ${figure.expr}"
    }
    when (figure) {
        is Figure.Polygon -> PolygonCanvas(figure, modifier.semantics { contentDescription = desc })
        is Figure.FunctionPlot -> FunctionPlotCanvas(figure, modifier.semantics { contentDescription = desc })
    }
}

@Composable
private fun PolygonCanvas(fig: Figure.Polygon, modifier: Modifier) {
    val mc = MassColors.current
    val ink = mc.ink
    val accent = mc.accent
    val accentLabel = mc.accentText
    val fill = mc.accentSoft
    val bg = mc.surface
    val line = mc.line

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, line, RoundedCornerShape(12.dp)),
    ) {
        if (fig.points.size < 3) return@Canvas
        val pad = 42.dp.toPx()
        val xs = fig.points.map { it.x }
        val ys = fig.points.map { it.y }
        val minX = xs.min()
        val maxX = xs.max()
        val minY = ys.min()
        val maxY = ys.max()
        val spanX = (maxX - minX).coerceAtLeast(1e-3)
        val spanY = (maxY - minY).coerceAtLeast(1e-3)
        val availW = (size.width - 2 * pad).coerceAtLeast(20f)
        val availH = (size.height - 2 * pad).coerceAtLeast(20f)
        val scale = minOf(availW / spanX, availH / spanY).toFloat()
        val drawW = (spanX * scale).toFloat()
        val drawH = (spanY * scale).toFloat()
        val offsetX = (size.width - drawW) / 2f
        val offsetY = (size.height - drawH) / 2f

        fun toScreen(x: Double, y: Double): Offset = Offset(
            x = offsetX + ((x - minX) * scale).toFloat(),
            y = offsetY + drawH - ((y - minY) * scale).toFloat(),
        )

        val screenPts = fig.points.map { toScreen(it.x, it.y) }
        val cx = screenPts.map { it.x }.average().toFloat()
        val cy = screenPts.map { it.y }.average().toFloat()

        // Заливка и контур фигуры
        val path = Path().apply {
            moveTo(screenPts.first().x, screenPts.first().y)
            for (i in 1 until screenPts.size) lineTo(screenPts[i].x, screenPts[i].y)
            close()
        }
        drawPath(path, color = fill)
        drawPath(path, color = accent, style = Stroke(width = 2.5.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round))

        // Знак прямого угла
        fig.rightAngleAt?.let { idx ->
            if (idx in screenPts.indices) {
                val p = screenPts[idx]
                val prev = screenPts[(idx - 1 + screenPts.size) % screenPts.size]
                val next = screenPts[(idx + 1) % screenPts.size]
                val u = unit(prev - p)
                val v = unit(next - p)
                val s = 14.dp.toPx()
                val p1 = p + u * s
                val p2 = p + u * s + v * s
                val p3 = p + v * s
                val raPath = Path().apply {
                    moveTo(p1.x, p1.y)
                    lineTo(p2.x, p2.y)
                    lineTo(p3.x, p3.y)
                }
                drawPath(raPath, color = accent, style = Stroke(width = 1.8.dp.toPx()))
            }
        }

        val vertexPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink.toArgb()
            textSize = 14.dp.toPx()
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        val sidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentLabel.toArgb()
            textSize = 13.dp.toPx()
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }

        // Подписи вершин (вынесены от центра фигуры)
        val vOffset = 18.dp.toPx()
        for (i in screenPts.indices) {
            val p = screenPts[i]
            drawCircle(color = accent, radius = 3.5.dp.toPx(), center = p)
            val label = fig.vertexLabels.getOrNull(i).orEmpty()
            if (label.isNotBlank()) {
                val dir = unit(Offset(p.x - cx, p.y - cy))
                val halfW = (vertexPaint.measureText(label) / 2f + 6.dp.toPx()).coerceAtMost(size.width / 2f)
                val minY = (vertexPaint.textSize + 4.dp.toPx()).coerceAtMost(size.height / 2f)
                val lx = (p.x + dir.x * vOffset).coerceIn(halfW, (size.width - halfW).coerceAtLeast(halfW))
                val ly = (p.y + dir.y * vOffset + 5.dp.toPx()).coerceIn(minY, (size.height - 6.dp.toPx()).coerceAtLeast(minY))
                drawContext.canvas.nativeCanvas.drawText(label, lx, ly, vertexPaint)
            }
        }

        // Подписи сторон (вынесены наружу от середины отрезка)
        val sOffset = 16.dp.toPx()
        for (i in screenPts.indices) {
            val label = fig.sideLabels.getOrNull(i) ?: continue
            val a = screenPts[i]
            val b = screenPts[(i + 1) % screenPts.size]
            val mid = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
            val edge = b - a
            var normal = unit(Offset(-edge.y, edge.x))
            val toCenter = Offset(cx - mid.x, cy - mid.y)
            if (normal.x * toCenter.x + normal.y * toCenter.y > 0f) {
                normal = Offset(-normal.x, -normal.y)
            }
            val halfW = (sidePaint.measureText(label) / 2f + 6.dp.toPx()).coerceAtMost(size.width / 2f)
            val minY = (sidePaint.textSize + 4.dp.toPx()).coerceAtMost(size.height / 2f)
            val lx = (mid.x + normal.x * sOffset).coerceIn(halfW, (size.width - halfW).coerceAtLeast(halfW))
            val ly = (mid.y + normal.y * sOffset + 4.dp.toPx()).coerceIn(minY, (size.height - 6.dp.toPx()).coerceAtLeast(minY))
            drawContext.canvas.nativeCanvas.drawText(label, lx, ly, sidePaint)
        }
    }
}

@Composable
private fun FunctionPlotCanvas(plot: Figure.FunctionPlot, modifier: Modifier) {
    val parsed = remember(plot.expr) { runCatching { Expr.parse(plot.expr) }.getOrNull() }
    val mc = MassColors.current
    val ink = mc.ink
    val inkSoft = mc.inkSoft
    val accent = mc.accent
    val line = mc.line
    val bg = mc.surface

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, line, RoundedCornerShape(12.dp)),
    ) {
        val pad = 26.dp.toPx()
        val xMin = plot.xMin
        val xMax = plot.xMax
        if (xMax <= xMin) return@Canvas

        val samples = 120
        val curvePts = ArrayList<Pair<Double, Double>>(samples + 1)
        if (parsed != null) {
            for (i in 0..samples) {
                val x = xMin + (xMax - xMin) * i / samples
                val y = runCatching { parsed.evalDouble(mapOf("x" to x)) }.getOrNull() ?: continue
                if (y.isFinite() && abs(y) < 1e4) curvePts += x to y
            }
        }
        val allY = buildList {
            add(0.0)
            plot.marks.forEach { add(it.second) }
            curvePts.forEach { add(it.second) }
        }
        val rawYMin = allY.minOrNull() ?: -5.0
        val rawYMax = allY.maxOrNull() ?: 5.0
        val yPad = ((rawYMax - rawYMin) * 0.15).coerceAtLeast(1.0)
        val yMin = (rawYMin - yPad).coerceAtMost(-1.0)
        val yMax = (rawYMax + yPad).coerceAtLeast(1.0)

        val w = (size.width - 2 * pad).coerceAtLeast(20f)
        val h = (size.height - 2 * pad).coerceAtLeast(20f)

        fun toScreen(x: Double, y: Double): Offset = Offset(
            x = pad + ((x - xMin) / (xMax - xMin) * w).toFloat(),
            y = pad + h - ((y - yMin) / (yMax - yMin) * h).toFloat(),
        )

        // Сетка по целым значениям
        val xStep = niceStep(xMax - xMin)
        val yStep = niceStep(yMax - yMin)
        var gx = ceil(xMin / xStep) * xStep
        while (gx <= xMax) {
            val sx = toScreen(gx, 0.0).x
            drawLine(line, Offset(sx, pad), Offset(sx, pad + h), strokeWidth = 1f)
            gx += xStep
        }
        var gy = ceil(yMin / yStep) * yStep
        while (gy <= yMax) {
            val sy = toScreen(0.0, gy).y
            drawLine(line, Offset(pad, sy), Offset(pad + w, sy), strokeWidth = 1f)
            gy += yStep
        }

        // Оси X и Y
        val axisColor = inkSoft.copy(alpha = 0.7f)
        if (0.0 in yMin..yMax) {
            val y0 = toScreen(0.0, 0.0).y
            drawLine(axisColor, Offset(pad, y0), Offset(pad + w, y0), strokeWidth = 1.6.dp.toPx())
        }
        if (0.0 in xMin..xMax) {
            val x0 = toScreen(0.0, 0.0).x
            drawLine(axisColor, Offset(x0, pad), Offset(x0, pad + h), strokeWidth = 1.6.dp.toPx())
        }

        // График функции
        if (curvePts.size >= 2) {
            val path = Path()
            var started = false
            for ((x, y) in curvePts) {
                val p = toScreen(x, y)
                if (!started) {
                    path.moveTo(p.x, p.y)
                    started = true
                } else {
                    path.lineTo(p.x, p.y)
                }
            }
            drawPath(path, color = accent, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink.toArgb()
            textSize = 11.5.dp.toPx()
            isFakeBoldText = true
        }
        // Отмеченные точки
        for ((mx, my) in plot.marks) {
            val p = toScreen(mx, my)
            drawCircle(color = bg, radius = 6.dp.toPx(), center = p)
            drawCircle(color = accent, radius = 4.2.dp.toPx(), center = p)
            val txt = "(${fmtCoord(mx)}; ${fmtCoord(my)})"
            val maxTx = (size.width - 68.dp.toPx()).coerceAtLeast(8f)
            val minTy = 16.dp.toPx()
            val maxTy = (size.height - 8.dp.toPx()).coerceAtLeast(minTy)
            val tx = (p.x + 8.dp.toPx()).coerceIn(8f, maxTx)
            val ty = (p.y - 8.dp.toPx()).coerceIn(minTy, maxTy)
            drawContext.canvas.nativeCanvas.drawText(txt, tx, ty, labelPaint)
        }
    }
}

private fun unit(v: Offset): Offset {
    val len = hypot(v.x.toDouble(), v.y.toDouble()).toFloat()
    return if (len < 1e-4f) Offset(0f, -1f) else Offset(v.x / len, v.y / len)
}

private fun niceStep(span: Double): Double {
    val raw = span / 6.0
    return when {
        raw <= 1.0 -> 1.0
        raw <= 2.0 -> 2.0
        raw <= 5.0 -> 5.0
        else -> floor(raw / 5.0).coerceAtLeast(1.0) * 5.0
    }
}

private fun fmtCoord(v: Double): String {
    val r = v.roundToInt()
    return if (abs(v - r) < 1e-3) {
        if (r < 0) "−${-r}" else "$r"
    } else {
        String.format("%.1f", v).replace('-', '−').replace('.', ',')
    }
}
