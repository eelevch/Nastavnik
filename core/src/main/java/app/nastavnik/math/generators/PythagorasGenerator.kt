package app.nastavnik.math.generators

import app.nastavnik.math.Answer
import app.nastavnik.math.Figure
import app.nastavnik.math.GeneratedTask
import app.nastavnik.math.MisconceptionAnswer
import app.nastavnik.math.Point2D
import app.nastavnik.math.Q
import app.nastavnik.math.TaskGenerator
import kotlin.math.sqrt
import kotlin.random.Random

/** Теорема Пифагора с чертежом прямоугольного треугольника (пифагоровы тройки). */
class PythagorasGenerator : TaskGenerator {
    override val id: String = "pythagoras"
    override val topicId: String = "pythagoras"
    override val title: String = "Теорема Пифагора"

    private val triples = listOf(
        Triple(3, 4, 5),
        Triple(5, 12, 13),
        Triple(8, 15, 17),
        Triple(7, 24, 25),
    )

    override fun generate(seed: Long, level: Int): GeneratedTask {
        val lvl = level.coerceIn(1, 3)
        val rng = Random(seed)

        val baseTriple = when (lvl) {
            1 -> triples[rng.nextInt(2)]
            else -> triples[rng.nextInt(triples.size)]
        }
        val scale = when (lvl) {
            1 -> rng.nextInt(1, 4)
            2 -> rng.nextInt(1, 4)
            else -> rng.nextInt(2, 5)
        }
        val swapLegs = rng.nextBoolean()
        val a = (if (swapLegs) baseTriple.second else baseTriple.first) * scale
        val b = (if (swapLegs) baseTriple.first else baseTriple.second) * scale
        val c = baseTriple.third * scale
        require(a * a + b * b == c * c)

        // Вершины: C(0,0) — прямой угол, A(0, a), B(b, 0)
        // Стороны по порядку: C-B (длина b), B-A (гипотенуза c), A-C (длина a)
        val pts = listOf(Point2D(0.0, 0.0), Point2D(b.toDouble(), 0.0), Point2D(0.0, a.toDouble()))

        return if (lvl == 1) {
            // Найти гипотенузу c по катетам a и b
            val fig = Figure.Polygon(
                points = pts,
                vertexLabels = listOf("C", "B", "A"),
                sideLabels = listOf("$b", "?", "$a"),
                rightAngleAt = 0,
            )
            val wrongSum = a + b
            val wrongNoSqrt = a * a + b * b
            require(c != wrongSum && c != wrongNoSqrt)
            GeneratedTask(
                genId = id,
                topicId = topicId,
                level = 1,
                seed = seed,
                statement = "В прямоугольном треугольнике ABC (∠C = 90°) катеты равны AC = $a и BC = $b. Найдите гипотенузу AB.",
                answer = Answer.Num(Q.of(c)),
                inputHint = "Введите длину гипотенузы",
                steps = listOf(
                    "По теореме Пифагора: AB² = AC² + BC².",
                    "AB² = $a² + $b² = ${a * a} + ${b * b} = ${c * c}.",
                    "AB = √${c * c} = $c.",
                ),
                misconceptions = listOf(
                    MisconceptionAnswer("sum_not_squares", Answer.Num(Q.of(wrongSum))),
                    MisconceptionAnswer("leg_as_hyp", Answer.Num(Q.of(kotlin.math.abs(a - b)))),
                ),
                figure = fig,
            )
        } else {
            // Найти неизвестный катет b по катету a и гипотенузе c
            val fig = Figure.Polygon(
                points = pts,
                vertexLabels = listOf("C", "B", "A"),
                sideLabels = listOf("?", "$c", "$a"),
                rightAngleAt = 0,
            )
            val wrongDiff = c - a
            val wrongAddHyp = sqrt((a * a + c * c).toDouble())
            val wrongSumNoSq = c + a
            require(b != wrongDiff && b != wrongSumNoSq)
            GeneratedTask(
                genId = id,
                topicId = topicId,
                level = lvl,
                seed = seed,
                statement = "В прямоугольном треугольнике ABC (∠C = 90°) гипотенуза AB = $c, а катет AC = $a. Найдите катет BC.",
                answer = Answer.Num(Q.of(b)),
                inputHint = "Введите длину катета",
                steps = listOf(
                    "По теореме Пифагора: AC² + BC² = AB², значит BC² = AB² − AC².",
                    "BC² = $c² − $a² = ${c * c} − ${a * a} = ${b * b}.",
                    "BC = √${b * b} = $b.",
                ),
                misconceptions = listOf(
                    MisconceptionAnswer("sum_not_squares", Answer.Num(Q.of(wrongDiff))),
                    MisconceptionAnswer("leg_as_hyp", Answer.Approx(wrongAddHyp, tol = 0.05)),
                    MisconceptionAnswer("leg_as_hyp", Answer.Num(Q.of(wrongSumNoSq))),
                ),
                figure = fig,
            )
        }
    }
}
