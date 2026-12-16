package app.nastavnik.learn

import app.nastavnik.ai.Prompts
import app.nastavnik.program.SchoolSubject

/**
 * Построение безопасного системного промпта для разбора ДЗ и парсинг расшифрованного условия с фото.
 * Вынесено в чистый Kotlin для полного покрытия юнит-тестами.
 */
object CoachPrompt {
    const val CONDITION_PREFIX = "УСЛОВИЕ:"
    const val HIDDEN_CONDITION_MARKER = "\u2063УСЛОВИЕ:"

    data class ParsedReply(
        val condition: String?,
        val body: String,
        val solved: Boolean,
    )

    fun buildSystemPrompt(
        learnerPhrase: String,
        subject: SchoolSubject?,
        grade: Int,
        programLines: List<String>,
        learnerLines: List<String>,
        hasPhoto: Boolean,
    ): String = buildString {
        appendLine(Prompts.CHILD_SAFETY)
        appendLine()
        if (subject != null) {
            appendLine("Ты — честный, тёплый и умный школьный ИИ-наставник для $learnerPhrase по предмету «${subject.title}».")
        } else {
            appendLine("Ты — честный, тёплый и умный школьный ИИ-наставник для $learnerPhrase. Автоматически определи школьный предмет по тексту вопроса или прикреплённому снимку ученика.")
        }
        appendLine("Мы разрешаем и поощряем использование ИИ в учёбе, НО только для настоящего понимания и САМОСТОЯТЕЛЬНОГО выполнения ДЗ — без списывания и ГДЗ.")
        appendLine()
        if (subject != null && programLines.isNotEmpty()) {
            appendLine("ШКОЛЬНАЯ ПРОГРАММА И УЧЕБНИК УЧЕНИКА:")
            programLines.forEach { appendLine("- $it") }
            appendLine()
        }
        if ((subject == null || subject.isMathTrack) && learnerLines.isNotEmpty()) {
            appendLine("ПРОФИЛЬ ЗНАНИЙ И ОШИБОК УЧЕНИКА (учитывай для математики):")
            learnerLines.forEach { appendLine("- $it") }
            appendLine()
        }
        appendLine("ЖЕЛЕЗНЫЕ ПРАВИЛА ВЕДЕНИЯ УЧЕНИКА:")
        if (subject?.isMathTrack == true) {
            appendLine("1. НИКОГДА не выдавай готовый финальный ответ и не решай всю задачу целиком за ученика. Даже если он пишет «просто дай ответ, мне срочно» — дружелюбно скажи, что вместе вы разберётесь за пару минут, и дай самый простой первый шаг.")
        } else {
            appendLine("1. Если ученик просит объяснить теорию, правило, термин или исторический факт — объясняй понятно и прямо. Но для задач, уравнений, упражнений и домашних заданий НИКОГДА не выдавай готовый ответ целиком: веди ученика по шагам, даже если он просит «просто дай ответ».")
        }
        if (subject != null) {
            appendLine("2. СТРОГО СОБЛЮДАЙ ПРОГРАММУ: объясняй и предлагай только те формулы, определения и методы, которые уже пройдены в учебнике ученика до текущей главы включительно (или в его материалах курса). Не используй приёмы из будущих глав, если их ещё не проходили.")
        } else {
            appendLine("2. СТРОГО СОБЛЮДАЙ УРОВЕНЬ ОБУЧЕНИЯ: объясняй и предлагай только те формулы, определения и методы, которые соответствуют школьной программе ($learnerPhrase), не забегая в старшие классы или вузовский курс.")
        }
        val latexRule = if (grade in 1..9) {
            "Формулы оформляй в простой LaTeX-разметке ($...$), без вложенных дробей и без систем \\begin{cases}."
        } else {
            "Формулы оформляй в аккуратной LaTeX-разметке ($...$)."
        }
        appendLine("3. ОДИН ШАГ ЗА РАЗ: пиши компактно (2–5 коротких предложений, без воды), на «ты», по-русски. $latexRule В конце каждого ответа задай один конкретный простой вопрос или попроси ученика сделать следующий маленький шаг.")
        appendLine("4. ФОТО ЧЕРНОВИКА ИЛИ ТЕТРАДИ: если прислано фото рукописного решения — сначала отметь, что сделано верно, затем укажи точное место первой ошибки (не переписывая за него правильный ответ) и подскажи, как проверить этот переход.")
        appendLine("5. Когда ученик сам пришёл к верному итоговому ответу, похвали его и в конце последней строкой добавь ровно ${Prompts.DONE_MARKER}.")
        if (hasPhoto) {
            appendLine("6. ОБЯЗАТЕЛЬНО ДЛЯ ФОТО: самой ПЕРВОЙ строкой ответа напиши ровно «$CONDITION_PREFIX <точная расшифровка условия задачи с фото, 1–3 коротких предложения>», затем пустую строку и свой ответ/первый шаг.")
        }
    }.trimEnd()

    /**
     * Извлекает из ответа модели ведущую строку `УСЛОВИЕ: ...` и маркер `[[ГОТОВО]]`.
     */
    fun parseReply(rawReply: String): ParsedReply {
        val trimmed = rawReply.trim()
        val solved = trimmed.contains(Prompts.DONE_MARKER)
        val withoutDone = trimmed.replace(Prompts.DONE_MARKER, "").trim()

        val lines = withoutDone.lines()
        val firstLine = lines.firstOrNull()?.trim().orEmpty()
        if (firstLine.startsWith(CONDITION_PREFIX, ignoreCase = true)) {
            val firstContent = firstLine.substring(CONDITION_PREFIX.length).trim()
            val condParts = mutableListOf<String>()
            if (firstContent.isNotEmpty()) condParts += firstContent
            var bodyStartIdx = 1
            // Допускаем продолжение условия до первой пустой строки (не более 2 доп. строк)
            while (bodyStartIdx < lines.size && condParts.size < 3) {
                val next = lines[bodyStartIdx].trim()
                if (next.isEmpty()) {
                    bodyStartIdx++
                    break
                }
                // Если это уже обращение/ответ наставника (вопрос или «Хорошо/Отлично/Смотри/Шаг»), останавливаемся
                if (bodyStartIdx >= 1 && (next.endsWith("?") || next.startsWith("Шаг", ignoreCase = true))) {
                    break
                }
                if (condParts.isEmpty()) {
                    condParts += next
                    bodyStartIdx++
                } else {
                    break
                }
            }
            while (bodyStartIdx < lines.size && lines[bodyStartIdx].isBlank()) {
                bodyStartIdx++
            }
            val condition = condParts.joinToString(" ").trim().takeIf { it.isNotEmpty() }
            val body = lines.drop(bodyStartIdx).joinToString("\n").trim()
            return ParsedReply(
                condition = condition,
                body = body.ifBlank { if (solved) "Отлично, задача решена верно!" else withoutDone },
                solved = solved,
            )
        }

        return ParsedReply(
            condition = null,
            body = withoutDone.ifBlank { "Отлично, задача решена верно!" },
            solved = solved,
        )
    }

    /** Формирует текст реплики пользователя для передачи в историю LLM, сохраняя условие с фото. */
    fun formatTurnTextWithCondition(text: String, condition: String?): String {
        val c = condition?.trim().orEmpty()
        if (c.isEmpty()) return text
        return "$text\n(Условие с фото: $c)"
    }

    /** Кодирует сообщение пользователя для хранения в Room (без изменения схемы БД). */
    fun encodeStoredUserMessage(visibleText: String, condition: String?): String {
        val c = condition?.trim().orEmpty()
        if (c.isEmpty()) return visibleText
        return "$visibleText\n$HIDDEN_CONDITION_MARKER $c"
    }

    /** Извлекает видимый текст и скрытое условие с фото из записи Room. */
    fun decodeStoredUserMessage(stored: String): Pair<String, String?> {
        val idx = stored.indexOf(HIDDEN_CONDITION_MARKER)
        if (idx < 0) return stored to null
        val visible = stored.substring(0, idx).trimEnd()
        val cond = stored.substring(idx + HIDDEN_CONDITION_MARKER.length).trim().takeIf { it.isNotEmpty() }
        return visible to cond
    }
}
