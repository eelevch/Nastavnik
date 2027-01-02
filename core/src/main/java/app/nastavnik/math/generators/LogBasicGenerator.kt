package app.nastavnik.math.generators

import app.nastavnik.math.Answer
import app.nastavnik.math.GeneratedTask
import app.nastavnik.math.MisconceptionAnswer
import app.nastavnik.math.Q
import app.nastavnik.math.TaskGenerator
import kotlin.random.Random

/** Базовые логарифмы и свойства суммы/разности логарифмов с целыми ответами. */
class LogBasicGenerator : TaskGenerator {
    override val id: String = "log_basic"
    override val topicId: String = "logarithms"
    override val title: String = "Логарифмы и их свойства"

    override fun generate(seed: Long, level: Int): GeneratedTask {
        val lvl = level.coerceIn(1, 3)
        val rng = Random(seed)
        return when (lvl) {
            1 -> {
                val pairs = listOf(
                    2 to 3, 2 to 4, 2 to 5, 2 to 6,
                    3 to 2, 3 to 3, 3 to 4,
                    4 to 2, 4 to 3,
                    5 to 2, 5 to 3,
                    10 to 2, 10 to 3,
                )
                val (a, k) = pairs[rng.nextInt(pairs.size)]
                val arg = intPow(a, k)
                val wrongDiv = Q.of(arg, a)
                val wrongSub = Q.of(arg - a)
                require(Q.of(k) != wrongDiv && Q.of(k) != wrongSub)
                GeneratedTask(
                    genId = id,
                    topicId = topicId,
                    level = 1,
                    seed = seed,
                    statement = "Вычислите:\nlog${MathFmt.sub(a)}($arg)",
                    answer = Answer.Num(Q.of(k)),
                    inputHint = "Введите целое число",
                    steps = listOf(
                        "Логарифм log${MathFmt.sub(a)}($arg) — это показатель степени, в которую нужно возвести $a, чтобы получить $arg.",
                        "Заметим, что $a${MathFmt.sup(k)} = $arg, следовательно log${MathFmt.sub(a)}($arg) = $k.",
                    ),
                    misconceptions = listOf(
                        MisconceptionAnswer("log_div_instead_pow", Answer.Num(wrongDiv)),
                        MisconceptionAnswer("log_sum_split", Answer.Num(wrongSub)),
                    ),
                )
            }
            2 -> {
                // log_a(m) + log_a(n), где m * n = a^k, m и n сами не обязаны быть степенями a
                val bases = listOf(2, 3, 5, 6, 10)
                var a: Int
                var k: Int
                var m: Int
                var n: Int
                var wrongMulLogs: Q
                var wrongDiv: Q
                while (true) {
                    a = bases[rng.nextInt(bases.size)]
                    k = if (a <= 3) rng.nextInt(3, 6) else rng.nextInt(2, 4)
                    val prod = intPow(a, k)
                    val divs = (2 until prod).filter { prod % it == 0 && it != prod / it }
                    if (divs.isEmpty()) continue
                    m = divs[rng.nextInt(divs.size)]
                    n = prod / m
                    wrongMulLogs = Q.of(m + n, a)
                    wrongDiv = Q.of(prod, a)
                    if (Q.of(k) != wrongMulLogs && Q.of(k) != wrongDiv && wrongMulLogs != wrongDiv) break
                }
                val prod = m * n
                require(intPow(a, k) == prod)
                GeneratedTask(
                    genId = id,
                    topicId = topicId,
                    level = 2,
                    seed = seed,
                    statement = "Вычислите:\nlog${MathFmt.sub(a)}($m) + log${MathFmt.sub(a)}($n)",
                    answer = Answer.Num(Q.of(k)),
                    inputHint = "Введите число",
                    steps = listOf(
                        "Сумма логарифмов с одинаковым основанием равна логарифму произведения: log${MathFmt.sub(a)}($m · $n) = log${MathFmt.sub(a)}($prod).",
                        "Так как $a${MathFmt.sup(k)} = $prod, ответ равен $k.",
                    ),
                    misconceptions = listOf(
                        MisconceptionAnswer("log_sum_split", Answer.Num(wrongMulLogs)),
                        MisconceptionAnswer("log_div_instead_pow", Answer.Num(wrongDiv)),
                    ),
                )
            }
            else -> {
                // log_a(m) − log_a(n), где m / n = a^k
                val bases = listOf(2, 3, 4, 5)
                var a: Int
                var k: Int
                var n: Int
                var m: Int
                var wrongSubArgs: Q
                var wrongDiv: Q
                while (true) {
                    a = bases[rng.nextInt(bases.size)]
                    k = if (a == 2) rng.nextInt(3, 6) else rng.nextInt(2, 4)
                    n = rng.nextInt(2, 7)
                    val ratio = intPow(a, k)
                    m = ratio * n
                    wrongSubArgs = Q.of(m - n, a)
                    wrongDiv = Q.of(ratio, a)
                    if (Q.of(k) != wrongSubArgs && Q.of(k) != wrongDiv && wrongSubArgs != wrongDiv) break
                }
                val ratio = m / n
                require(m % n == 0 && intPow(a, k) == ratio)
                GeneratedTask(
                    genId = id,
                    topicId = topicId,
                    level = 3,
                    seed = seed,
                    statement = "Вычислите:\nlog${MathFmt.sub(a)}($m) − log${MathFmt.sub(a)}($n)",
                    answer = Answer.Num(Q.of(k)),
                    inputHint = "Введите число",
                    steps = listOf(
                        "Разность логарифмов с одинаковым основанием равна логарифму частного: log${MathFmt.sub(a)}($m / $n) = log${MathFmt.sub(a)}($ratio).",
                        "Так как $a${MathFmt.sup(k)} = $ratio, ответ равен $k.",
                    ),
                    misconceptions = listOf(
                        MisconceptionAnswer("log_sum_split", Answer.Num(wrongSubArgs)),
                        MisconceptionAnswer("log_div_instead_pow", Answer.Num(wrongDiv)),
                    ),
                )
            }
        }
    }

    private fun intPow(base: Int, exp: Int): Int {
        var r = 1
        repeat(exp) { r *= base }
        return r
    }
}
