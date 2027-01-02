package app.nastavnik.math.generators

import app.nastavnik.math.Answer
import app.nastavnik.math.GeneratedTask
import app.nastavnik.math.MisconceptionAnswer
import app.nastavnik.math.Q
import app.nastavnik.math.TaskGenerator
import kotlin.random.Random

/** Производная многочлена в точке x₀ (3 уровня сложности: 2-я, 3-я, 4-я степень). */
class DerivativePolyGenerator : TaskGenerator {
    override val id: String = "deriv_poly"
    override val topicId: String = "derivatives"
    override val title: String = "Производная многочлена"

    override fun generate(seed: Long, level: Int): GeneratedTask {
        val lvl = level.coerceIn(1, 3)
        val rng = Random(seed)

        var terms: List<Pair<Int, Int>>
        var x0: Int
        var ans: Int
        var wrongNoExpFactor: Int
        var wrongConstNonZero: Int

        while (true) {
            x0 = rng.nextInt(-3, 4)
            if (x0 == 0) continue
            val c0 = rng.nextInt(-7, 8)
            if (c0 == 0) continue
            val c1 = rng.nextInt(-6, 7)
            val c2 = rng.nextInt(-5, 6)
            val c3 = if (lvl >= 2) rng.nextInt(-3, 4) else 0
            val c4 = if (lvl == 3) rng.nextInt(-2, 3) else 0
            if (lvl == 1 && c2 == 0) continue
            if (lvl == 2 && c3 == 0) continue
            if (lvl == 3 && c4 == 0) continue

            terms = listOf(c4 to 4, c3 to 3, c2 to 2, c1 to 1, c0 to 0).filter { it.first != 0 }
            ans = evalDeriv(terms, x0)
            // Ошибка 1: снизили степень на 1, но забыли вынести показатель множителем
            wrongNoExpFactor = terms.filter { it.second >= 1 }.sumOf { (c, d) -> c * intPow(x0, d - 1) }
            // Ошибка 2: константу не обнулили при дифференцировании
            wrongConstNonZero = ans + c0
            if (ans != wrongNoExpFactor && ans != wrongConstNonZero && wrongNoExpFactor != wrongConstNonZero) break
        }

        val derivTerms = terms.filter { it.second >= 1 }.map { (c, d) -> (c * d) to (d - 1) }
        require(evalPoly(derivTerms, x0) == ans)

        val fx = MathFmt.poly(terms)
        val dfx = MathFmt.poly(derivTerms)
        val steps = listOf(
            "Применяем правило (xⁿ)′ = n·xⁿ⁻¹ и (C)′ = 0 к каждому слагаемому.",
            "Получаем производную: f′(x) = $dfx.",
            "Подставляем x₀ = ${MathFmt.num(x0)}: f′(${MathFmt.num(x0)}) = ${MathFmt.num(ans)}.",
        )

        return GeneratedTask(
            genId = id,
            topicId = topicId,
            level = lvl,
            seed = seed,
            statement = "Найдите значение производной функции f(x) = $fx в точке x₀ = ${MathFmt.num(x0)}.",
            answer = Answer.Num(Q.of(ans)),
            inputHint = "Введите число",
            steps = steps,
            misconceptions = listOf(
                MisconceptionAnswer("no_exp_factor", Answer.Num(Q.of(wrongNoExpFactor))),
                MisconceptionAnswer("const_deriv_nonzero", Answer.Num(Q.of(wrongConstNonZero))),
            ),
        )
    }

    private fun intPow(base: Int, exp: Int): Int {
        var r = 1
        repeat(exp) { r *= base }
        return r
    }

    private fun evalPoly(terms: List<Pair<Int, Int>>, x: Int): Int =
        terms.sumOf { (c, d) -> c * intPow(x, d) }

    private fun evalDeriv(terms: List<Pair<Int, Int>>, x: Int): Int =
        terms.filter { it.second >= 1 }.sumOf { (c, d) -> c * d * intPow(x, d - 1) }
}
