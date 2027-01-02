package app.nastavnik.notes

import app.nastavnik.ink.InkPage
import app.nastavnik.ink.NotebookMeta
import app.nastavnik.ink.SavedChatCodec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/**
 * Чистая JVM-логика локального индекса страниц тетрадей, поиска по смыслу рукописи
 * и подбора контекста прошлых лекций предмета (Cross-Notebook Subject RAG).
 * Без Android-зависимостей — полностью покрыта юнит-тестами.
 */
object NotebookIndexLogic {

    data class IndexedPage(
        val notebookId: Long,
        val pageId: Long,
        val pageNumber: Int,
        val notebookTitle: String,
        val subject: String,
        val localSig: Long,
        val localText: String,
        val aiSig: Long,
        val aiSummary: String,
        val updatedAt: Long,
    )

    data class PageSearchHit(
        val notebookId: Long,
        val pageId: Long,
        val pageNumber: Int,
        val notebookTitle: String,
        val subject: String,
        val snippet: String,
        val score: Int,
        val hasAiSummary: Boolean,
    )

    @Serializable
    data class SavedPageSummary(
        val pageId: Long,
        val aiSig: Long,
        val aiSummary: String,
        val updatedAt: Long = 0L,
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    const val INDEX_SYSTEM_PROMPT =
        "Ты составляешь ультракороткий поисковый индекс рукописной страницы конспекта студента вуза. " +
            "Отвечай строго 1–3 короткими фразами на русском языке (140–250 символов), без вводных слов, без списков и без markdown. " +
            "Укажи тему, ключевые термины, определения, названия теорем и главные формулы простым текстом. " +
            "Если на странице нет содержательных записей — ответь ровно одним словом: ПУСТО."

    fun buildIndexPrompt(notebookTitle: String, subject: String, pageNumber: Int): String = buildString {
        append("Проиндексируй страницу №").append(pageNumber)
        if (notebookTitle.isNotBlank()) append(" конспекта «").append(notebookTitle.trim()).append("»")
        if (subject.isNotBlank()) append(" (предмет: ").append(subject.trim()).append(")")
        append(". Выпиши тему, термины, теоремы и основные формулы в 140–250 символов.")
    }

    /** Очистка ответа модели: убираем кавычки/markdown; «ПУСТО» превращаем в пустую строку. */
    fun cleanAiSummary(raw: String): String {
        val cleaned = raw
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace("**", "")
            .replace("__", "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('"', '«', '»', '\'')
        if (cleaned.isBlank()) return ""
        val norm = Search.normalize(cleaned)
        if (norm == "пусто" || norm.startsWith("пусто.") || norm == "страница пуста" || norm == "нет записей") {
            return ""
        }
        return cleaned.take(320)
    }

    /**
     * Детерминированный отпечаток визуального содержимого страницы (штрихи, подложка, вырезки).
     * Возвращает `0L`, если на странице нет ничего, что имеет смысл распознавать через Vision AI
     * (например, пустой лист или только напечатанный TextBox без рукописи).
     */
    fun handwritingSignature(page: InkPage): Long {
        val hasVisual = page.strokes.isNotEmpty() || page.background != null || page.snippets.isNotEmpty()
        if (!hasVisual) return 0L
        var h = FNV_OFFSET
        h = mixLong(h, page.id)
        h = mixInt(h, page.strokes.size)
        for (s in page.strokes) {
            h = mixInt(h, s.tool.ordinal)
            h = mixInt(h, s.size)
            if (s.size > 0) {
                h = mixInt(h, (s.x(0) * 2f).roundToInt())
                h = mixInt(h, (s.y(0) * 2f).roundToInt())
                val mid = s.size / 2
                h = mixInt(h, (s.x(mid) * 2f).roundToInt())
                h = mixInt(h, (s.y(mid) * 2f).roundToInt())
                val last = s.size - 1
                h = mixInt(h, (s.x(last) * 2f).roundToInt())
                h = mixInt(h, (s.y(last) * 2f).roundToInt())
            }
        }
        h = mixString(h, page.background.orEmpty())
        h = mixInt(h, page.snippets.size)
        for (sn in page.snippets) {
            h = mixLong(h, sn.id)
            h = mixString(h, sn.fileName)
            h = mixInt(h, sn.bookPage)
        }
        // Гарантируем ненулевую сигнатуру при наличии контента.
        return if (h == 0L) 1L else h
    }

    /** Бесплатный локальный слой текста для страницы: печатный текст, закладки, вырезки, задания и чат. */
    fun extractLocalText(
        meta: NotebookMeta,
        page: InkPage,
        pageIndex: Int,
        chatPlainText: String = "",
    ): String {
        val parts = ArrayList<String>()
        for (t in page.texts) {
            val clean = t.text.trim()
            if (clean.isNotEmpty()) parts += clean
        }
        for (bm in page.bookmarks) {
            val clean = bm.title.trim()
            if (clean.isNotEmpty()) parts += "Закладка: $clean"
        }
        for (sn in page.snippets) {
            val label = sn.badgeLabel()
            if (label.isNotEmpty()) parts += "Учебник: $label"
        }
        if (pageIndex == 0) {
            for (task in meta.tasks) {
                val clean = task.task.trim()
                if (clean.isNotEmpty()) parts += clean
            }
            val chat = chatPlainText.trim()
            if (chat.isNotEmpty()) parts += chat.take(1500)
        }
        return parts.joinToString("\n").take(4000)
    }

    /** Извлечение читаемого текста из `chat.json` тетради без служебных тегов `@@` и `[[...]]`. */
    fun extractReadableChatText(savedChatJson: String?): String {
        if (savedChatJson.isNullOrBlank()) return ""
        val msgs = SavedChatCodec.decode(savedChatJson)
        if (msgs.isEmpty()) return ""
        val out = ArrayList<String>()
        for (m in msgs) {
            if (m.isUser) {
                val q = stripMarkup(m.text)
                if (q.length >= 4 && !isGenericQuickLabel(q)) out += q
            } else {
                val ans = m.answer ?: continue
                if (ans.errorText != null) continue
                for (mk in ans.marks) {
                    val t = stripMarkup(mk.text)
                    if (t.isNotEmpty()) out += t
                    mk.detail?.let { d ->
                        val cd = stripMarkup(d)
                        if (cd.isNotEmpty()) out += cd
                    }
                }
            }
        }
        return out.joinToString("\n").take(2000)
    }

    fun localSignature(meta: NotebookMeta, pageNumber: Int, localText: String): Long {
        var h = FNV_OFFSET
        h = mixString(h, meta.title)
        h = mixString(h, meta.subject)
        h = mixInt(h, pageNumber)
        h = mixString(h, localText)
        return if (h == 0L) 1L else h
    }

    fun encodeSidecar(items: List<SavedPageSummary>): String =
        json.encodeToString(kotlinx.serialization.builtins.ListSerializer(SavedPageSummary.serializer()), items)

    fun decodeSidecar(raw: String?): List<SavedPageSummary> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(SavedPageSummary.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    /** Поиск по локальному + ИИ-индексу страниц всех тетрадей. */
    fun searchPages(entries: List<IndexedPage>, words: List<String>, limit: Int = 25): List<PageSearchHit> {
        if (words.isEmpty() || entries.isEmpty()) return emptyList()
        val out = ArrayList<PageSearchHit>()
        for (e in entries) {
            val content = buildString {
                if (e.aiSummary.isNotBlank()) append(e.aiSummary)
                if (e.localText.isNotBlank()) {
                    if (isNotEmpty()) append('\n')
                    append(e.localText)
                }
            }
            if (content.isBlank()) continue
            val header = buildString {
                append(e.notebookTitle)
                if (e.subject.isNotBlank()) append(' ').append(e.subject)
            }
            if (!Search.matches("$header\n$content", words)) continue
            val bodyHitText = when {
                e.aiSummary.isNotBlank() && Search.matches(e.aiSummary, words) -> e.aiSummary
                e.localText.isNotBlank() && Search.matches(e.localText, words) -> e.localText
                else -> content
            }
            val aiBonus = if (e.aiSummary.isNotBlank() && words.any { Search.normalize(e.aiSummary).contains(it) }) 6 else 0
            val score = Search.score(header, content, words) + aiBonus
            out += PageSearchHit(
                notebookId = e.notebookId,
                pageId = e.pageId,
                pageNumber = e.pageNumber,
                notebookTitle = e.notebookTitle,
                subject = e.subject,
                snippet = Search.snippet(bodyHitText, words, radius = 85),
                score = score,
                hasAiSummary = e.aiSummary.isNotBlank(),
            )
        }
        return out
            .sortedWith(compareByDescending<PageSearchHit> { it.score }.thenBy { it.pageNumber })
            .take(limit)
    }

    /**
     * Подбор до [limit] кратких текстовых выжимок (~200 токенов суммарно, без картинок)
     * из прошлых тетрадей того же предмета (или всех остальных тетрадей, если предмет не задан).
     */
    fun retrieveSubjectContext(
        query: String,
        currentNotebookId: Long,
        currentSubject: String,
        currentPageText: String,
        candidates: List<IndexedPage>,
        limit: Int = 3,
    ): List<String> {
        if (limit <= 0 || candidates.isEmpty()) return emptyList()
        val normSubj = Search.normalize(currentSubject.trim())
        val pool = candidates.filter { e ->
            e.notebookId != currentNotebookId && (e.aiSummary.isNotBlank() || e.localText.isNotBlank())
        }
        if (pool.isEmpty()) return emptyList()

        val scoped = if (normSubj.isNotBlank()) {
            pool.filter { subjectMatches(normSubj, Search.normalize(it.subject.trim()), Search.normalize(it.notebookTitle)) }
        } else {
            pool
        }
        if (scoped.isEmpty()) return emptyList()

        val tokens = contentTokens("$query\n$currentPageText")
        val scored = scoped.map { e ->
            val body = preferredBody(e)
            val hay = Search.normalize("${e.notebookTitle}\n${e.subject}\n${e.aiSummary}\n${e.localText}")
            var score = 0
            for (tok in tokens) {
                if (hay.contains(tok)) {
                    score += if (tok.length >= 6) 5 else 3
                    if (e.aiSummary.isNotBlank() && Search.normalize(e.aiSummary).contains(tok)) score += 3
                }
            }
            if (e.aiSummary.isNotBlank()) score += 2
            Triple(e, score, body)
        }

        val picked = if (tokens.isNotEmpty() && scored.any { it.second > 2 }) {
            scored
                .filter { it.second > 2 }
                .sortedWith(compareByDescending<Triple<IndexedPage, Int, String>> { it.second }.thenByDescending { it.first.updatedAt })
                .take(limit)
        } else if (normSubj.isNotBlank()) {
            // Для коротких быстрых команд («Где ошибка?», «Подскажи шаг») — берём свежие конспекты этого же предмета.
            scored
                .sortedWith(compareByDescending<Triple<IndexedPage, Int, String>> { it.first.aiSummary.isNotBlank() }.thenByDescending { it.first.updatedAt })
                .take(limit)
        } else {
            emptyList()
        }

        return picked.map { (e, _, body) ->
            val cleanBody = body.replace(Regex("\\s+"), " ").trim().take(210)
            val subjTag = if (e.subject.isNotBlank()) "${e.subject}, " else ""
            "Конспект «${e.notebookTitle}» (${subjTag}стр. ${e.pageNumber}): $cleanBody"
        }
    }

    private fun preferredBody(e: IndexedPage): String = when {
        e.aiSummary.isNotBlank() && e.localText.isNotBlank() -> "${e.aiSummary} (${e.localText.take(120)})"
        e.aiSummary.isNotBlank() -> e.aiSummary
        else -> e.localText
    }

    private fun subjectMatches(targetSubj: String, entrySubj: String, entryTitle: String): Boolean {
        if (entrySubj.isNotBlank()) {
            return entrySubj == targetSubj || entrySubj.contains(targetSubj) || targetSubj.contains(entrySubj)
        }
        return entryTitle.contains(targetSubj)
    }

    internal fun contentTokens(text: String): List<String> =
        Search.words(text)
            .filter { w -> w.length >= 3 && w !in STOP_WORDS }
            .distinct()
            .take(16)

    private fun stripMarkup(text: String): String = text.lines()
        .filterNot { it.trimStart().startsWith("@@") }
        .joinToString(" ")
        .replace(Regex("\\[\\[[^\\]]*]]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun isGenericQuickLabel(text: String): Boolean {
        val n = Search.normalize(text)
        return n.startsWith("подскажи следующий шаг") ||
            n.startsWith("проверь то, что я уже написал") ||
            n.startsWith("проверь только мой итоговый ответ") ||
            n.startsWith("объясни теорию, которая нужна") ||
            n.startsWith("сдаюсь: покажи ровно один") ||
            n.startsWith("на первом изображении — выделенный")
    }

    private const val FNV_OFFSET = -3750763034362895579L
    private const val FNV_PRIME = 1099511628211L

    private fun mixLong(h: Long, v: Long): Long {
        var r = h
        r = (r xor (v and 0xFF)) * FNV_PRIME
        r = (r xor ((v ushr 8) and 0xFF)) * FNV_PRIME
        r = (r xor ((v ushr 16) and 0xFF)) * FNV_PRIME
        r = (r xor ((v ushr 24) and 0xFF)) * FNV_PRIME
        r = (r xor ((v ushr 32) and 0xFF)) * FNV_PRIME
        r = (r xor ((v ushr 40) and 0xFF)) * FNV_PRIME
        r = (r xor ((v ushr 48) and 0xFF)) * FNV_PRIME
        r = (r xor ((v ushr 56) and 0xFF)) * FNV_PRIME
        return r
    }

    private fun mixInt(h: Long, v: Int): Long = mixLong(h, v.toLong())

    private fun mixString(h: Long, s: String): Long {
        var r = mixInt(h, s.length)
        for (ch in s) {
            r = (r xor ch.code.toLong()) * FNV_PRIME
        }
        return r
    }

    private val STOP_WORDS = setOf(
        "как", "что", "где", "это", "или", "для", "при", "над", "под", "без", "про", "его", "она", "они",
        "мне", "мой", "моя", "мои", "тут", "там", "вот", "уже", "еще", "все", "всё", "так", "тут", "тут",
        "проверь", "подскажи", "подсказка", "ошибка", "ошибки", "следующий", "шаг", "решение", "решать",
        "задача", "задачи", "задаче", "задачу", "ответ", "страница", "странице", "экране", "написал",
        "покажи", "объясни", "теория", "теорию", "нужна", "похожем", "примере", "конспект", "конспекта",
        "выделенный", "фрагмент", "тетради", "сдаюсь", "верно", "правильно", "пожалуйста", "помоги",
    )
}
