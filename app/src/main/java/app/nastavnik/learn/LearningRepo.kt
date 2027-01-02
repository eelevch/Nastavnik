package app.nastavnik.learn

import app.nastavnik.NastavnikApp
import app.nastavnik.data.AttemptEntity
import app.nastavnik.data.MasteryEntity
import app.nastavnik.math.Misconception
import app.nastavnik.math.Misconceptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Calendar

/** Хранилище карты знаний, истории попыток и планировщика тренировок. */
class LearningRepo(private val host: NastavnikApp) {
    private val db get() = host.db

    suspend fun states(): Map<String, TopicState> = withContext(Dispatchers.IO) {
        db.mastery().all().associate { it.topicId to it.toModel() }
    }

    fun observeStates(): Flow<Map<String, TopicState>> =
        db.mastery().observeAll().map { list -> list.associate { it.topicId to it.toModel() } }

    suspend fun recordAttempt(
        topicId: String,
        genId: String,
        level: Int,
        seed: Long,
        correct: Boolean,
        misconception: String?,
        source: String,
        durationMs: Long = 0L,
        recheckAttemptId: Long? = null,
        weight: Double = 1.0,
        now: Long = System.currentTimeMillis(),
    ): TopicState = withContext(Dispatchers.IO) {
        val recheckAt = if (!correct && source != "mentor") {
            now + SessionPlanner.recheckDelayMs(0)
        } else {
            null
        }
        db.attempts().insert(
            AttemptEntity(
                topicId = topicId,
                genId = genId,
                level = level,
                seed = seed,
                correct = correct,
                misconception = misconception,
                source = source,
                at = now,
                durationMs = durationMs,
                recheckAt = recheckAt,
                recheckDone = false,
            ),
        )
        if (recheckAttemptId != null) {
            if (correct) {
                db.attempts().markRecheckDone(recheckAttemptId)
            } else {
                db.attempts().rescheduleRecheck(recheckAttemptId, now + SessionPlanner.recheckDelayMs(1))
            }
        }
        val current = db.mastery().get(topicId)?.toModel()
        val updated = Mastery.update(current, topicId, correct, now, weight = weight)
        db.mastery().upsert(updated.toEntity())
        updated
    }

    companion object {
        const val DEFAULT_SESSION_SIZE = 7
    }

    suspend fun planSession(
        now: Long = System.currentTimeMillis(),
        targetSize: Int = DEFAULT_SESSION_SIZE,
    ): List<PlannedItem> = withContext(Dispatchers.IO) {
        val grade = host.settings.learnerGrade()
        val allStates = db.mastery().all().associate { it.topicId to it.toModel() }
        val due = db.attempts().dueRechecks(now).map {
            DueRecheck(
                attemptId = it.id,
                topicId = it.topicId,
                genId = it.genId,
                level = it.level,
                seed = it.seed,
                dueAt = it.recheckAt ?: now,
            )
        }
        val basePlan = SessionPlanner.plan(
            grade = grade,
            states = allStates,
            dueRechecks = due,
            now = now,
            sessionSeed = now xor 0x5A17_9E37L,
            targetSize = targetSize,
        )
        val chapterTopic = host.programs.activeChapterPracticeTopic(grade)
        val genId = chapterTopic?.generators?.firstOrNull()
        if (chapterTopic == null || genId == null || basePlan.any { it.topicId == chapterTopic.id }) {
            basePlan
        } else {
            val lvl = Mastery.recommendedLevel(allStates[chapterTopic.id], now)
            val chapterItems = listOf(
                PlannedItem(genId, chapterTopic.id, lvl, ((now xor 0x1357_2468L) and Long.MAX_VALUE).coerceAtLeast(1L), PlanReason.NEW),
                PlannedItem(genId, chapterTopic.id, lvl, ((now xor 0x2468_1357L) and Long.MAX_VALUE).coerceAtLeast(1L), PlanReason.NEW),
            )
            val rechecks = basePlan.filter { it.reason == PlanReason.RECHECK }
            val rest = basePlan.filter { it.reason != PlanReason.RECHECK }
            (rechecks + chapterItems + rest).take(targetSize)
        }
    }

    suspend fun dueRecheckCount(now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        db.attempts().dueRechecks(now).size
    }

    suspend fun misconceptionStats(topicId: String): List<Pair<Misconception, Int>> = withContext(Dispatchers.IO) {
        db.attempts().misconceptionsForTopic(topicId)
            .mapNotNull { it.misconception }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .mapNotNull { (id, count) -> Misconceptions.get(id)?.let { it to count } }
    }

    /** Короткая сводка о программе, пробелах и частых ошибках ученика (до 6 строк) для системного промта ИИ. */
    suspend fun learnerContextLines(now: Long = System.currentTimeMillis()): List<String> = withContext(Dispatchers.IO) {
        val lines = ArrayList<String>(6)
        lines += host.programs.promptSummaryLines(host.settings.learnerGrade())
        val allStates = db.mastery().all().map { it.toModel() }
        val gaps = allStates
            .filter { Mastery.status(it, now) == TopicStatus.GAP }
            .sortedBy { Mastery.decayed(it, now) }
            .take(3)
            .mapNotNull { Curriculum.get(it.topicId)?.title }
        if (gaps.isNotEmpty()) {
            lines += "Слабые темы: ${gaps.joinToString(", ")}"
        }
        val recentMc = db.attempts().recentMisconceptions(20)
            .mapNotNull { it.misconception }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(3)
            .mapNotNull { (id, cnt) -> Misconceptions.get(id)?.let { "${it.title} ($cnt)" } }
        for (mc in recentMc) {
            if (lines.size < 6) lines += "Частая ошибка: $mc"
        }
        lines.take(6)
    }

    /**
     * Обновляет карту знаний по итогам ответа ИИ-наставника (вес 0.5).
     * Безопасный best-effort: неизвестная тема игнорируется.
     */
    suspend fun recordMentorEvidence(
        topicText: String,
        hadError: Boolean,
        solvedDone: Boolean,
        now: Long = System.currentTimeMillis(),
    ) = withContext(Dispatchers.IO) {
        val topic = TopicMatcher.match(topicText) ?: return@withContext
        val correct = when {
            hadError -> false
            solvedDone -> true
            else -> return@withContext
        }
        db.attempts().insert(
            AttemptEntity(
                topicId = topic.id,
                genId = topic.generators.firstOrNull().orEmpty(),
                level = 1,
                seed = 0L,
                correct = correct,
                misconception = null,
                source = "mentor",
                at = now,
                durationMs = 0L,
                recheckAt = null,
                recheckDone = true,
            ),
        )
        val current = db.mastery().get(topic.id)?.toModel()
        val updated = Mastery.update(current, topic.id, correct, now, weight = 0.5)
        db.mastery().upsert(updated.toEntity())
    }

    suspend fun applyDiagnostic(results: List<TopicState>) = withContext(Dispatchers.IO) {
        if (results.isEmpty()) return@withContext
        db.mastery().upsertAll(results.map { it.toEntity() })
    }

    /** Сколько разных календарных дней в текущем месяце ученик занимался (спокойная мотивация без страха потерять серию). */
    suspend fun activeDaysThisMonth(now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val monthStart = cal.timeInMillis
        val attempts = db.attempts().since(monthStart)
        val days = HashSet<Int>()
        val dayCal = Calendar.getInstance()
        for (a in attempts) {
            dayCal.timeInMillis = a.at
            days += dayCal.get(Calendar.DAY_OF_YEAR)
        }
        days.size
    }

    /** Сколько задач практики решено с начала сегодняшнего календарного дня (диагностика и чат не считаются). */
    suspend fun attemptsToday(now: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        db.attempts().since(cal.timeInMillis).count { it.source == "practice" }
    }

    /** Индексы дней текущей недели (0 = пн … 6 = вс), в которые были попытки. */
    suspend fun activeWeekdays(now: Long = System.currentTimeMillis()): Set<Int> = withContext(Dispatchers.IO) {
        val cal = Calendar.getInstance().apply {
            firstDayOfWeek = Calendar.MONDAY
            timeInMillis = now
            val dow = (get(Calendar.DAY_OF_WEEK) + 5) % 7
            add(Calendar.DAY_OF_MONTH, -dow)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val weekStart = cal.timeInMillis
        val attempts = db.attempts().since(weekStart)
        val out = HashSet<Int>()
        val dayCal = Calendar.getInstance()
        for (a in attempts) {
            dayCal.timeInMillis = a.at
            out += (dayCal.get(Calendar.DAY_OF_WEEK) + 5) % 7
        }
        out
    }

    /** Последняя распознанная ошибка мышления по каждой теме. */
    suspend fun lastMisconceptionByTopic(): Map<String, Misconception> = withContext(Dispatchers.IO) {
        val out = LinkedHashMap<String, Misconception>()
        for (a in db.attempts().recentMisconceptions(200)) {
            if (a.topicId in out) continue
            val id = a.misconception ?: continue
            val mc = Misconceptions.get(id) ?: continue
            out[a.topicId] = mc
        }
        out
    }

    /** Полный сброс локального прогресса карты знаний и истории попыток. */
    suspend fun resetProgress() = withContext(Dispatchers.IO) {
        db.attempts().deleteAll()
        db.mastery().deleteAll()
    }

    private fun MasteryEntity.toModel() = TopicState(topicId, p, attempts, correct, lastAt)
    private fun TopicState.toEntity() = MasteryEntity(topicId, p, attempts, correct, lastAt)
}
