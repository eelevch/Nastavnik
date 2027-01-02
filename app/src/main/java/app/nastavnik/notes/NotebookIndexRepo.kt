package app.nastavnik.notes

import app.nastavnik.NastavnikApp
import app.nastavnik.ai.ChatRequest
import app.nastavnik.ai.ChatTurn
import app.nastavnik.ai.ImagePart
import app.nastavnik.ai.Role
import app.nastavnik.ai.StreamUpdate
import app.nastavnik.capture.ImageUtils
import app.nastavnik.data.NotebookPageIndexEntity
import app.nastavnik.ink.InkPage
import app.nastavnik.ink.NotebookMeta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Локальный индекс страниц тетрадей (Room + синхронизируемый сайдкар `page_index.json`).
 *
 * - Бесплатный слой (0 ₽, оффлайн): автоматически индексирует `TextBox`, закладки полотна,
 *   подписи вырезок из учебников, задачи варианта и сохранённый чат тетради.
 * - Смысловой ИИ-слой (по запросу пользователя): генерирует компактную выжимку (140–250 символов)
 *   для рукописных страниц и кэширует её по [NotebookIndexLogic.handwritingSignature],
 *   чтобы неизменённые страницы никогда не переиндексировались повторно.
 */
class NotebookIndexRepo(private val app: NastavnikApp) {
    private val syncMutex = Mutex()
    private val aiMutex = Mutex()

    data class IndexStats(
        val totalPages: Int,
        val handwrittenPages: Int,
        val aiIndexedPages: Int,
        val pendingAiPages: Int,
    )

    data class AiIndexResult(
        val indexedNow: Int = 0,
        val skippedCached: Int = 0,
        val failed: Int = 0,
        val error: String? = null,
    )

    /** Обновить бесплатный локальный индекс одной тетради (сохраняя существующие ИИ-выжимки). */
    suspend fun syncLocalIndex(notebookId: Long) = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val store = app.notebooks.store
            val meta = store.meta(notebookId)
            if (meta == null) {
                app.db.notebookPageIndex().deleteNotebook(notebookId)
                return@withLock
            }
            syncNotebookLocked(meta)
        }
    }

    /** Синхронизировать локальный индекс всех тетрадей и очистить удалённые записи. */
    suspend fun syncAllLocal() = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val metas = app.notebooks.store.list()
            val aliveIds = metas.mapTo(HashSet()) { it.id }
            val existingAll = app.db.notebookPageIndex().all()
            existingAll.map { it.notebookId }.distinct().forEach { id ->
                if (id !in aliveIds) app.db.notebookPageIndex().deleteNotebook(id)
            }
            for (meta in metas) {
                syncNotebookLocked(meta)
            }
        }
    }

    suspend fun deleteNotebook(notebookId: Long) = withContext(Dispatchers.IO) {
        runCatching { app.db.notebookPageIndex().deleteNotebook(notebookId) }
    }

    /** Поиск по всем проиндексированным страницам тетрадей (бесплатный слой + ИИ-выжимки). */
    suspend fun search(words: List<String>, limit: Int = 25): List<NotebookIndexLogic.PageSearchHit> =
        withContext(Dispatchers.IO) {
            if (words.isEmpty()) return@withContext emptyList()
            syncAllLocal()
            val entries = app.db.notebookPageIndex().all().map { it.toModel() }
            NotebookIndexLogic.searchPages(entries, words, limit)
        }

    /** Подбор топ-3 кратких выжимок прошлых конспектов того же предмета для системного промта (RAG). */
    suspend fun subjectContextFor(
        notebookId: Long,
        subject: String,
        query: String,
        currentPageText: String,
        limit: Int = 3,
    ): List<String> = withContext(Dispatchers.IO) {
        syncAllLocal()
        val candidates = app.db.notebookPageIndex().allExcluding(notebookId).map { it.toModel() }
        NotebookIndexLogic.retrieveSubjectContext(
            query = query,
            currentNotebookId = notebookId,
            currentSubject = subject,
            currentPageText = currentPageText,
            candidates = candidates,
            limit = limit,
        )
    }

    /** Текущая статистика покрытия ИИ-индексом (по всем тетрадям или выбранным id). */
    suspend fun stats(notebookIds: List<Long>? = null): IndexStats = withContext(Dispatchers.IO) {
        syncAllLocal()
        val store = app.notebooks.store
        val metas = store.list().let { all ->
            if (notebookIds == null) all else all.filter { it.id in notebookIds }
        }
        val dbByKey = app.db.notebookPageIndex().all().associateBy { it.notebookId to it.pageId }
        var total = 0
        var handwritten = 0
        var aiDone = 0
        var pending = 0
        for (m in metas) {
            val pages = store.loadPages(m)
            for (p in pages) {
                total++
                val hwSig = NotebookIndexLogic.handwritingSignature(p)
                if (hwSig != 0L) {
                    handwritten++
                    val row = dbByKey[m.id to p.id]
                    if (row != null && row.aiSig == hwSig && row.aiSummary.isNotBlank()) {
                        aiDone++
                    } else {
                        pending++
                    }
                }
            }
        }
        IndexStats(totalPages = total, handwrittenPages = handwritten, aiIndexedPages = aiDone, pendingAiPages = pending)
    }

    /**
     * Проиндексировать рукописные страницы через ИИ (быстрая/дешёвая модель, кэш по отпечатку страницы).
     * Пропускает пустые и уже проиндексированные неизменённые страницы.
     */
    suspend fun indexHandwritingWithAi(
        notebookIds: List<Long>? = null,
        onProgress: (done: Int, total: Int, label: String) -> Unit = { _, _, _ -> },
    ): AiIndexResult = aiMutex.withLock {
        val st = app.settings.load()
        val notReady = app.settings.notReadyReason(st)
        if (notReady != null) {
            return@withLock AiIndexResult(error = notReady)
        }
        syncAllLocal()
        val work = withContext(Dispatchers.IO) {
            val store = app.notebooks.store
            val metas = store.list().let { all ->
                if (notebookIds == null) all else all.filter { it.id in notebookIds }
            }
            val dbByKey = app.db.notebookPageIndex().all().associateBy { it.notebookId to it.pageId }
            val todo = ArrayList<Triple<NotebookMeta, Int, Pair<InkPage, Long>>>()
            var skipped = 0
            for (m in metas) {
                val pages = store.loadPages(m)
                pages.forEachIndexed { idx, p ->
                    val hwSig = NotebookIndexLogic.handwritingSignature(p)
                    if (hwSig == 0L) return@forEachIndexed
                    val existing = dbByKey[m.id to p.id]
                    if (existing != null && existing.aiSig == hwSig) {
                        skipped++
                    } else {
                        todo += Triple(m, idx + 1, p to hwSig)
                    }
                }
            }
            todo to skipped
        }
        val todo = work.first
        val skipped = work.second
        if (todo.isEmpty()) {
            return@withLock AiIndexResult(indexedNow = 0, skippedCached = skipped, failed = 0)
        }

        val apiKey = app.settings.apiKey(st.provider)
        val backend = app.ai(st)
        var indexed = 0
        var failed = 0
        val touchedNotebooks = LinkedHashSet<Long>()

        todo.forEachIndexed { step, (meta, pageNum, pageAndSig) ->
            currentCoroutineContext().ensureActive()
            val (page, hwSig) = pageAndSig
            onProgress(step, todo.size, "${meta.title} · стр. $pageNum")
            try {
                val jpeg = app.notebooks.renderJpeg(meta.id, page, ImageUtils.SMALL_PIXELS, quality = 75)
                val req = ChatRequest(
                    modelId = st.model,
                    system = NotebookIndexLogic.INDEX_SYSTEM_PROMPT,
                    turns = listOf(
                        ChatTurn(
                            role = Role.USER,
                            text = NotebookIndexLogic.buildIndexPrompt(meta.title, meta.subject, pageNum),
                            hadImage = true,
                        ),
                    ),
                    images = listOf(ImagePart(jpeg)),
                    maxTokens = 180,
                    fast = true,
                )
                val sb = StringBuilder()
                backend.stream(apiKey, req) { upd ->
                    if (upd is StreamUpdate.Text) sb.append(upd.delta)
                    else if (upd is StreamUpdate.Restart) sb.setLength(0)
                }
                val summary = NotebookIndexLogic.cleanAiSummary(sb.toString())
                val now = System.currentTimeMillis()
                withContext(Dispatchers.IO) {
                    val dao = app.db.notebookPageIndex()
                    val existing = dao.get(meta.id, page.id)
                    val entry = existing?.copy(
                        pageNumber = pageNum,
                        notebookTitle = meta.title,
                        subject = meta.subject,
                        aiSig = hwSig,
                        aiSummary = summary,
                        updatedAt = now,
                    ) ?: NotebookPageIndexEntity(
                        notebookId = meta.id,
                        pageId = page.id,
                        pageNumber = pageNum,
                        notebookTitle = meta.title,
                        subject = meta.subject,
                        localSig = 0L,
                        localText = "",
                        aiSig = hwSig,
                        aiSummary = summary,
                        updatedAt = now,
                    )
                    dao.upsert(entry)
                    touchedNotebooks += meta.id
                    writeSidecar(meta.id)
                }
                indexed++
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed++
            }
        }
        onProgress(todo.size, todo.size, "Готово")
        if (touchedNotebooks.isNotEmpty()) {
            runCatching { app.sync.soon(2000) }
        }
        AiIndexResult(indexedNow = indexed, skippedCached = skipped, failed = failed)
    }

    private suspend fun syncNotebookLocked(meta: NotebookMeta) {
        val store = app.notebooks.store
        val dao = app.db.notebookPageIndex()
        val pages = store.loadPages(meta)
        val existingByPage = dao.forNotebook(meta.id).associateBy { it.pageId }
        val sidecarByPage = NotebookIndexLogic.decodeSidecar(store.loadPageIndexJson(meta.id)).associateBy { it.pageId }
        val alivePages = pages.mapTo(HashSet()) { it.id }

        // Удаляем строки для удалённых страниц.
        for (old in existingByPage.values) {
            if (old.pageId !in alivePages) dao.deletePage(meta.id, old.pageId)
        }

        val chatPlain = NotebookIndexLogic.extractReadableChatText(store.loadChat(meta.id))
        val toUpsert = ArrayList<NotebookPageIndexEntity>()
        val now = System.currentTimeMillis()
        pages.forEachIndexed { idx, p ->
            val pageNum = idx + 1
            val localText = NotebookIndexLogic.extractLocalText(meta, p, idx, if (idx == 0) chatPlain else "")
            val localSig = NotebookIndexLogic.localSignature(meta, pageNum, localText)
            val prev = existingByPage[p.id]
            val sc = sidecarByPage[p.id]
            val hwSig = NotebookIndexLogic.handwritingSignature(p)
            // Берём самую актуальную ИИ-выжимку: из Room или из синхронизированного сайдкара `page_index.json`.
            val bestAiSig: Long
            val bestAiSummary: String
            when {
                prev != null && prev.aiSig != 0L && prev.aiSig == hwSig -> {
                    bestAiSig = prev.aiSig
                    bestAiSummary = prev.aiSummary
                }
                sc != null && sc.aiSig != 0L && (sc.aiSig == hwSig || hwSig == 0L) -> {
                    bestAiSig = sc.aiSig
                    bestAiSummary = sc.aiSummary
                }
                prev != null && prev.aiSig != 0L -> {
                    // Страницу дописали — старая выжимка всё ещё полезна до переиндексации, но aiSig устарел.
                    bestAiSig = prev.aiSig
                    bestAiSummary = prev.aiSummary
                }
                sc != null && sc.aiSig != 0L -> {
                    bestAiSig = sc.aiSig
                    bestAiSummary = sc.aiSummary
                }
                else -> {
                    bestAiSig = 0L
                    bestAiSummary = ""
                }
            }
            val unchanged = prev != null &&
                prev.localSig == localSig &&
                prev.aiSig == bestAiSig &&
                prev.aiSummary == bestAiSummary &&
                prev.pageNumber == pageNum &&
                prev.notebookTitle == meta.title &&
                prev.subject == meta.subject
            if (!unchanged) {
                toUpsert += NotebookPageIndexEntity(
                    notebookId = meta.id,
                    pageId = p.id,
                    pageNumber = pageNum,
                    notebookTitle = meta.title,
                    subject = meta.subject,
                    localSig = localSig,
                    localText = localText,
                    aiSig = bestAiSig,
                    aiSummary = bestAiSummary,
                    updatedAt = maxOf(meta.updatedAt, sc?.updatedAt ?: 0L, if (prev == null) now else prev.updatedAt),
                )
            }
        }
        if (toUpsert.isNotEmpty()) {
            dao.upsertAll(toUpsert)
        }
    }

    private suspend fun writeSidecar(notebookId: Long) {
        val rows = app.db.notebookPageIndex().forNotebook(notebookId)
            .filter { it.aiSig != 0L }
            .map {
                NotebookIndexLogic.SavedPageSummary(
                    pageId = it.pageId,
                    aiSig = it.aiSig,
                    aiSummary = it.aiSummary,
                    updatedAt = it.updatedAt,
                )
            }
        if (rows.isNotEmpty()) {
            runCatching { app.notebooks.store.savePageIndexJson(notebookId, NotebookIndexLogic.encodeSidecar(rows)) }
        }
    }

    private fun NotebookPageIndexEntity.toModel() = NotebookIndexLogic.IndexedPage(
        notebookId = notebookId,
        pageId = pageId,
        pageNumber = pageNumber,
        notebookTitle = notebookTitle,
        subject = subject,
        localSig = localSig,
        localText = localText,
        aiSig = aiSig,
        aiSummary = aiSummary,
        updatedAt = updatedAt,
    )
}
