package app.nastavnik.math.generators

import app.nastavnik.math.Answer
import app.nastavnik.math.GeneratedTask
import app.nastavnik.math.MisconceptionAnswer
import app.nastavnik.math.Q
import app.nastavnik.math.TaskGenerator
import kotlin.random.Random

/** Действия с обыкновенными дробями (сложение, вычитание, деление). */
class FractionsGenerator : TaskGenerator {
    override val id: String = "frac_ops"
    override val topicId: String = "fractions"
    override val title: String = "Обыкновенные дроби"

    override fun generate(seed: Long, level: Int): GeneratedTask {
        val lvl = level.coerceIn(1, 3)
        val rng = Random(seed)
        return when (lvl) {
            1 -> genAddSub(seed, rng, allowNeg = false, level = 1)
            2 -> genDiv(seed, rng, level = 2)
            else -> if (rng.nextBoolean()) genAddSub(seed, rng, allowNeg = true, level = 3) else genDiv(seed, rng, level = 3)
        }
    }

    private fun genAddSub(seed: Long, rng: Random, allowNeg: Boolean, level: Int): GeneratedTask {
        val dens = listOf(2, 3, 4, 5, 6, 8, 9, 10, 12)
        var n1: Int
        var d1: Int
        var n2: Int
        var d2: Int
        var isPlus: Boolean
        var ans: Q
        var wrongAddNumDen: Q
        var wrongSign: Q
        while (true) {
            d1 = dens[rng.nextInt(dens.size)]
            d2 = dens[rng.nextInt(dens.size)]
            if (d1 == d2) continue
            n1 = rng.nextInt(1, d1 + 3)
            n2 = rng.nextInt(1, d2 + 3)
            val f1 = Q.of(n1, d1)
            val f2 = Q.of(n2, d2)
            if (f1.isInteger || f2.isInteger) continue
            isPlus = rng.nextBoolean()
            if (!isPlus && !allowNeg && f1 <= f2) continue
            ans = if (isPlus) f1 + f2 else f1 - f2
            if (ans.isZero) continue
            val a1 = f1.num.toInt()
            val b1 = f1.den.toInt()
            val a2 = f2.num.toInt()
            val b2 = f2.den.toInt()
            val wrongDen = if (isPlus) b1 + b2 else kotlin.math.abs(b1 - b2)
            if (wrongDen == 0) continue
            wrongAddNumDen = Q.of(if (isPlus) a1 + a2 else a1 - a2, wrongDen)
            wrongSign = if (isPlus) f1 - f2 else f2 - f1
            if (wrongAddNumDen != ans && wrongSign != ans && wrongAddNumDen != wrongSign) {
                n1 = a1; d1 = b1; n2 = a2; d2 = b2
                break
            }
        }
        val op = if (isPlus) "+" else MathFmt.MINUS
        val f1 = Q.of(n1, d1)
        val f2 = Q.of(n2, d2)
        val lcm = lcm(d1, d2)
        val m1 = lcm / d1
        val m2 = lcm / d2
        val numRes = if (isPlus) n1 * m1 + n2 * m2 else n1 * m1 - n2 * m2
        require(Q.of(numRes, lcm) == ans)

        val steps = listOf(
            "Общий знаменатель для $d1 и $d2 равен $lcm.",
            "Дополнительные множители: $m1 и $m2. Получаем ${n1 * m1}/$lcm $op ${n2 * m2}/$lcm.",
            "Выполняем действие с числителями: ${MathFmt.num(numRes)}/$lcm = ${ans.display()}.",
        )
        return GeneratedTask(
            genId = id,
            topicId = topicId,
            level = level,
            seed = seed,
            statement = "Вычислите:\n${f1.display()} $op ${f2.display()}",
            answer = Answer.Num(ans),
            inputHint = "Дробь через «/», например: 5/6",
            steps = steps,
            misconceptions = listOf(
                MisconceptionAnswer("add_num_den", Answer.Num(wrongAddNumDen)),
                MisconceptionAnswer("frac_sign_error", Answer.Num(wrongSign)),
            ),
        )
    }

    private fun genDiv(seed: Long, rng: Random, level: Int): GeneratedTask {
        var f1: Q
        var f2: Q
        var ans: Q
        var wrongNoFlip: Q
        var wrongFlipFirst: Q
        while (true) {
            val d1 = rng.nextInt(2, 10)
            val d2 = rng.nextInt(2, 10)
            val s1 = if (level == 3 && rng.nextBoolean()) -1 else 1
            val s2 = if (level == 3 && rng.nextBoolean()) -1 else 1
            val n1 = s1 * rng.nextInt(1, 10)
            val n2 = s2 * rng.nextInt(1, 10)
            f1 = Q.of(n1, d1)
            f2 = Q.of(n2, d2)
            if (f1.isInteger || f2.isInteger) continue
            ans = f1 / f2
            wrongNoFlip = f1 * f2
            wrongFlipFirst = f2 / f1
            if (wrongNoFlip != ans && wrongFlipFirst != ans && wrongNoFlip != wrongFlipFirst) break
        }
        require(f1 / f2 == ans)
        val inv2 = Q.ONE / f2
        val steps = listOf(
            "Деление на дробь заменяем умножением на обратную: ${f1.display()} · ${MathFmt.fracParen(inv2)}.",
            "Перемножаем числители и знаменатели и сокращаем: ${ans.display()}.",
        )
        return GeneratedTask(
            genId = id,
            topicId = topicId,
            level = level,
            seed = seed,
            statement = "Вычислите:\n${f1.display()} : ${MathFmt.fracParen(f2)}",
            answer = Answer.Num(ans),
            inputHint = "Дробь через «/» или целое число",
            steps = steps,
            misconceptions = listOf(
                MisconceptionAnswer("div_no_flip", Answer.Num(wrongNoFlip)),
                MisconceptionAnswer("divide_inverted", Answer.Num(wrongFlipFirst)),
            ),
        )
    }

    private fun gcd(a: Int, b: Int): Int = if (b == 0) kotlin.math.abs(a) else gcd(b, a % b)
    private fun lcm(a: Int, b: Int): Int = (a / gcd(a, b)) * b
}
