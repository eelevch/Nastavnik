package app.nastavnik.math.generators

import app.nastavnik.math.Answer
import app.nastavnik.math.GeneratedTask
import app.nastavnik.math.MisconceptionAnswer
import app.nastavnik.math.Q
import app.nastavnik.math.TaskGenerator
import kotlin.random.Random

/** Задачи на проценты: скидка/наценка, поиск исходной цены, последовательные изменения. */
class PercentGenerator : TaskGenerator {
    override val id: String = "percent"
    override val topicId: String = "percents"
    override val title: String = "Проценты"

    override fun generate(seed: Long, level: Int): GeneratedTask {
        val lvl = level.coerceIn(1, 3)
        val rng = Random(seed)
        return when (lvl) {
            1 -> genSingleChange(seed, rng)
            2 -> genFindBase(seed, rng)
            else -> genSuccessive(seed, rng)
        }
    }

    private fun genSingleChange(seed: Long, rng: Random): GeneratedTask {
        val percents = listOf(10, 15, 20, 25, 30, 40)
        val p = percents[rng.nextInt(percents.size)]
        val base = rng.nextInt(2, 20) * 100
        val increase = rng.nextBoolean()
        val delta = base * p / 100
        val result = if (increase) base + delta else base - delta
        val opposite = if (increase) base - delta else base + delta
        require(result != delta && result != opposite)

        val verb = if (increase) "повысилась" else "снизилась"
        val sign = if (increase) "+" else MathFmt.MINUS
        val steps = listOf(
            "Найдём $p% от $base: $base · $p / 100 = $delta.",
            "Так как цена $verb, получаем: $base $sign $delta = $result.",
        )
        return GeneratedTask(
            genId = id,
            topicId = topicId,
            level = 1,
            seed = seed,
            statement = "Товар стоил $base руб. Его цена $verb на $p%. Сколько рублей стал стоить товар?",
            answer = Answer.Num(Q.of(result)),
            inputHint = "Введите число (в рублях)",
            steps = steps,
            misconceptions = listOf(
                MisconceptionAnswer("percent_only_delta", Answer.Num(Q.of(delta))),
                MisconceptionAnswer("percent_wrong_direction", Answer.Num(Q.of(opposite))),
            ),
        )
    }

    private fun genFindBase(seed: Long, rng: Random): GeneratedTask {
        val options = listOf(10, 20, 25, 40)
        val p = options[rng.nextInt(options.size)]
        val increase = rng.nextBoolean()
        val orig = rng.nextInt(3, 16) * 100
        val after = if (increase) orig * (100 + p) / 100 else orig * (100 - p) / 100
        val wrongForward = if (increase) Q.of(after * (100 - p), 100) else Q.of(after * (100 + p), 100)
        val wrongDelta = Q.of(after * p, 100)
        require(Q.of(orig) != wrongForward && Q.of(orig) != wrongDelta)

        val pct = if (increase) 100 + p else 100 - p
        val verb = if (increase) "повышения" else "скидки"
        val steps = listOf(
            "После $verb на $p% новая цена составляет $pct% от исходной.",
            "Найдём 1%: $after / $pct = ${Q.of(after, pct).displayDecimalIfFinite()}.",
            "Исходная цена (100%): $after · 100 / $pct = $orig.",
        )
        return GeneratedTask(
            genId = id,
            topicId = topicId,
            level = 2,
            seed = seed,
            statement = "После $verb на $p% товар стал стоить $after руб. Сколько рублей он стоил изначально?",
            answer = Answer.Num(Q.of(orig)),
            inputHint = "Введите число (в рублях)",
            steps = steps,
            misconceptions = listOf(
                MisconceptionAnswer("percent_add", Answer.Num(wrongForward)),
                MisconceptionAnswer("percent_only_delta", Answer.Num(wrongDelta)),
            ),
        )
    }

    private fun genSuccessive(seed: Long, rng: Random): GeneratedTask {
        val ps = listOf(10, 20, 25, 30)
        val p1 = ps[rng.nextInt(ps.size)]
        val p2 = ps[rng.nextInt(ps.size)]
        val secondDown = rng.nextBoolean()
        val base = rng.nextInt(2, 11) * 400
        val after1 = base * (100 + p1) / 100
        val finalVal = if (secondDown) after1 * (100 - p2) / 100 else after1 * (100 + p2) / 100
        val wrongAdd = if (secondDown) base * (100 + p1 - p2) / 100 else base * (100 + p1 + p2) / 100
        val wrongOpposite = if (secondDown) after1 * (100 + p2) / 100 else after1 * (100 - p2) / 100
        require(finalVal != wrongAdd && finalVal != wrongOpposite)

        val verb2 = if (secondDown) "снизили" else "повысили ещё"
        val m2 = if (secondDown) 100 - p2 else 100 + p2
        val steps = listOf(
            "После первого повышения на $p1%: $base · ${100 + p1} / 100 = $after1 руб.",
            "Второе изменение применяется уже к $after1 руб.: $after1 · $m2 / 100 = $finalVal руб.",
        )
        return GeneratedTask(
            genId = id,
            topicId = topicId,
            level = 3,
            seed = seed,
            statement = "Цену товара ($base руб.) сначала повысили на $p1%, а затем $verb2 на $p2%. Какой стала итоговая цена?",
            answer = Answer.Num(Q.of(finalVal)),
            inputHint = "Введите число (в рублях)",
            steps = steps,
            misconceptions = listOf(
                MisconceptionAnswer("percent_add", Answer.Num(Q.of(wrongAdd))),
                MisconceptionAnswer("percent_wrong_direction", Answer.Num(Q.of(wrongOpposite))),
            ),
        )
    }
}
