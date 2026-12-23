package app.nastavnik.learn

import kotlin.random.Random

/** Один шаг адаптивной стартовой мини-проверки. */
data class DiagnosticItem(
    val topic: Topic,
    val genId: String,
    val level: Int,
    val seed: Long,
)

/**
 * Адаптивная мини-проверка знаний (до 8 задач) по темам выбранного класса.
 * Верный ответ: p = 0.75 и все предпосылки >= 0.70.
 * Неверный ответ: p = 0.25 и в очередь первой ставится ближайшая непроверенная предпосылка с генератором.
 */
class Diagnostic(
    grade: Int,
    seed: Long = 101L,
    private val maxQuestions: Int = 8,
) {
    private val rng = Random(seed)
    private val queue = ArrayDeque<Topic>()
    private val asked = HashSet<String>()
    private val estimates = LinkedHashMap<String, Double>()
    private val directAttempts = HashMap<String, Pair<Int, Int>>() // topicId -> (attempts, correct)
    private var askedCount = 0
    private var currentItem: DiagnosticItem? = null

    init {
        // Сортируем темы класса по глубине предпосылок (от среднего уровня к сложным, чтобы верный ответ закрывал базу)
        val pool = Curriculum.practiceTopicsForGrade(grade)
            .sortedByDescending { Curriculum.depth(it.id) }
        for (t in pool) queue += t
    }

    val isDone: Boolean
        get() = askedCount >= maxQuestions || (currentItem == null && nextCandidate() == null)

    fun progress(): Pair<Int, Int> = askedCount to maxQuestions

    fun next(): DiagnosticItem? {
        if (currentItem != null) return currentItem
        if (askedCount >= maxQuestions) return null
        val topic = pollNextCandidate() ?: return null
        val genId = topic.generators.firstOrNull() ?: return null
        val level = if (Curriculum.depth(topic.id) <= 2) 1 else 2
        val item = DiagnosticItem(
            topic = topic,
            genId = genId,
            level = level,
            seed = (rng.nextLong() and Long.MAX_VALUE).coerceAtLeast(1L),
        )
        currentItem = item
        return item
    }

    fun answer(correct: Boolean) {
        val item = currentItem ?: return
        currentItem = null
        asked += item.topic.id
        askedCount++

        val (prevA, prevC) = directAttempts[item.topic.id] ?: (0 to 0)
        directAttempts[item.topic.id] = (prevA + 1) to (prevC + if (correct) 1 else 0)

        if (correct) {
            estimates[item.topic.id] = maxOf(estimates[item.topic.id] ?: 0.0, 0.75)
            for (preId in Curriculum.allPrereqs(item.topic.id)) {
                estimates[preId] = maxOf(estimates[preId] ?: 0.0, 0.70)
                // Если предпосылка уже косвенно подтверждена, убираем её из основной очереди,
                // чтобы не тратить вопросы на очевидную базу
                queue.removeAll { it.id == preId }
            }
        } else {
            estimates[item.topic.id] = 0.25
            // Ставим ближайшую непроверенную предпосылку с генератором следующей в очереди
            val prereqToProbe = findNearestGeneratorPrereq(item.topic.id)
            if (prereqToProbe != null) {
                queue.removeAll { it.id == prereqToProbe.id }
                queue.addFirst(prereqToProbe)
            }
        }
    }

    fun resultStates(now: Long): List<TopicState> = estimates.entries.map { (id, p) ->
        val (att, cor) = directAttempts[id] ?: (1 to if (p >= 0.6) 1 else 0)
        TopicState(topicId = id, p = p, attempts = att, correct = cor, lastAt = now)
    }

    private fun nextCandidate(): Topic? = queue.firstOrNull { it.id !in asked }

    private fun pollNextCandidate(): Topic? {
        while (queue.isNotEmpty()) {
            val t = queue.removeFirst()
            if (t.id !in asked) return t
        }
        return null
    }

    private fun findNearestGeneratorPrereq(topicId: String): Topic? {
        val visited = HashSet<String>()
        val bfs = ArrayDeque<String>()
        visited += topicId
        bfs += topicId
        while (bfs.isNotEmpty()) {
            val cur = Curriculum.get(bfs.removeFirst()) ?: continue
            for (preId in cur.prereqs) {
                if (!visited.add(preId)) continue
                val t = Curriculum.get(preId) ?: continue
                if (t.generators.isNotEmpty() && t.id !in asked) return t
                bfs += preId
            }
        }
        return null
    }
}
