package app.nastavnik.math.generators

import app.nastavnik.math.Answer
import app.nastavnik.math.Figure
import app.nastavnik.math.GeneratedTask
import app.nastavnik.math.MisconceptionAnswer
import app.nastavnik.math.Q
import app.nastavnik.math.TaskGenerator
import kotlin.random.Random

/** Линейная функция y = kx + b: значение в точке, угловой коэффициент k и свободный член b с графиком. */
class LinearFunctionGenerator : TaskGenerator {
    override val id: String = "linear_func"
    override val topicId: String = "linear_function"
    override val title: String = "Линейная функция"

    override fun generate(seed: Long, level: Int): GeneratedTask {
        val lvl = level.coerceIn(1, 3)
        val rng = Random(seed)

        var k: Int
        var b: Int
        while (true) {
            k = rng.nextInt(-4, 5)
            b = rng.nextInt(-5, 6)
            if (k == 0 || k == 1 || k == -1 || b == 0) continue
            break
        }
        val expr = "${k}*x+(${b})"
        val displayFormula = "y = ${MathFmt.leadVar(k)}${MathFmt.signedConst(b)}"

        return when (lvl) {
            1 -> {
                var x0: Int
                var y0: Int
                var wrongSignB: Int
                var wrongSignK: Int
                while (true) {
                    x0 = rng.nextInt(-4, 5)
                    if (x0 == 0) continue
                    y0 = k * x0 + b
                    wrongSignB = k * x0 - b
                    wrongSignK = -k * x0 + b
                    if (y0 != wrongSignB && y0 != wrongSignK && wrongSignB != wrongSignK) break
                }
                val plot = Figure.FunctionPlot(
                    expr = expr,
                    xMin = -6.0,
                    xMax = 6.0,
                    marks = listOf(0.0 to b.toDouble()),
                )
                GeneratedTask(
                    genId = id,
                    topicId = topicId,
                    level = 1,
                    seed = seed,
                    statement = "Дана линейная функция $displayFormula. Найдите значение y при x = ${MathFmt.num(x0)}.",
                    answer = Answer.Num(Q.of(y0)),
                    inputHint = "Введите число",
                    steps = listOf(
                        "Подставим x = ${MathFmt.num(x0)} в формулу $displayFormula.",
                        "y = ${MathFmt.num(k)} · (${MathFmt.num(x0)})${MathFmt.signedConst(b)} = ${MathFmt.num(k * x0)}${MathFmt.signedConst(b)} = ${MathFmt.num(y0)}.",
                    ),
                    misconceptions = listOf(
                        MisconceptionAnswer("sign_transfer", Answer.Num(Q.of(wrongSignB))),
                        MisconceptionAnswer("slope_sign_wrong", Answer.Num(Q.of(wrongSignK))),
                    ),
                    figure = plot,
                )
            }
            2 -> {
                val x1 = rng.nextInt(-3, 2)
                val dx = rng.nextInt(1, 4)
                val x2 = x1 + dx
                val y1 = k * x1 + b
                val y2 = k * x2 + b
                val dy = y2 - y1
                val ans = Q.of(k)
                val wrongInv = Q.of(dx, dy)
                val wrongSign = Q.of(-k)
                require(ans != wrongInv && ans != wrongSign)
                val plot = Figure.FunctionPlot(
                    expr = expr,
                    xMin = (minOf(x1, -4) - 1).toDouble(),
                    xMax = (maxOf(x2, 4) + 1).toDouble(),
                    marks = listOf(x1.toDouble() to y1.toDouble(), x2.toDouble() to y2.toDouble()),
                )
                GeneratedTask(
                    genId = id,
                    topicId = topicId,
                    level = 2,
                    seed = seed,
                    statement = "График линейной функции y = kx + b проходит через точки A(${MathFmt.num(x1)}; ${MathFmt.num(y1)}) и B(${MathFmt.num(x2)}; ${MathFmt.num(y2)}). Найдите угловой коэффициент k.",
                    answer = Answer.Num(ans),
                    inputHint = "Введите число",
                    steps = listOf(
                        "Угловой коэффициент: k = (y₂ − y₁) / (x₂ − x₁).",
                        "k = (${MathFmt.num(y2)} − (${MathFmt.num(y1)})) / (${MathFmt.num(x2)} − (${MathFmt.num(x1)})) = ${MathFmt.num(dy)} / $dx = ${MathFmt.num(k)}.",
                    ),
                    misconceptions = listOf(
                        MisconceptionAnswer("slope_inverted", Answer.Num(wrongInv)),
                        MisconceptionAnswer("slope_sign_wrong", Answer.Num(wrongSign)),
                    ),
                    figure = plot,
                )
            }
            else -> {
                var x1: Int
                var dx: Int
                var x2: Int
                var y1: Int
                var y2: Int
                var wrongBInv: Q
                var wrongBSign: Q
                while (true) {
                    x1 = rng.nextInt(-3, 3)
                    if (x1 == 0) continue
                    dx = rng.nextInt(1, 4)
                    x2 = x1 + dx
                    y1 = k * x1 + b
                    y2 = k * x2 + b
                    val invK = Q.of(dx, y2 - y1)
                    wrongBInv = Q.of(y1) - invK * Q.of(x1)
                    wrongBSign = Q.of(y1 + k * x1)
                    if (Q.of(b) != wrongBInv && Q.of(b) != wrongBSign && wrongBInv != wrongBSign) break
                }
                val plot = Figure.FunctionPlot(
                    expr = expr,
                    xMin = (minOf(x1, -4) - 1).toDouble(),
                    xMax = (maxOf(x2, 4) + 1).toDouble(),
                    marks = listOf(x1.toDouble() to y1.toDouble(), x2.toDouble() to y2.toDouble()),
                )
                GeneratedTask(
                    genId = id,
                    topicId = topicId,
                    level = 3,
                    seed = seed,
                    statement = "Прямая y = kx + b проходит через точки A(${MathFmt.num(x1)}; ${MathFmt.num(y1)}) и B(${MathFmt.num(x2)}; ${MathFmt.num(y2)}). Найдите свободный член b.",
                    answer = Answer.Num(Q.of(b)),
                    inputHint = "Введите число",
                    steps = listOf(
                        "Найдём k = (${MathFmt.num(y2)} − (${MathFmt.num(y1)})) / (${MathFmt.num(x2)} − (${MathFmt.num(x1)})) = ${MathFmt.num(k)}.",
                        "Подставим координаты точки A в y = ${MathFmt.leadVar(k)} + b: ${MathFmt.num(y1)} = ${MathFmt.num(k)}·(${MathFmt.num(x1)}) + b.",
                        "Отсюда b = ${MathFmt.num(y1)} − (${MathFmt.num(k * x1)}) = ${MathFmt.num(b)}.",
                    ),
                    misconceptions = listOf(
                        MisconceptionAnswer("slope_inverted", Answer.Num(wrongBInv)),
                        MisconceptionAnswer("slope_sign_wrong", Answer.Num(wrongBSign)),
                    ),
                    figure = plot,
                )
            }
        }
    }
}
