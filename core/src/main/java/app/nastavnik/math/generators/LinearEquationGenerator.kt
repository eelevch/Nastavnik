package app.nastavnik.math.generators

import app.nastavnik.math.Answer
import app.nastavnik.math.GeneratedTask
import app.nastavnik.math.MisconceptionAnswer
import app.nastavnik.math.Q
import app.nastavnik.math.TaskGenerator
import kotlin.random.Random

/** Линейные уравнения с целым корнем (3 уровня сложности). */
class LinearEquationGenerator : TaskGenerator {
    override val id: String = "lin_eq"
    override val topicId: String = "linear_equations"
    override val title: String = "Линейные уравнения"

    override fun generate(seed: Long, level: Int): GeneratedTask {
        val lvl = level.coerceIn(1, 3)
        val rng = Random(seed)
        return when (lvl) {
            1 -> genLevel1(seed, rng)
            2 -> genLevel2(seed, rng)
            else -> genLevel3(seed, rng)
        }
    }

    private fun genLevel1(seed: Long, rng: Random): GeneratedTask {
        // a*x + b = c, корень x0 — целое, |x0| >= 2, a >= 2, b != 0
        var a: Int
        var x0: Int
        var b: Int
        var c: Int
        while (true) {
            a = rng.nextInt(2, 9)
            x0 = rng.nextInt(-9, 10)
            b = rng.nextInt(-15, 16)
            if (x0 == 0 || x0 == 1 || x0 == -1 || b == 0) continue
            c = a * x0 + b
            if (c == 0) continue
            val wrongTransfer = Q.of(c + b, a)
            val wrongDiv = Q.of(a, c - b)
            val ans = Q.of(x0)
            if (wrongTransfer != ans && wrongDiv != ans) break
        }
        val rhs = c - b
        require(a * x0 + b == c)
        val eq = "${MathFmt.leadVar(a)}${MathFmt.signedConst(b)} = ${MathFmt.num(c)}"
        val steps = listOf(
            "Перенесём ${MathFmt.num(b)} в правую часть с противоположным знаком: ${MathFmt.leadVar(a)} = ${MathFmt.num(c)}${MathFmt.signedConst(-b)}",
            "Упростим правую часть: ${MathFmt.leadVar(a)} = ${MathFmt.num(rhs)}",
            "Разделим обе части на $a: x = ${MathFmt.num(rhs)} / $a = ${MathFmt.num(x0)}",
        )
        return GeneratedTask(
            genId = id,
            topicId = topicId,
            level = 1,
            seed = seed,
            statement = "Решите уравнение:\n$eq",
            answer = Answer.Num(Q.of(x0)),
            inputHint = "Введите число, например: −3",
            steps = steps,
            misconceptions = listOf(
                MisconceptionAnswer("sign_transfer", Answer.Num(Q.of(c + b, a))),
                MisconceptionAnswer("divide_inverted", Answer.Num(Q.of(a, rhs))),
            ),
        )
    }

    private fun genLevel2(seed: Long, rng: Random): GeneratedTask {
        // a*x + b = c*x + d
        var a: Int
        var c: Int
        var x0: Int
        var b: Int
        var d: Int
        while (true) {
            a = rng.nextInt(2, 10)
            c = rng.nextInt(-6, 9)
            if (c == 0 || a == c || a + c == 0) continue
            x0 = rng.nextInt(-8, 9)
            if (x0 == 0 || x0 == 1 || x0 == -1) continue
            b = rng.nextInt(-14, 15)
            if (b == 0) continue
            d = (a - c) * x0 + b
            if (d == 0 || d == b) continue
            val ans = Q.of(x0)
            val wrongTransferConst = Q.of(d + b, a - c)
            val wrongTransferX = Q.of(d - b, a + c)
            val wrongDiv = Q.of(a - c, d - b)
            if (wrongTransferConst != ans && wrongTransferX != ans && wrongDiv != ans) break
        }
        require(a * x0 + b == c * x0 + d)
        val eq = "${MathFmt.leadVar(a)}${MathFmt.signedConst(b)} = ${MathFmt.leadVar(c)}${MathFmt.signedConst(d)}"
        val k = a - c
        val rhs = d - b
        val steps = listOf(
            "Перенесём слагаемые с x влево, а числа вправо, меняя знаки: ${MathFmt.leadVar(a)}${MathFmt.signedVar(-c)} = ${MathFmt.num(d)}${MathFmt.signedConst(-b)}",
            "Приведём подобные: ${MathFmt.leadVar(k)} = ${MathFmt.num(rhs)}",
            "Найдём x = ${MathFmt.num(rhs)} / ${MathFmt.num(k)} = ${MathFmt.num(x0)}",
        )
        return GeneratedTask(
            genId = id,
            topicId = topicId,
            level = 2,
            seed = seed,
            statement = "Решите уравнение:\n$eq",
            answer = Answer.Num(Q.of(x0)),
            inputHint = "Введите число",
            steps = steps,
            misconceptions = listOf(
                MisconceptionAnswer("sign_transfer", Answer.Num(Q.of(d + b, k))),
                MisconceptionAnswer("sign_transfer", Answer.Num(Q.of(rhs, a + c))),
                MisconceptionAnswer("divide_inverted", Answer.Num(Q.of(k, rhs))),
            ),
        )
    }

    private fun genLevel3(seed: Long, rng: Random): GeneratedTask {
        // a(x + b) = c*x + d
        var a: Int
        var b: Int
        var c: Int
        var x0: Int
        var d: Int
        while (true) {
            a = rng.nextInt(2, 7) * if (rng.nextBoolean()) 1 else -1
            b = rng.nextInt(-6, 7)
            c = rng.nextInt(-5, 8)
            if (b == 0 || c == 0 || a == c || a + c == 0) continue
            x0 = rng.nextInt(-7, 8)
            if (x0 == 0 || x0 == 1 || x0 == -1) continue
            d = a * (x0 + b) - c * x0
            if (d == 0 || d == a * b) continue
            val ans = Q.of(x0)
            val wrongDist = Q.of(d - b, a - c)
            val wrongSign = Q.of(d + a * b, a - c)
            val wrongDiv = Q.of(a - c, d - a * b)
            if (wrongDist != ans && wrongSign != ans && wrongDiv != ans) break
        }
        require(a * (x0 + b) == c * x0 + d)
        val eq = "${MathFmt.num(a)}${MathFmt.parenXPlus(b)} = ${MathFmt.leadVar(c)}${MathFmt.signedConst(d)}"
        val k = a - c
        val ab = a * b
        val rhs = d - ab
        val steps = listOf(
            "Раскроем скобки, умножив ${MathFmt.num(a)} на каждое слагаемое: ${MathFmt.leadVar(a)}${MathFmt.signedConst(ab)} = ${MathFmt.leadVar(c)}${MathFmt.signedConst(d)}",
            "Перенесём слагаемые с x влево, числа вправо: ${MathFmt.leadVar(k)} = ${MathFmt.num(d)}${MathFmt.signedConst(-ab)} = ${MathFmt.num(rhs)}",
            "Разделим на ${MathFmt.num(k)}: x = ${MathFmt.num(x0)}",
        )
        return GeneratedTask(
            genId = id,
            topicId = topicId,
            level = 3,
            seed = seed,
            statement = "Решите уравнение:\n$eq",
            answer = Answer.Num(Q.of(x0)),
            inputHint = "Введите число",
            steps = steps,
            misconceptions = listOf(
                MisconceptionAnswer("distribute_partial", Answer.Num(Q.of(d - b, k))),
                MisconceptionAnswer("sign_transfer", Answer.Num(Q.of(d + ab, k))),
                MisconceptionAnswer("divide_inverted", Answer.Num(Q.of(k, rhs))),
            ),
        )
    }
}
