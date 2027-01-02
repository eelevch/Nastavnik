package app.nastavnik.math.generators

import app.nastavnik.math.Answer
import app.nastavnik.math.GeneratedTask
import app.nastavnik.math.MisconceptionAnswer
import app.nastavnik.math.Q
import app.nastavnik.math.TaskGenerator
import kotlin.random.Random

/** Свойства степеней: найти показатель степени x (3 уровня сложности). */
class PowersGenerator : TaskGenerator {
    override val id: String = "powers"
    override val topicId: String = "powers"
    override val title: String = "Свойства степеней"

    override fun generate(seed: Long, level: Int): GeneratedTask {
        val lvl = level.coerceIn(1, 3)
        val rng = Random(seed)
        val bases = listOf(2, 3, 5, 7, 10)
        val base = bases[rng.nextInt(bases.size)]

        return when (lvl) {
            1 -> {
                var m: Int
                var n: Int
                while (true) {
                    m = rng.nextInt(2, 9)
                    n = rng.nextInt(2, 9)
                    if (m + n != m * n && m - n != m + n) break
                }
                val ans = m + n
                require(ans == m + n)
                GeneratedTask(
                    genId = id,
                    topicId = topicId,
                    level = 1,
                    seed = seed,
                    statement = "Представьте в виде степени с основанием $base и укажите показатель x:\n$base${MathFmt.sup(m)} · $base${MathFmt.sup(n)} = ${base}ˣ",
                    answer = Answer.Num(Q.of(ans)),
                    inputHint = "Введите показатель x",
                    steps = listOf(
                        "При умножении степеней с одинаковым основанием показатели складываются: aᵐ · aⁿ = aᵐ⁺ⁿ.",
                        "x = $m + $n = $ans.",
                    ),
                    misconceptions = listOf(
                        MisconceptionAnswer("exp_mul_instead_add", Answer.Num(Q.of(m * n))),
                        MisconceptionAnswer("exp_div_add", Answer.Num(Q.of(m - n))),
                    ),
                )
            }
            2 -> {
                var m: Int
                var n: Int
                var k: Int
                while (true) {
                    m = rng.nextInt(2, 6)
                    n = rng.nextInt(2, 5)
                    k = rng.nextInt(1, m * n)
                    val ans = m * n - k
                    val wrongAddPow = m + n - k
                    val wrongDivAdd = m * n + k
                    if (ans != wrongAddPow && ans != wrongDivAdd && wrongAddPow != wrongDivAdd) break
                }
                val ans = m * n - k
                GeneratedTask(
                    genId = id,
                    topicId = topicId,
                    level = 2,
                    seed = seed,
                    statement = "Найдите показатель степени x:\n($base${MathFmt.sup(m)})${MathFmt.sup(n)} : $base${MathFmt.sup(k)} = ${base}ˣ",
                    answer = Answer.Num(Q.of(ans)),
                    inputHint = "Введите показатель x",
                    steps = listOf(
                        "При возведении степени в степень показатели перемножаются: ($base${MathFmt.sup(m)})${MathFmt.sup(n)} = $base${MathFmt.sup(m * n)}.",
                        "При делении степеней показатели вычитаются: x = ${m * n} − $k = $ans.",
                    ),
                    misconceptions = listOf(
                        MisconceptionAnswer("exp_add_instead_mul", Answer.Num(Q.of(m + n - k))),
                        MisconceptionAnswer("exp_div_add", Answer.Num(Q.of(m * n + k))),
                    ),
                )
            }
            else -> {
                var m: Int
                var n: Int
                var p: Int
                var q: Int
                while (true) {
                    m = rng.nextInt(2, 6)
                    n = rng.nextInt(2, 5)
                    p = rng.nextInt(-5, 7)
                    q = rng.nextInt(2, 9)
                    if (p == 0) continue
                    val ans = m * n + p - q
                    val wrongAddPow = (m + n) + p - q
                    val wrongMulAdd = (m * n) * p - q
                    val wrongDiv = m * n + p + q
                    if (ans != wrongAddPow && ans != wrongMulAdd && ans != wrongDiv) break
                }
                val ans = m * n + p - q
                GeneratedTask(
                    genId = id,
                    topicId = topicId,
                    level = 3,
                    seed = seed,
                    statement = "Найдите показатель степени x:\n(($base${MathFmt.sup(m)})${MathFmt.sup(n)} · $base${MathFmt.sup(p)}) / $base${MathFmt.sup(q)} = ${base}ˣ",
                    answer = Answer.Num(Q.of(ans)),
                    inputHint = "Введите показатель x (может быть отрицательным)",
                    steps = listOf(
                        "Сначала возведём степень в степень: ($base${MathFmt.sup(m)})${MathFmt.sup(n)} = $base${MathFmt.sup(m * n)}.",
                        "В числителе складываем показатели: ${m * n} + (${MathFmt.num(p)}) = ${MathFmt.num(m * n + p)}.",
                        "При делении вычитаем показатель знаменателя: x = ${MathFmt.num(m * n + p)} − $q = ${MathFmt.num(ans)}.",
                    ),
                    misconceptions = listOf(
                        MisconceptionAnswer("exp_add_instead_mul", Answer.Num(Q.of((m + n) + p - q))),
                        MisconceptionAnswer("exp_mul_instead_add", Answer.Num(Q.of((m * n) * p - q))),
                        MisconceptionAnswer("exp_div_add", Answer.Num(Q.of(m * n + p + q))),
                    ),
                )
            }
        }
    }
}
