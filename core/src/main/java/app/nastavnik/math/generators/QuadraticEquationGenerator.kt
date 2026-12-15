package app.nastavnik.math.generators

import app.nastavnik.math.Answer
import app.nastavnik.math.GeneratedTask
import app.nastavnik.math.MisconceptionAnswer
import app.nastavnik.math.Q
import app.nastavnik.math.TaskGenerator
import kotlin.math.sqrt
import kotlin.random.Random

/** Квадратные уравнения с целыми корнями (3 уровня сложности). */
class QuadraticEquationGenerator : TaskGenerator {
    override val id: String = "quad_eq"
    override val topicId: String = "quadratic_equations"
    override val title: String = "Квадратные уравнения"

    override fun generate(seed: Long, level: Int): GeneratedTask {
        val lvl = level.coerceIn(1, 3)
        val rng = Random(seed)

        var a: Int
        var r1: Int
        var r2: Int
        while (true) {
            a = if (lvl == 3) rng.nextInt(2, 4) else 1
            val range = when (lvl) {
                1 -> 1..8
                2 -> -8..8
                else -> -6..6
            }
            r1 = rng.nextInt(range.first, range.last + 1)
            r2 = rng.nextInt(range.first, range.last + 1)
            if (r1 == r2 || r1 == 0 || r2 == 0) continue
            // Чтобы ошибка знака по Виету (−r1, −r2) отличалась от истинного множества корней
            if (r1 + r2 == 0) continue
            break
        }
        val b = -a * (r1 + r2)
        val c = a * r1 * r2
        val disc = b * b - 4 * a * c
        val sqrtD = sqrt(disc.toDouble()).toInt()
        require(sqrtD * sqrtD == disc)
        require(a * r1 * r1 + b * r1 + c == 0 && a * r2 * r2 + b * r2 + c == 0)

        val eq = "${MathFmt.poly(listOf(a to 2, b to 1, c to 0))} = 0"
        val lo = minOf(r1, r2)
        val hi = maxOf(r1, r2)
        val answer = Answer.NumSet(listOf(Q.of(lo), Q.of(hi)))

        val misconceptions = mutableListOf(
            MisconceptionAnswer("one_root_only", Answer.NumSet(listOf(Q.of(lo)))),
            MisconceptionAnswer("one_root_only", Answer.NumSet(listOf(Q.of(hi)))),
            MisconceptionAnswer("vieta_sign", Answer.NumSet(listOf(Q.of(-hi), Q.of(-lo)))),
        )
        // Если D_wrong = b² − a·c — полный квадрат, добавим точный ответ для ошибки disc_no_4
        val wrongD = b * b - a * c
        if (wrongD > 0) {
            val wSqrt = sqrt(wrongD.toDouble()).toInt()
            if (wSqrt * wSqrt == wrongD && wrongD != disc) {
                val w1 = Q.of(-b - wSqrt, 2 * a)
                val w2 = Q.of(-b + wSqrt, 2 * a)
                val wrongSet = setOf(w1, w2)
                if (wrongSet != setOf(Q.of(lo), Q.of(hi))) {
                    misconceptions += MisconceptionAnswer("disc_no_4", Answer.NumSet(listOf(w1, w2)))
                }
            }
        }

        val steps = if (a == 1) {
            listOf(
                "Коэффициенты: a = 1, b = ${MathFmt.num(b)}, c = ${MathFmt.num(c)}.",
                "Дискриминант: D = b² − 4ac = (${MathFmt.num(b)})² − 4·1·(${MathFmt.num(c)}) = $disc, √D = $sqrtD.",
                "Корни: x₁ = (${MathFmt.num(-b)} − $sqrtD) / 2 = ${MathFmt.num(lo)}, x₂ = (${MathFmt.num(-b)} + $sqrtD) / 2 = ${MathFmt.num(hi)}.",
                "Проверка по Виету: x₁ + x₂ = ${MathFmt.num(lo + hi)} = −b, x₁·x₂ = ${MathFmt.num(lo * hi)} = c.",
            )
        } else {
            listOf(
                "Коэффициенты: a = $a, b = ${MathFmt.num(b)}, c = ${MathFmt.num(c)}.",
                "Дискриминант: D = (${MathFmt.num(b)})² − 4·$a·(${MathFmt.num(c)}) = $disc, √D = $sqrtD.",
                "x₁ = (${MathFmt.num(-b)} − $sqrtD) / ${2 * a} = ${MathFmt.num(lo)}, x₂ = (${MathFmt.num(-b)} + $sqrtD) / ${2 * a} = ${MathFmt.num(hi)}.",
            )
        }

        return GeneratedTask(
            genId = id,
            topicId = topicId,
            level = lvl,
            seed = seed,
            statement = "Найдите все корни уравнения:\n$eq",
            answer = answer,
            inputHint = "Корни через «;», например: −2; 5",
            steps = steps,
            misconceptions = misconceptions,
        )
    }
}
