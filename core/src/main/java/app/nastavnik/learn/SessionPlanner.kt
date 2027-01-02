package app.nastavnik.learn

import kotlin.random.Random

enum class PlanReason(val label: String) {
    RECHECK("Повтор ошибки"),
    WEAK("Слабая тема"),
    STRETCH("Новый шаг"),
    NEW("Закрепление"),
}

/** Ожидающая повторной проверки ошибка из прошлых попыток. */
data class DueRecheck(
    val attemptId: Long,
    val topicId: String,
    val genId: String,
    val level: Int,
    val seed: Long,
    val dueAt: Long,
)

/** Запланированный элемент тренировки дня. */
data class PlannedItem(
    val genId: String,
    val topicId: String,
    val level: Int,
    val seed: Long,
    val reason: PlanReason,
    val recheckAttemptId: Long? = null,
)

/**
 * Планировщик «Тренировки дня» (~7 задач):
 * - до 2 просроченных повторений прошлых ошибок (+1 / +3 / +7 дней);
 * - 3–4 задачи по самой слабой теме без открытых блокеров (или по её блокеру);
 * - 1 задача «на вырост» из следующей темы с освоенными предпосылками.
 */
object SessionPlanner {
    private const val DAY_MS = 24 * 3_600_000L
    val RECHECK_DAYS = listOf(1, 3, 7)

    fun recheckDelayMs(step: Int): Long {
        val days = RECHECK_DAYS[step.coerceIn(0, RECHECK_DAYS.lastIndex)]
        return days * DAY_MS
    }

    /** Лесенка сложности внутри сессии: 2 верных подряд → сложнее, ошибка → проще. */
    fun nextLevel(currentLevel: Int, correct: Boolean, consecutiveCorrect: Int): Int = when {
        !correct -> (currentLevel - 1).coerceAtLeast(1)
        consecutiveCorrect >= 2 -> (currentLevel + 1).coerceAtMost(3)
        else -> currentLevel.coerceIn(1, 3)
    }

    fun plan(
        grade: Int,
        states: Map<String, TopicState>,
        dueRechecks: List<DueRecheck>,
        now: Long,
        sessionSeed: Long,
        targetSize: Int = 7,
    ): List<PlannedItem> {
        val rng = Random(sessionSeed)
        val items = ArrayList<PlannedItem>(targetSize)
        val pool = Curriculum.practiceTopicsForGrade(grade)
        if (pool.isEmpty()) return emptyList()

        // 1. До 2 повторений прошлых ошибок (старые — первыми)
        val pickedRechecks = dueRechecks
            .filter { it.dueAt <= now }
            .sortedBy { it.dueAt }
            .take(2)
        for (rc in pickedRechecks) {
            // Новый сид, но тот же генератор и уровень, чтобы проверялся метод, а не память числа
            val newSeed = (rng.nextLong() and Long.MAX_VALUE).coerceAtLeast(1L)
            items += PlannedItem(
                genId = rc.genId,
                topicId = rc.topicId,
                level = rc.level.coerceIn(1, 3),
                seed = newSeed,
                reason = PlanReason.RECHECK,
                recheckAttemptId = rc.attemptId,
            )
        }

        // 2. Слабая тема из диапазона класса (если есть блокер с генератором — берём блокер)
        val weakTarget = pickWeakTopic(pool, states, now)
        val weakCount = minOf(4, (targetSize - items.size - 1).coerceAtLeast(1))
        if (weakTarget != null) {
            val baseLevel = Mastery.recommendedLevel(states[weakTarget.id], now)
            val genId = weakTarget.generators.first()
            repeat(weakCount) { idx ->
                val seed = (rng.nextLong() and Long.MAX_VALUE).coerceAtLeast(1L)
                val reason = if (states[weakTarget.id]?.attempts ?: 0 == 0) PlanReason.NEW else PlanReason.WEAK
                val lvl = (baseLevel + if (idx == weakCount - 1 && baseLevel < 3) 1 else 0).coerceIn(1, 3)
                items += PlannedItem(genId = genId, topicId = weakTarget.id, level = lvl, seed = seed, reason = reason)
            }
        }

        // 3. Задача «на вырост» (stretch): тема, чьи предпосылки освоены или не имеют пробелов
        val stretchTopic = pickStretchTopic(pool, states, now, excludeId = weakTarget?.id)
        if (stretchTopic != null && items.size < targetSize) {
            val baseLevel = Mastery.recommendedLevel(states[stretchTopic.id], now)
            items += PlannedItem(
                genId = stretchTopic.generators.first(),
                topicId = stretchTopic.id,
                level = baseLevel,
                seed = (rng.nextLong() and Long.MAX_VALUE).coerceAtLeast(1L),
                reason = PlanReason.STRETCH,
            )
        }

        // 4. Добираем до targetSize из остальных тем пула, перемешивая
        val others = pool.filter { it.id != weakTarget?.id && it.id != stretchTopic?.id }
            .ifEmpty { pool }
            .shuffled(rng)
        var idx = 0
        while (items.size < targetSize) {
            val t = others[idx % others.size]
            idx++
            items += PlannedItem(
                genId = t.generators.first(),
                topicId = t.id,
                level = Mastery.recommendedLevel(states[t.id], now),
                seed = (rng.nextLong() and Long.MAX_VALUE).coerceAtLeast(1L),
                reason = PlanReason.NEW,
            )
        }

        return items.take(targetSize)
    }

    private fun pickWeakTopic(pool: List<Topic>, states: Map<String, TopicState>, now: Long): Topic? {
        val sorted = pool.sortedWith(
            compareBy<Topic> {
                val st = states[it.id]
                if (st == null || st.attempts == 0) Mastery.PRIOR + 0.05 else Mastery.decayed(st, now)
            }.thenBy { Curriculum.depth(it.id) },
        )
        val candidate = sorted.firstOrNull() ?: return null
        val blockerWithGen = GapTracer.blockers(candidate.id, states, now)
            .firstOrNull { it.generators.isNotEmpty() }
        return blockerWithGen ?: candidate
    }

    private fun pickStretchTopic(
        pool: List<Topic>,
        states: Map<String, TopicState>,
        now: Long,
        excludeId: String?,
    ): Topic? {
        val candidates = pool.filter { it.id != excludeId }
        // Сначала темы с освоенными предпосылками, которые ещё не освоены сами
        val ready = candidates.filter { t ->
            val st = states[t.id]
            val notMastered = st == null || Mastery.status(st, now) != TopicStatus.MASTERED
            val prereqsOk = t.prereqs.all { preId ->
                val pst = states[preId]
                pst == null || Mastery.decayed(pst, now) >= 0.65
            }
            notMastered && prereqsOk
        }
        return (ready.maxByOrNull { Curriculum.depth(it.id) }) ?: candidates.firstOrNull()
    }
}
