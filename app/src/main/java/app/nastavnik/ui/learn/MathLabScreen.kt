package app.nastavnik.ui.learn

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.nastavnik.R
import app.nastavnik.learn.TheoryCard
import app.nastavnik.ui.Brand
import app.nastavnik.ui.InkButton
import app.nastavnik.ui.ScreenScaffold
import app.nastavnik.ui.SoftButton
import app.nastavnik.ui.glass
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class MathLabSpec(
    val id: String,
    val shortTitle: String,
    val title: String,
    val topicId: String,
)

val MATH_LABS: List<MathLabSpec> = listOf(
    MathLabSpec("parabola", "Парабола", "Квадратичная функция и дискриминант", "quadratic_equations"),
    MathLabSpec("line", "Прямая", "Линейная функция y = kx + b", "linear_function"),
    MathLabSpec("triangle", "Треугольник", "Прямоугольный треугольник и Пифагор", "pythagoras"),
    MathLabSpec("exp_log", "Логарифм", "Степень aˣ и логарифм logₐ(x)", "logarithms"),
)

/**
 * Интерактивные математические лаборатории на чистом Canvas (60 fps, 0 ₽ на ИИ, 100% офлайн).
 * Ученик сам двигает коэффициенты ползунками и глазами видит, откуда берутся корни, наклон и теорема Пифагора.
 */
@Composable
fun MathLabScreen(
    initialLabId: String = "parabola",
    onBack: () -> Unit,
    onPracticeTopic: (String) -> Unit = {},
) {
    var activeLabId by rememberSaveable(initialLabId) {
        mutableStateOf(MATH_LABS.firstOrNull { it.id == initialLabId }?.id ?: "parabola")
    }

    ScreenScaffold(title = "Живые лаборатории", onBack = onBack) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MATH_LABS.forEach { spec ->
                val selected = spec.id == activeLabId
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) Brand.Accent else Brand.Glass)
                        .border(1.dp, if (selected) Brand.Accent else Brand.Line, CircleShape)
                        .clickable { activeLabId = spec.id }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = spec.shortTitle,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = if (selected) Brand.OnAccent else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        when (activeLabId) {
            "line" -> LineLabContent(onPractice = { onPracticeTopic("linear_function") })
            "triangle" -> TriangleLabContent(
                onPracticePythagoras = { onPracticeTopic("pythagoras") },
                onPracticeArea = { onPracticeTopic("triangle_area") },
            )
            "exp_log" -> ExpLogLabContent(onPractice = { onPracticeTopic("logarithms") })
            else -> ParabolaLabContent(onPractice = { onPracticeTopic("quadratic_equations") })
        }
    }
}

@Composable
private fun ParabolaLabContent(onPractice: () -> Unit) {
    var a by rememberSaveable { mutableFloatStateOf(1f) }
    var b by rememberSaveable { mutableFloatStateOf(-2f) }
    var c by rememberSaveable { mutableFloatStateOf(-3f) }

    val d = b * b - 4f * a * c
    val x0 = -b / (2f * a)
    val y0 = a * x0 * x0 + b * x0 + c
    val challengeDone = a < -0.1f && abs(d) < 0.05f

    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatQuadraticFormula(a, b, c),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
            val (badgeBg, badgeFg, badgeText) = when {
                d > 0.05f -> Triple(Brand.OkSoft, Brand.Ok, "D = ${fmtNum(d)} · 2 корня")
                abs(d) <= 0.05f -> Triple(Brand.TheorySoft, Brand.Theory, "D = 0 · 1 корень")
                else -> Triple(Brand.ErrorSoft, Brand.Error, "D = ${fmtNum(d)} · нет корней")
            }
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(badgeBg)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(badgeText, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = badgeFg)
            }
        }

        ParabolaCanvas(a = a, b = b, c = c, d = d, x0 = x0, y0 = y0)

        LabSliderRow(
            label = "a = ${fmtNum(a)} (ветви и ширина)",
            value = a,
            range = -3f..3f,
            steps = 11,
            onChange = { raw ->
                val snapped = (raw * 2f).roundToInt() / 2f
                a = if (abs(snapped) < 0.25f) (if (a >= 0f) -0.5f else 0.5f) else snapped
            },
        )
        LabSliderRow(
            label = "b = ${fmtNum(b)} (сдвиг вершины)",
            value = b,
            range = -6f..6f,
            steps = 11,
            onChange = { b = it.roundToInt().toFloat() },
        )
        LabSliderRow(
            label = "c = ${fmtNum(c)} (точка на оси Oy)",
            value = c,
            range = -6f..6f,
            steps = 11,
            onChange = { c = it.roundToInt().toFloat() },
        )

        val explanation = buildString {
            append(if (a > 0) "Ветви смотрят вверх (a > 0). " else "Ветви смотрят вниз (a < 0). ")
            append("Вершина в точке (${fmtNum(x0)}; ${fmtNum(y0)}). ")
            when {
                d > 0.05f -> {
                    val r1 = (-b - sqrt(d)) / (2f * a)
                    val r2 = (-b + sqrt(d)) / (2f * a)
                    val left = minOf(r1, r2)
                    val right = maxOf(r1, r2)
                    append("Парабола пересекает ось Ox в двух корнях: x₁ = ${fmtNum(left)}, x₂ = ${fmtNum(right)}.")
                }
                abs(d) <= 0.05f -> append("Парабола ровно касается оси Ox своей вершиной в точке x = ${fmtNum(x0)}.")
                else -> append("Дискриминант отрицательный — парабола целиком ${if (a > 0) "выше" else "ниже"} оси Ox и не пересекает её.")
            }
        }
        LabInfoBox(title = "Что видно на графике", body = explanation)

        LabChallengeBox(
            done = challengeDone,
            prompt = "Мини-эксперимент: сделай ветви вниз (a < 0) и добейся ровно одного касания оси Ox (D = 0), например a = −1, b = 2, c = −1.",
            doneText = "Отлично! При a < 0 и D = 0 вершина параболы лежит прямо на оси Ox.",
        )

        SoftButton(
            text = "Потренировать квадратные уравнения",
            modifier = Modifier.fillMaxWidth(),
            icon = R.drawable.ic_target,
            onClick = onPractice,
        )
    }
}

@Composable
private fun ParabolaCanvas(a: Float, b: Float, c: Float, d: Float, x0: Float, y0: Float) {
    val accent = Brand.Accent
    val ok = Brand.Ok
    val theory = Brand.Theory
    val ink = Brand.Ink
    val inkSoft = Brand.InkSoft
    val line = Brand.Line
    val bg = Brand.Paper.copy(alpha = 0.65f)

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(248.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(1.dp, line, RoundedCornerShape(18.dp)),
    ) {
        val pad = 20.dp.toPx()
        val xMin = -6f
        val xMax = 6f
        val yMin = -8f
        val yMax = 8f
        val w = (size.width - 2 * pad).coerceAtLeast(20f)
        val h = (size.height - 2 * pad).coerceAtLeast(20f)

        fun sx(x: Float) = pad + (x - xMin) / (xMax - xMin) * w
        fun sy(y: Float) = pad + h - (y - yMin) / (yMax - yMin) * h

        // Grid
        for (gx in -6..6) {
            drawLine(line, Offset(sx(gx.toFloat()), pad), Offset(sx(gx.toFloat()), pad + h), 1f)
        }
        for (gy in -8..8 step 2) {
            drawLine(line, Offset(pad, sy(gy.toFloat())), Offset(pad + w, sy(gy.toFloat())), 1f)
        }

        // Axes
        val axisColor = inkSoft.copy(alpha = 0.75f)
        drawLine(axisColor, Offset(pad, sy(0f)), Offset(pad + w, sy(0f)), 1.6.dp.toPx())
        drawLine(axisColor, Offset(sx(0f), pad), Offset(sx(0f), pad + h), 1.6.dp.toPx())

        // Axis of symmetry x = x0
        if (x0 in xMin..xMax) {
            drawLine(
                color = theory.copy(alpha = 0.65f),
                start = Offset(sx(x0), pad),
                end = Offset(sx(x0), pad + h),
                strokeWidth = 1.4.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
            )
        }

        // Curve
        val path = Path()
        var penDown = false
        val steps = 160
        for (i in 0..steps) {
            val x = xMin + (xMax - xMin) * i / steps
            val y = a * x * x + b * x + c
            if (y in (yMin - 3f)..(yMax + 3f)) {
                val px = sx(x)
                val py = sy(y.coerceIn(yMin - 1f, yMax + 1f))
                if (!penDown) {
                    path.moveTo(px, py)
                    penDown = true
                } else {
                    path.lineTo(px, py)
                }
            } else {
                penDown = false
            }
        }
        drawPath(path, color = accent, style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink.toArgb()
            textSize = 11.dp.toPx()
            isFakeBoldText = true
        }

        // Oy intercept (0; c)
        if (c in yMin..yMax) {
            drawCircle(color = theory, radius = 4.5.dp.toPx(), center = Offset(sx(0f), sy(c)))
        }

        // Vertex
        if (x0 in xMin..xMax && y0 in yMin..yMax) {
            val vp = Offset(sx(x0), sy(y0))
            drawCircle(color = Color.White, radius = 6.dp.toPx(), center = vp)
            drawCircle(color = accent, radius = 4.5.dp.toPx(), center = vp)
            drawContext.canvas.nativeCanvas.drawText(
                "В(${fmtNum(x0)}; ${fmtNum(y0)})",
                (vp.x + 8.dp.toPx()).coerceIn(pad, size.width - 88.dp.toPx()),
                (vp.y - 8.dp.toPx()).coerceIn(pad + 12.dp.toPx(), size.height - 8.dp.toPx()),
                labelPaint,
            )
        }

        // Roots
        if (d >= -0.05f) {
            val safeD = d.coerceAtLeast(0f)
            val roots = if (safeD < 0.03f) listOf(x0) else listOf((-b - sqrt(safeD)) / (2f * a), (-b + sqrt(safeD)) / (2f * a))
            roots.forEach { r ->
                if (r in xMin..xMax) {
                    val rp = Offset(sx(r), sy(0f))
                    drawCircle(color = Color.White, radius = 6.5.dp.toPx(), center = rp)
                    drawCircle(color = ok, radius = 4.8.dp.toPx(), center = rp)
                }
            }
        }
    }
}

@Composable
private fun LineLabContent(onPractice: () -> Unit) {
    var k by rememberSaveable { mutableFloatStateOf(1.5f) }
    var b by rememberSaveable { mutableFloatStateOf(-1f) }
    val challengeDone = abs(k + 1f) < 0.05f && abs(b - 3f) < 0.05f

    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val signB = when {
            abs(b) < 0.05f -> ""
            b > 0 -> " + ${fmtNum(b)}"
            else -> " − ${fmtNum(-b)}"
        }
        Text(
            text = "y = ${fmtNum(k)}x$signB",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        )

        val accent = Brand.Accent
        val ok = Brand.Ok
        val theory = Brand.Theory
        val ink = Brand.Ink
        val inkSoft = Brand.InkSoft
        val line = Brand.Line
        val bg = Brand.Paper.copy(alpha = 0.65f)

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(236.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(bg)
                .border(1.dp, line, RoundedCornerShape(18.dp)),
        ) {
            val pad = 20.dp.toPx()
            val minV = -6f
            val maxV = 6f
            val w = (size.width - 2 * pad).coerceAtLeast(20f)
            val h = (size.height - 2 * pad).coerceAtLeast(20f)
            fun sx(x: Float) = pad + (x - minV) / (maxV - minV) * w
            fun sy(y: Float) = pad + h - (y - minV) / (maxV - minV) * h

            for (g in -6..6) {
                drawLine(line, Offset(sx(g.toFloat()), pad), Offset(sx(g.toFloat()), pad + h), 1f)
                drawLine(line, Offset(pad, sy(g.toFloat())), Offset(pad + w, sy(g.toFloat())), 1f)
            }
            val axisColor = inkSoft.copy(alpha = 0.75f)
            drawLine(axisColor, Offset(pad, sy(0f)), Offset(pad + w, sy(0f)), 1.6.dp.toPx())
            drawLine(axisColor, Offset(sx(0f), pad), Offset(sx(0f), pad + h), 1.6.dp.toPx())

            // Slope step triangle from x=0 to x=1
            if (b in minV..maxV && (b + k) in minV..maxV) {
                val p0 = Offset(sx(0f), sy(b))
                val pMid = Offset(sx(1f), sy(b))
                val p1 = Offset(sx(1f), sy(b + k))
                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                drawLine(theory, p0, pMid, 2.dp.toPx(), pathEffect = dash)
                drawLine(theory, pMid, p1, 2.dp.toPx(), pathEffect = dash)
            }

            // Line segment clipped across [-6, 6]
            val pts = ArrayList<Offset>()
            for (i in 0..120) {
                val x = minV + (maxV - minV) * i / 120f
                val y = k * x + b
                if (y in minV..maxV) pts += Offset(sx(x), sy(y))
            }
            if (pts.size >= 2) {
                drawLine(accent, pts.first(), pts.last(), strokeWidth = 2.8.dp.toPx(), cap = StrokeCap.Round)
            }

            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ink.toArgb()
                textSize = 11.dp.toPx()
                isFakeBoldText = true
            }
            if (b in minV..maxV) {
                val py = Offset(sx(0f), sy(b))
                drawCircle(Color.White, 6.dp.toPx(), py)
                drawCircle(theory, 4.6.dp.toPx(), py)
                drawContext.canvas.nativeCanvas.drawText("(0; ${fmtNum(b)})", py.x + 8.dp.toPx(), py.y - 6.dp.toPx(), labelPaint)
            }
            if (abs(k) > 0.05f) {
                val xRoot = -b / k
                if (xRoot in minV..maxV) {
                    val px = Offset(sx(xRoot), sy(0f))
                    drawCircle(Color.White, 6.dp.toPx(), px)
                    drawCircle(ok, 4.6.dp.toPx(), px)
                }
            }
        }

        LabSliderRow(
            label = "k = ${fmtNum(k)} (наклон: шаг Δy при Δx = 1)",
            value = k,
            range = -4f..4f,
            steps = 15,
            onChange = { k = (it * 2f).roundToInt() / 2f },
        )
        LabSliderRow(
            label = "b = ${fmtNum(b)} (пересечение с осью Oy)",
            value = b,
            range = -5f..5f,
            steps = 9,
            onChange = { b = it.roundToInt().toFloat() },
        )

        val slopeDesc = when {
            k > 0.05f -> "k > 0 — прямая растёт вправо вверх (за каждый +1 по x высота меняется на +${fmtNum(k)})."
            k < -0.05f -> "k < 0 — прямая убывает вправо вниз (за каждый +1 по x высота падает на ${fmtNum(abs(k))})."
            else -> "k = 0 — прямая горизонтальна и параллельна оси Ox на высоте y = ${fmtNum(b)}."
        }
        LabInfoBox(title = "Пунктирная ступенька наклона", body = "$slopeDesc Ось Oy прямая всегда пересекает в точке (0; ${fmtNum(b)}).")

        LabChallengeBox(
            done = challengeDone,
            prompt = "Мини-эксперимент: настрой убывающую прямую, которая стартует на высоте b = 3 и пересекает ось Ox в точке (3; 0).",
            doneText = "Точно! При k = −1 и b = 3 прямая y = −x + 3 проходит через (0; 3) и (3; 0).",
        )

        SoftButton(
            text = "Потренировать линейную функцию",
            modifier = Modifier.fillMaxWidth(),
            icon = R.drawable.ic_target,
            onClick = onPractice,
        )
    }
}

@Composable
private fun TriangleLabContent(
    onPracticePythagoras: () -> Unit,
    onPracticeArea: () -> Unit,
) {
    var legA by rememberSaveable { mutableFloatStateOf(6f) }
    var legB by rememberSaveable { mutableFloatStateOf(8f) }

    val aInt = legA.roundToInt()
    val bInt = legB.roundToInt()
    val hyp2 = aInt * aInt + bInt * bInt
    val hyp = sqrt(hyp2.toDouble()).toFloat()
    val hypInt = hyp.roundToInt()
    val isPythagoreanTriple = hypInt * hypInt == hyp2
    val area = 0.5f * aInt * bInt
    val challengeDone = isPythagoreanTriple && !(setOf(aInt, bInt) == setOf(3, 4))

    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "c = √(${aInt}² + ${bInt}²) = ${if (isPythagoreanTriple) "$hypInt" else fmtNum(hyp)}",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
            if (isPythagoreanTriple) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(Brand.OkSoft)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text("Пифагорова тройка!", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = Brand.Ok)
                }
            }
        }

        val accent = Brand.Accent
        val fill = Brand.AccentSoft
        val ink = Brand.Ink
        val line = Brand.Line
        val bg = Brand.Paper.copy(alpha = 0.65f)

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(bg)
                .border(1.dp, line, RoundedCornerShape(18.dp)),
        ) {
            val pad = 38.dp.toPx()
            val availW = (size.width - 2 * pad).coerceAtLeast(30f)
            val availH = (size.height - 2 * pad).coerceAtLeast(30f)
            val scale = minOf(availW / aInt.toFloat(), availH / bInt.toFloat())
            val drawW = aInt * scale
            val drawH = bInt * scale
            val ox = (size.width - drawW) / 2f
            val oy = (size.height + drawH) / 2f

            val pC = Offset(ox, oy)
            val pB = Offset(ox + drawW, oy)
            val pA = Offset(ox, oy - drawH)

            val path = Path().apply {
                moveTo(pC.x, pC.y)
                lineTo(pB.x, pB.y)
                lineTo(pA.x, pA.y)
                close()
            }
            drawPath(path, fill)
            drawPath(path, accent, style = Stroke(width = 2.6.dp.toPx(), join = StrokeJoin.Round))

            // Right angle marker at C
            val sq = 14.dp.toPx()
            val ra = Path().apply {
                moveTo(pC.x + sq, pC.y)
                lineTo(pC.x + sq, pC.y - sq)
                lineTo(pC.x, pC.y - sq)
            }
            drawPath(ra, accent, style = Stroke(width = 1.8.dp.toPx()))

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ink.toArgb()
                textSize = 13.dp.toPx()
                isFakeBoldText = true
                textAlign = Paint.Align.CENTER
            }
            drawContext.canvas.nativeCanvas.drawText("a = $aInt", (pC.x + pB.x) / 2f, pC.y + 20.dp.toPx(), paint)
            drawContext.canvas.nativeCanvas.drawText("b = $bInt", pC.x - 24.dp.toPx(), (pC.y + pA.y) / 2f, paint)
            drawContext.canvas.nativeCanvas.drawText(
                "c = ${if (isPythagoreanTriple) "$hypInt" else fmtNum(hyp)}",
                (pA.x + pB.x) / 2f + 22.dp.toPx(),
                (pA.y + pB.y) / 2f - 8.dp.toPx(),
                paint,
            )
        }

        LabSliderRow(
            label = "Катет a = $aInt",
            value = legA,
            range = 3f..15f,
            steps = 11,
            onChange = { legA = it.roundToInt().toFloat() },
        )
        LabSliderRow(
            label = "Катет b = $bInt",
            value = legB,
            range = 3f..15f,
            steps = 11,
            onChange = { legB = it.roundToInt().toFloat() },
        )

        LabInfoBox(
            title = "Квадраты сторон и площадь",
            body = "${aInt}² + ${bInt}² = ${aInt * aInt} + ${bInt * bInt} = $hyp2 → c = ${if (isPythagoreanTriple) "$hypInt" else fmtNum(hyp)}.\n" +
                "Площадь прямоугольного треугольника: S = ½ · $aInt · $bInt = ${fmtNum(area)}.",
        )

        LabChallengeBox(
            done = challengeDone,
            prompt = "Мини-эксперимент: подбери ползунками целую пифагорову тройку (кроме 3-4-5), например с гипотенузой 13 или 17.",
            doneText = "Найдена целая тройка ($aInt; $bInt; $hypInt): ${aInt}² + ${bInt}² = ${hypInt}²!",
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton("Пифагор", Modifier.weight(1f), icon = R.drawable.ic_triangle, onClick = onPracticePythagoras)
            SoftButton("Площадь", Modifier.weight(1f), icon = R.drawable.ic_target, onClick = onPracticeArea)
        }
    }
}

@Composable
private fun ExpLogLabContent(onPractice: () -> Unit) {
    val bases = listOf(0.5f, 1.5f, 2f, 3f)
    var base by rememberSaveable { mutableFloatStateOf(2f) }
    var xVal by rememberSaveable { mutableFloatStateOf(1.5f) }

    val yExp = base.toDouble().pow(xVal.toDouble()).toFloat()
    val challengeDone = base < 1f

    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Основание a = ${fmtNum(base)}: y = aˣ и y = logₐ(x)",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            bases.forEach { bOpt ->
                val sel = abs(base - bOpt) < 0.05f
                SelectChip(
                    text = "a = ${fmtNum(bOpt)}",
                    selected = sel,
                    modifier = Modifier.weight(1f),
                    onClick = { base = bOpt },
                )
            }
        }

        val accent = Brand.Accent
        val ok = Brand.Ok
        val theory = Brand.Theory
        val inkSoft = Brand.InkSoft
        val line = Brand.Line
        val bg = Brand.Paper.copy(alpha = 0.65f)

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(236.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(bg)
                .border(1.dp, line, RoundedCornerShape(18.dp)),
        ) {
            val pad = 20.dp.toPx()
            val minV = -3f
            val maxV = 6f
            val w = (size.width - 2 * pad).coerceAtLeast(20f)
            val h = (size.height - 2 * pad).coerceAtLeast(20f)
            fun sx(x: Float) = pad + (x - minV) / (maxV - minV) * w
            fun sy(y: Float) = pad + h - (y - minV) / (maxV - minV) * h

            for (g in -3..6) {
                drawLine(line, Offset(sx(g.toFloat()), pad), Offset(sx(g.toFloat()), pad + h), 1f)
                drawLine(line, Offset(pad, sy(g.toFloat())), Offset(pad + w, sy(g.toFloat())), 1f)
            }
            val axisColor = inkSoft.copy(alpha = 0.75f)
            drawLine(axisColor, Offset(pad, sy(0f)), Offset(pad + w, sy(0f)), 1.6.dp.toPx())
            drawLine(axisColor, Offset(sx(0f), pad), Offset(sx(0f), pad + h), 1.6.dp.toPx())

            // Mirror line y = x
            drawLine(
                color = theory.copy(alpha = 0.6f),
                start = Offset(sx(minV), sy(minV)),
                end = Offset(sx(maxV), sy(maxV)),
                strokeWidth = 1.4.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
            )

            // y = a^x
            val expPath = Path()
            var expStarted = false
            for (i in 0..140) {
                val x = minV + (maxV - minV) * i / 140f
                val y = base.toDouble().pow(x.toDouble()).toFloat()
                if (y in minV..maxV) {
                    if (!expStarted) { expPath.moveTo(sx(x), sy(y)); expStarted = true } else expPath.lineTo(sx(x), sy(y))
                } else expStarted = false
            }
            drawPath(expPath, accent, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))

            // y = log_a(x)
            val logPath = Path()
            var logStarted = false
            val lnBase = ln(base.toDouble())
            for (i in 1..140) {
                val x = 0.04f + (maxV - 0.04f) * i / 140f
                val y = (ln(x.toDouble()) / lnBase).toFloat()
                if (y in minV..maxV) {
                    if (!logStarted) { logPath.moveTo(sx(x), sy(y)); logStarted = true } else logPath.lineTo(sx(x), sy(y))
                } else logStarted = false
            }
            drawPath(logPath, ok, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))

            // Symmetric pair (xVal; yExp) <-> (yExp; xVal)
            if (xVal in minV..maxV && yExp in minV..maxV) {
                val p1 = Offset(sx(xVal), sy(yExp))
                val p2 = Offset(sx(yExp), sy(xVal))
                drawLine(theory, p1, p2, 1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                drawCircle(accent, 5.dp.toPx(), p1)
                drawCircle(ok, 5.dp.toPx(), p2)
            }
        }

        LabSliderRow(
            label = "Показатель x = ${fmtNum(xVal)} → aˣ = ${fmtNum(yExp)}, значит logₐ(${fmtNum(yExp)}) = ${fmtNum(xVal)}",
            value = xVal,
            range = -1f..2.5f,
            steps = 13,
            onChange = { xVal = (it * 4f).roundToInt() / 4f },
        )

        LabInfoBox(
            title = "Зеркало относительно прямой y = x",
            body = if (base > 1f) {
                "Синяя кривая — степень y = aˣ (всегда проходит через (0; 1)), зелёная — логарифм y = logₐ(x) (всегда проходит через (1; 0)). При a > 1 обе функции растут."
            } else {
                "При 0 < a < 1 обе функции УБЫВАЮТ! Именно поэтому в логарифмических неравенствах с основанием меньше 1 знак неравенства переворачивается."
            },
        )

        LabChallengeBox(
            done = challengeDone,
            prompt = "Мини-эксперимент: переключи основание на a = 0,5 и посмотри, почему знак неравенства при a < 1 меняется на противоположный.",
            doneText = "Видно глазами: при a = 0,5 большему x соответствует МЕНЬШИЙ log₀,₅(x)!",
        )

        SoftButton(
            text = "Потренировать логарифмы",
            modifier = Modifier.fillMaxWidth(),
            icon = R.drawable.ic_target,
            onClick = onPractice,
        )
    }
}

@Composable
private fun LabSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = Brand.Accent,
                activeTrackColor = Brand.Accent,
                inactiveTrackColor = Brand.Line,
            ),
        )
    }
}

@Composable
private fun LabInfoBox(title: String, body: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Brand.Paper.copy(alpha = 0.7f))
            .border(1.dp, Brand.Line, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Brand.Accent)
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LabChallengeBox(done: Boolean, prompt: String, doneText: String) {
    val bg = if (done) Brand.OkSoft else Brand.TheorySoft
    val fg = if (done) Brand.Ok else Brand.Theory
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(fg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(if (done) R.drawable.ic_check else R.drawable.ic_bulb),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = if (done) doneText else prompt,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (done) FontWeight.SemiBold else FontWeight.Normal),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun formatQuadraticFormula(a: Float, b: Float, c: Float): String {
    val aPart = when {
        abs(a - 1f) < 0.05f -> "x²"
        abs(a + 1f) < 0.05f -> "−x²"
        else -> "${fmtNum(a)}x²"
    }
    val bPart = when {
        abs(b) < 0.05f -> ""
        abs(b - 1f) < 0.05f -> " + x"
        abs(b + 1f) < 0.05f -> " − x"
        b > 0f -> " + ${fmtNum(b)}x"
        else -> " − ${fmtNum(-b)}x"
    }
    val cPart = when {
        abs(c) < 0.05f -> ""
        c > 0f -> " + ${fmtNum(c)}"
        else -> " − ${fmtNum(-c)}"
    }
    return "y = $aPart$bPart$cPart"
}

private fun fmtNum(v: Float): String {
    val r = v.roundToInt()
    val raw = if (abs(v - r) < 0.03f) "$r" else String.format(Locale.US, "%.1f", v).replace('.', ',')
    return raw.replace('-', '−')
}

/**
 * Общая шторка «Суть за 30 секунд» человеческим языком («на пальцах»), вызываемая из тренировки, главного экрана и учебника.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TheoryBottomSheet(
    card: TheoryCard,
    onDismiss: () -> Unit,
    onOpenLab: ((String) -> Unit)? = null,
    onPracticeTopic: ((String) -> Unit)? = null,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Brand.Paper,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(Brand.AccentSoft)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text("Суть · 30 сек", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = Brand.Accent)
                }
                Text(card.title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold))
            }

            Text(card.idea, style = MaterialTheme.typography.bodyLarge)

            Column(
                Modifier
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Правило", style = MaterialTheme.typography.labelLarge, color = Brand.Accent)
                MathText(card.rule, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Пример", style = MaterialTheme.typography.labelLarge, color = Brand.Ok)
                MathText(card.example, style = MaterialTheme.typography.bodyMedium)
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brand.ErrorSoft)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("Частая ловушка", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Brand.Error)
                MathText(card.trap, style = MaterialTheme.typography.bodyMedium)
            }

            val labId = card.labId
            if (labId != null && onOpenLab != null) {
                SoftButton(
                    text = "Покрутить на живом графике",
                    modifier = Modifier.fillMaxWidth(),
                    icon = R.drawable.ic_axes,
                    onClick = {
                        onDismiss()
                        onOpenLab(labId)
                    },
                )
            }

            if (onPracticeTopic != null) {
                InkButton(
                    text = "Решить 5 задач по теме",
                    modifier = Modifier.fillMaxWidth(),
                    icon = R.drawable.ic_arrow,
                    onClick = {
                        onDismiss()
                        onPracticeTopic(card.topicId)
                    },
                )
            } else {
                HorizontalDivider(color = Brand.Line)
                Spacer(Modifier.height(2.dp))
                InkButton(
                    text = "Понятно, к задаче",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onDismiss,
                )
            }
        }
    }
}
