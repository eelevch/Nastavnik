package app.nastavnik.learn

/**
 * Сопоставляет свободную строку темы от нейросети (например «@@ тема Экстремумы функции»
 * или «Решение квадратного уравнения») с узлом графа [Curriculum].
 */
object TopicMatcher {
    private val NON_WORD = Regex("""[^a-zа-я0-9]+""")

    fun match(rawTopic: String): Topic? {
        val norm = normalize(rawTopic)
        if (norm.isBlank()) return null
        val words = norm.split(' ').filter { it.length >= 2 }
        if (words.isEmpty()) return null

        var bestTopic: Topic? = null
        var bestScore = 0
        var bestDepth = -1
        val headWord = words.first()

        for (topic in Curriculum.topics) {
            var score = 0
            val titleNorm = normalize(topic.title)
            if (norm == titleNorm) score += 20
            else if (norm.contains(titleNorm) || titleNorm.contains(norm)) {
                if (norm.length >= 5) score += 10
            }

            for (kw in topic.keywords) {
                val kwNorm = normalize(kw)
                if (kwNorm.isBlank()) continue
                if (norm.contains(kwNorm)) {
                    score += if (kwNorm.contains(' ')) 10 else 5
                    if (stemMatch(headWord, kwNorm.substringBefore(' '))) score += 2
                } else {
                    val kwWords = kwNorm.split(' ').filter { it.length >= 3 }
                    if (kwWords.isNotEmpty() && kwWords.all { kwWord -> words.any { stemMatch(it, kwWord) } }) {
                        score += if (kwWords.size > 1) 8 else 4
                        if (stemMatch(headWord, kwWords.first())) score += 2
                    }
                }
            }

            // Дополнительное совпадение по словам названия темы (стемминг по префиксу >= 5)
            val titleWords = titleNorm.split(' ').filter { it.length >= 5 }
            for (tw in titleWords) {
                if (words.any { stemMatch(it, tw) }) score += 2
            }

            val depth = Curriculum.depth(topic.id)
            if (score > bestScore || (score == bestScore && score >= 4 && depth > bestDepth)) {
                bestScore = score
                bestDepth = depth
                bestTopic = topic
            }
        }
        return if (bestScore >= 4) bestTopic else null
    }

    internal fun normalize(s: String): String =
        s.lowercase()
            .replace('ё', 'е')
            .replace("@@ тема", "")
            .replace(NON_WORD, " ")
            .trim()

    private fun stemMatch(a: String, b: String): Boolean {
        if (a == b) return true
        val minLen = minOf(a.length, b.length)
        if (minLen < 5) return false
        val prefixLen = minOf(minLen, 5)
        return a.startsWith(b.substring(0, prefixLen))
    }
}
