package app.nastavnik.math.generators

import app.nastavnik.math.Answer
import app.nastavnik.math.GeneratedTask
import app.nastavnik.math.MisconceptionAnswer
import app.nastavnik.math.Q
import app.nastavnik.math.TaskGenerator
import kotlin.random.Random

/** Арифметическая прогрессия: n-й член и сумма первых n членов. */
class ArithmeticProgressionGenerator : TaskGenerator {
    override val id: String = "arith_prog"
    override val topicId: String = "arithmetic_progression"
    override val title: String = "Арифметическая прогрессия"

    override fun generate(seed: Long, level: Int): GeneratedTask {
        val lvl = level.coerceIn(1, 3)
        val rng = Random(seed)
        return when (lvl) {
            1 -> {
                val a1 = rng.nextInt(-8, 13)
                val d = rng.nextInt(2, 9) * if (rng.nextBoolean()) 1 else -1
                val n = rng.nextInt(5, 13)
                val an = a1 + (n - 1) * d
                val wrongN = a1 + n * d
                val wrongSign = a1 - (n - 1) * d
                require(an != wrongN && an != wrongSign)
                GeneratedTask(
                    genId = id,
                    topicId = topicId,
                    level = 1,
                    seed = seed,
                    statement = "В арифметической прогрессии a₁ = ${MathFmt.num(a1)}, разность d = ${MathFmt.num(d)}. Найдите a${MathFmt.sub(n)}.",
                    answer = Answer.Num(Q.of(an)),
                    inputHint = "Введите число",
                    steps = listOf(
                        "Формула n-го члена: aₙ = a₁ + (n − 1)·d.",
                        "Подставим n = $n: a${MathFmt.sub(n)} = ${MathFmt.num(a1)} + ${n - 1}·(${MathFmt.num(d)}) = ${MathFmt.num(an)}.",
                    ),
                    misconceptions = listOf(
                        MisconceptionAnswer("n_instead_n_minus_1", Answer.Num(Q.of(wrongN))),
                        MisconceptionAnswer("sign_transfer", Answer.Num(Q.of(wrongSign))),
                    ),
                )
            }
            2 -> {
                val a1 = rng.nextInt(-10, 12)
                val d = rng.nextInt(2, 8) * if (rng.nextBoolean()) 1 else -1
                val a2 = a1 + d
                val n = rng.nextInt(6, 15)
                val an = a1 + (n - 1) * d
                val wrongN = a1 + n * d
                val wrongSign = a1 - (n - 1) * d
                require(an != wrongN && an != wrongSign)
                GeneratedTask(
                    genId = id,
                    topicId = topicId,
                    level = 2,
                    seed = seed,
                    statement = "Дана арифметическая прогрессия: ${MathFmt.num(a1)}; ${MathFmt.num(a2)}; ${MathFmt.num(a1 + 2 * d)}; … Найдите её $n-й член.",
                    answer = Answer.Num(Q.of(an)),
                    inputHint = "Введите число",
                    steps = listOf(
                        "Найдём разность: d = a₂ − a₁ = ${MathFmt.num(a2)} − (${MathFmt.num(a1)}) = ${MathFmt.num(d)}.",
                        "Используем формулу aₙ = a₁ + (n − 1)·d: a${MathFmt.sub(n)} = ${MathFmt.num(a1)} + ${n - 1}·(${MathFmt.num(d)}) = ${MathFmt.num(an)}.",
                    ),
                    misconceptions = listOf(
                        MisconceptionAnswer("n_instead_n_minus_1", Answer.Num(Q.of(wrongN))),
                        MisconceptionAnswer("sign_transfer", Answer.Num(Q.of(wrongSign))),
                    ),
                )
            }
            else -> {
                var a1: Int
                var d: Int
                var n: Int
                var sum: Int
                var wrongNoHalf: Int
                var wrongNInSum: Int
                while (true) {
                    a1 = rng.nextInt(-6, 10)
                    d = rng.nextInt(2, 7) * if (rng.nextBoolean()) 1 else -1
                    n = rng.nextInt(3, 8) * 2 // чётное n, чтобы сумма всегда была целой
                    val an = a1 + (n - 1) * d
                    sum = (a1 + an) * n / 2
                    if (sum == 0) continue
                    wrongNoHalf = (a1 + an) * n
                    val wrongAn = a1 + n * d
                    wrongNInSum = (a1 + wrongAn) * n / 2
                    if (sum != wrongNoHalf && sum != wrongNInSum && wrongNoHalf != wrongNInSum) break
                }
                val an = a1 + (n - 1) * d
                require((a1 + an) * n / 2 == sum)
                GeneratedTask(
                    genId = id,
                    topicId = topicId,
                    level = 3,
                    seed = seed,
                    statement = "В арифметической прогрессии a₁ = ${MathFmt.num(a1)}, разность d = ${MathFmt.num(d)}. Найдите сумму первых $n членов S${MathFmt.sub(n)}.",
                    answer = Answer.Num(Q.of(sum)),
                    inputHint = "Введите число",
                    steps = listOf(
                        "Найдём a${MathFmt.sub(n)} = ${MathFmt.num(a1)} + ${n - 1}·(${MathFmt.num(d)}) = ${MathFmt.num(an)}.",
                        "Сумма первых $n членов: S${MathFmt.sub(n)} = (a₁ + a${MathFmt.sub(n)}) · $n / 2 = (${MathFmt.num(a1)} + (${MathFmt.num(an)})) · ${n / 2} = ${MathFmt.num(sum)}.",
                    ),
                    misconceptions = listOf(
                        MisconceptionAnswer("sum_forgot_half", Answer.Num(Q.of(wrongNoHalf))),
                        MisconceptionAnswer("n_instead_n_minus_1", Answer.Num(Q.of(wrongNInSum))),
                    ),
                )
            }
        }
    }
}
