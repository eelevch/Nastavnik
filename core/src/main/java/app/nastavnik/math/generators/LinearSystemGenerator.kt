package app.nastavnik.math.generators

import app.nastavnik.math.Answer
import app.nastavnik.math.GeneratedTask
import app.nastavnik.math.MisconceptionAnswer
import app.nastavnik.math.Q
import app.nastavnik.math.TaskGenerator
import kotlin.random.Random

/** Системы двух линейных уравнений с целым решением (x; y). */
class LinearSystemGenerator : TaskGenerator {
    override val id: String = "sys2"
    override val topicId: String = "linear_systems"
    override val title: String = "Системы уравнений 2×2"

    override fun generate(seed: Long, level: Int): GeneratedTask {
        val lvl = level.coerceIn(1, 3)
        val rng = Random(seed)

        var a1: Int
        var b1: Int
        var a2: Int
        var b2: Int
        var x0: Int
        var y0: Int
        var c1: Int
        var c2: Int
        var wrongElimX: Q
        var wrongElimY: Q

        while (true) {
            x0 = rng.nextInt(-6, 7)
            y0 = rng.nextInt(-6, 7)
            if (x0 == 0 || y0 == 0 || x0 == y0) continue
            when (lvl) {
                1 -> {
                    a1 = 1; b1 = 1
                    a2 = 1; b2 = -1
                }
                2 -> {
                    a1 = rng.nextInt(2, 6)
                    b1 = 1
                    a2 = rng.nextInt(1, 5)
                    b2 = 1
                    if (a1 == a2) continue
                }
                else -> {
                    a1 = rng.nextInt(1, 5)
                    b1 = rng.nextInt(1, 5)
                    a2 = rng.nextInt(1, 5)
                    b2 = -b1
                    if (a1 * b2 - a2 * b1 == 0) continue
                }
            }
            c1 = a1 * x0 + b1 * y0
            c2 = a2 * x0 + b2 * y0
            // Ошибка знака при сложении/вычитании уравнений:
            wrongElimX = when (lvl) {
                1 -> Q.of(x0) // x нашли верно, но при подстановке ошиблись знаком (y = c1 + x0)
                2 -> Q.of(c1 + c2, a1 - a2) // сложили правые части при вычитании левых
                else -> Q.of(c1 - c2, a1 + a2) // вычли правые части при сложении левых
            }
            wrongElimY = when (lvl) {
                1 -> Q.of(c1 + x0)
                else -> (Q.of(c1) - Q.of(a1) * wrongElimX) / Q.of(b1)
            }
            val ansPt = Answer.Point(Q.of(x0), Q.of(y0))
            val elimPt = Answer.Point(wrongElimX, wrongElimY)
            val swapPt = Answer.Point(Q.of(y0), Q.of(x0))
            if (elimPt != ansPt && swapPt != ansPt && elimPt != swapPt) break
        }

        require(a1 * x0 + b1 * y0 == c1 && a2 * x0 + b2 * y0 == c2)

        val eq1 = "${MathFmt.leadVar(a1, "x")}${MathFmt.signedVar(b1, "y")} = ${MathFmt.num(c1)}"
        val eq2 = "${MathFmt.leadVar(a2, "x")}${MathFmt.signedVar(b2, "y")} = ${MathFmt.num(c2)}"

        val steps = when (lvl) {
            1 -> listOf(
                "Сложим оба уравнения, чтобы исключить y: 2x = ${MathFmt.num(c1)} + (${MathFmt.num(c2)}) = ${MathFmt.num(c1 + c2)}.",
                "Находим x = ${MathFmt.num(x0)}.",
                "Подставим x в первое уравнение: ${MathFmt.num(x0)} + y = ${MathFmt.num(c1)} ⇒ y = ${MathFmt.num(y0)}.",
            )
            2 -> listOf(
                "Вычтем второе уравнение из первого (y сократится): ${MathFmt.leadVar(a1 - a2)} = ${MathFmt.num(c1)} − (${MathFmt.num(c2)}) = ${MathFmt.num(c1 - c2)}.",
                "Находим x = ${MathFmt.num(x0)}.",
                "Подставим x в первое уравнение: $a1·(${MathFmt.num(x0)}) + y = ${MathFmt.num(c1)} ⇒ y = ${MathFmt.num(y0)}.",
            )
            else -> listOf(
                "Коэффициенты при y противоположны ($b1 и ${MathFmt.num(b2)}), сложим уравнения: ${MathFmt.leadVar(a1 + a2)} = ${MathFmt.num(c1 + c2)}.",
                "Находим x = ${MathFmt.num(x0)}.",
                "Подставим x в первое уравнение: $a1·(${MathFmt.num(x0)}) + ${b1}y = ${MathFmt.num(c1)} ⇒ y = ${MathFmt.num(y0)}.",
            )
        }

        return GeneratedTask(
            genId = id,
            topicId = topicId,
            level = lvl,
            seed = seed,
            statement = "Решите систему уравнений:\n{ $eq1\n{ $eq2",
            answer = Answer.Point(Q.of(x0), Q.of(y0)),
            inputHint = "Пара (x; y), например: (2; −3)",
            steps = steps,
            misconceptions = listOf(
                MisconceptionAnswer("elim_sign", Answer.Point(wrongElimX, wrongElimY)),
                MisconceptionAnswer("coords_swapped", Answer.Point(Q.of(y0), Q.of(x0))),
            ),
        )
    }
}
