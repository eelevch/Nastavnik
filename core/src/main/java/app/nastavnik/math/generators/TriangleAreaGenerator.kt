package app.nastavnik.math.generators

import app.nastavnik.math.Answer
import app.nastavnik.math.Figure
import app.nastavnik.math.GeneratedTask
import app.nastavnik.math.MisconceptionAnswer
import app.nastavnik.math.Point2D
import app.nastavnik.math.Q
import app.nastavnik.math.TaskGenerator
import kotlin.random.Random

/** Площадь треугольника (прямоугольный, основание+высота, по координатам вершин) с чертежом. */
class TriangleAreaGenerator : TaskGenerator {
    override val id: String = "tri_area"
    override val topicId: String = "triangle_area"
    override val title: String = "Площадь треугольника"

    override fun generate(seed: Long, level: Int): GeneratedTask {
        val lvl = level.coerceIn(1, 3)
        val rng = Random(seed)

        var base: Int
        var height: Int
        while (true) {
            base = rng.nextInt(4, 15)
            height = rng.nextInt(3, 13)
            if ((base * height) % 2 != 0) continue
            val area = base * height / 2
            if (area != base * height && area != base + height) break
        }
        val area = base * height / 2
        val wrongNoHalf = base * height
        val wrongAdd = base + height
        require(area * 2 == base * height)

        return when (lvl) {
            1 -> {
                val fig = Figure.Polygon(
                    points = listOf(Point2D(0.0, 0.0), Point2D(base.toDouble(), 0.0), Point2D(0.0, height.toDouble())),
                    vertexLabels = listOf("C", "B", "A"),
                    sideLabels = listOf("$base", null, "$height"),
                    rightAngleAt = 0,
                )
                GeneratedTask(
                    genId = id,
                    topicId = topicId,
                    level = 1,
                    seed = seed,
                    statement = "Найдите площадь прямоугольного треугольника ABC (∠C = 90°), если катеты AC = $height и BC = $base.",
                    answer = Answer.Num(Q.of(area)),
                    inputHint = "Введите число",
                    steps = listOf(
                        "Площадь прямоугольного треугольника равна половине произведения катетов: S = ½ · AC · BC.",
                        "S = ½ · $height · $base = $area.",
                    ),
                    misconceptions = listOf(
                        MisconceptionAnswer("forgot_half", Answer.Num(Q.of(wrongNoHalf))),
                        MisconceptionAnswer("used_perimeter", Answer.Num(Q.of(wrongAdd))),
                    ),
                    figure = fig,
                )
            }
            2 -> {
                val shift = rng.nextInt(1, base)
                val fig = Figure.Polygon(
                    points = listOf(Point2D(0.0, 0.0), Point2D(base.toDouble(), 0.0), Point2D(shift.toDouble(), height.toDouble())),
                    vertexLabels = listOf("A", "B", "C"),
                    sideLabels = listOf("a = $base", null, null),
                    rightAngleAt = null,
                )
                GeneratedTask(
                    genId = id,
                    topicId = topicId,
                    level = 2,
                    seed = seed,
                    statement = "Основание AB треугольника ABC равно $base, а высота, проведённая к AB из вершины C, равна $height. Найдите площадь треугольника.",
                    answer = Answer.Num(Q.of(area)),
                    inputHint = "Введите число",
                    steps = listOf(
                        "Площадь треугольника: S = ½ · a · h.",
                        "S = ½ · $base · $height = $area.",
                    ),
                    misconceptions = listOf(
                        MisconceptionAnswer("forgot_half", Answer.Num(Q.of(wrongNoHalf))),
                        MisconceptionAnswer("used_perimeter", Answer.Num(Q.of(wrongAdd))),
                    ),
                    figure = fig,
                )
            }
            else -> {
                val x1 = rng.nextInt(-3, 4)
                val y1 = rng.nextInt(-3, 4)
                val x2 = x1 + base
                val x3 = x1 + rng.nextInt(1, base)
                val y3 = y1 + height
                val fig = Figure.Polygon(
                    points = listOf(
                        Point2D(x1.toDouble(), y1.toDouble()),
                        Point2D(x2.toDouble(), y1.toDouble()),
                        Point2D(x3.toDouble(), y3.toDouble()),
                    ),
                    vertexLabels = listOf(
                        "A(${MathFmt.num(x1)}; ${MathFmt.num(y1)})",
                        "B(${MathFmt.num(x2)}; ${MathFmt.num(y1)})",
                        "C(${MathFmt.num(x3)}; ${MathFmt.num(y3)})",
                    ),
                    sideLabels = listOf(null, null, null),
                    rightAngleAt = null,
                )
                GeneratedTask(
                    genId = id,
                    topicId = topicId,
                    level = 3,
                    seed = seed,
                    statement = "Найдите площадь треугольника с вершинами A(${MathFmt.num(x1)}; ${MathFmt.num(y1)}), B(${MathFmt.num(x2)}; ${MathFmt.num(y1)}), C(${MathFmt.num(x3)}; ${MathFmt.num(y3)}).",
                    answer = Answer.Num(Q.of(area)),
                    inputHint = "Введите число",
                    steps = listOf(
                        "Точки A и B лежат на одной горизонтальной прямой y = ${MathFmt.num(y1)}, длина основания AB = ${MathFmt.num(x2)} − (${MathFmt.num(x1)}) = $base.",
                        "Высота из C к прямой AB равна разности ординат: h = ${MathFmt.num(y3)} − (${MathFmt.num(y1)}) = $height.",
                        "Площадь: S = ½ · $base · $height = $area.",
                    ),
                    misconceptions = listOf(
                        MisconceptionAnswer("forgot_half", Answer.Num(Q.of(wrongNoHalf))),
                        MisconceptionAnswer("used_perimeter", Answer.Num(Q.of(wrongAdd))),
                    ),
                    figure = fig,
                )
            }
        }
    }
}
