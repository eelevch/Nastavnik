package app.nastavnik.learn

import kotlin.math.pow

/** Состояние освоения одной темы учеником. */
data class TopicState(
    val topicId: String,
    val p: Double,
    val attempts: Int,
    val correct: Int,
    val lastAt: Long,
)

enum class TopicStatus(val label: String) {
    NO_DATA("Не проверялось"),
    GAP("Пробел"),
    LEARNING("В процессе"),
    MASTERED("Освоено"),
}

/**
 * Упрощённая байесовская модель знаний (BKT-lite) с экспоненциальным забыванием.
 * Параметры: prior = 0.30, slip = 0.10, guess = 0.05 (ввод ответа вручную), learn = 0.15.
 */
object Mastery {
    const val PRIOR = 0.30
    const val SLIP = 0.10
    const val GUESS = 0.05
    const val LEARN = 0.15
    const val HALF_LIFE_DAYS = 30.0
    const val MIN_CORRECT_FOR_MASTERED = 3
    private const val DAY_MS = 24.0 * 3_600_000.0

    fun initial(topicId: String): TopicState =
        TopicState(topicId = topicId, p = PRIOR, attempts = 0, correct = 0, lastAt = 0L)

    /** Забывание: при отсутствии практики вероятность плавно стремится к prior (период полураспада 30 дней). */
    fun decayed(state: TopicState, now: Long): Double {
        if (state.attempts == 0 || state.lastAt <= 0L || now <= state.lastAt) {
            return state.p.coerceIn(0.01, 0.99)
        }
        val days = (now - state.lastAt) / DAY_MS
        val factor = 0.5.pow(days / HALF_LIFE_DAYS)
        return (PRIOR + (state.p - PRIOR) * factor).coerceIn(0.01, 0.99)
    }

    /**
     * Обновляет оценку знания темы по результату попытки.
     * [weight] масштабирует шаг (1.0 для практики, 0.5 для наблюдений наставника в чате).
     */
    fun update(state: TopicState?, topicId: String, correct: Boolean, now: Long, weight: Double = 1.0): TopicState {
        val base = state ?: initial(topicId)
        val pPrior = if (base.attempts > 0) decayed(base, now) else base.p.coerceIn(0.01, 0.99)
        val pPosterior = if (correct) {
            val num = pPrior * (1.0 - SLIP)
            val den = num + (1.0 - pPrior) * GUESS
            num / den
        } else {
            val num = pPrior * SLIP
            val den = num + (1.0 - pPrior) * (1.0 - GUESS)
            num / den
        }
        // Переход обучения после попытки (если решил верно — выше шанс закрепления)
        val learnRate = if (correct) LEARN else LEARN * 0.35
        val pFull = pPosterior + (1.0 - pPosterior) * learnRate
        val w = weight.coerceIn(0.0, 1.0)
        val pNext = (pPrior + (pFull - pPrior) * w).coerceIn(0.01, 0.99)

        return TopicState(
            topicId = topicId,
            p = pNext,
            attempts = base.attempts + 1,
            correct = base.correct + if (correct) 1 else 0,
            lastAt = now,
        )
    }

    fun status(state: TopicState?, now: Long): TopicStatus {
        if (state == null || state.attempts == 0) return TopicStatus.NO_DATA
        val p = decayed(state, now)
        return when {
            p < 0.40 -> TopicStatus.GAP
            p < 0.80 -> TopicStatus.LEARNING
            state.correct >= MIN_CORRECT_FOR_MASTERED -> TopicStatus.MASTERED
            else -> TopicStatus.LEARNING
        }
    }

    /** Уровень сложности задачи (1..3) на основе текущей оценки знания темы. */
    fun recommendedLevel(state: TopicState?, now: Long): Int {
        if (state == null || state.attempts == 0) return 1
        val p = decayed(state, now)
        return when {
            p < 0.40 -> 1
            p < 0.75 -> 2
            else -> 3
        }
    }
}

/**
 * Поиск корневых пробелов в предпосылках темы (глубина до 3, ближайшие первыми).
 * Используется для объяснения «Чтобы понять X, сначала закрепи Y».
 */
object GapTracer {
    const val BLOCKER_THRESHOLD = 0.60
    const val MAX_DEPTH = 3

    fun blockers(topicId: String, states: Map<String, TopicState>, now: Long): List<Topic> {
        val result = ArrayList<Topic>()
        val visited = HashSet<String>()
        val queue = ArrayDeque<Pair<String, Int>>()
        visited += topicId
        queue += topicId to 0

        while (queue.isNotEmpty()) {
            val (curId, depth) = queue.removeFirst()
            if (depth >= MAX_DEPTH) continue
            val cur = Curriculum.get(curId) ?: continue
            for (preId in cur.prereqs) {
                if (!visited.add(preId)) continue
                val preTopic = Curriculum.get(preId) ?: continue
                val st = states[preId]
                if (st != null && Mastery.decayed(st, now) < BLOCKER_THRESHOLD) {
                    result += preTopic
                }
                queue += preId to (depth + 1)
            }
        }
        return result
    }
}
