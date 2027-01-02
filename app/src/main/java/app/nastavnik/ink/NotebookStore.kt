package app.nastavnik.ink

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.FileOutputStream

/** Аудиодорожка лекции, привязанная по таймкодам к штрихам конспекта («Аудио-чернила»). */
@Serializable
data class LectureAudioTrack(
    val id: Long,
    val title: String,
    val durationMs: Long,
    val createdAt: Long,
    val pageId: Long = 0L,
)

/** Описание тетради: название, порядок страниц, разговор с наставником по ней. */
@Serializable
data class NotebookMeta(
    val id: Long,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pages: List<Long>,
    val paper: String = Paper.GRID.name,
    /** Разговор с наставником по этой тетради (0 — ещё не спрашивали). */
    val conversationId: Long = 0,
    /** Тренировочный вариант, который решают в этой тетради (условия видны в панели, ответы знает только наставник). */
    val tasks: List<app.nastavnik.study.PracticeTask> = emptyList(),
    /** Предмет тетради для группировки в каталоге (например «Математический анализ», «Физика»). */
    val subject: String = "",
    /** Последняя страница, на которой были изменения или переключение. */
    val lastEditedPageId: Long = 0,
    /** Записанные аудиодорожки лекций для режима «Аудио-чернила». */
    val audioTracks: List<LectureAudioTrack> = emptyList(),
)

/**
 * Тетради в папке приложения: в каждой — notebook.json, страницы page_<id>.ink, подложки (фото, PDF)
 * и превью первой страницы thumb.jpg. Всё хранится только на планшете.
 */
class NotebookStore(private val root: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var lastId = 0L

    /** Уникальный id по времени: тетради и страницы, созданные в одну миллисекунду, не совпадут. */
    @Synchronized
    fun newId(now: Long = System.currentTimeMillis()): Long {
        val id = maxOf(now * 1000, lastId + 1)
        lastId = id
        return id
    }

    fun dir(id: Long): File = File(root, id.toString())

    fun list(): List<NotebookMeta> = root.listFiles { f -> f.isDirectory }.orEmpty()
        .mapNotNull { d -> runCatching { readMeta(d) }.getOrNull() }
        .sortedByDescending { it.updatedAt }

    fun meta(id: Long): NotebookMeta? = runCatching { readMeta(dir(id)) }.getOrNull()

    private fun readMeta(d: File): NotebookMeta = json.decodeFromString(NotebookMeta.serializer(), File(d, META).readText())

    /** Запись рядом с оригиналом и атомарная замена только после успешного закрытия потока. */
    @Synchronized
    private fun replace(file: File, write: (FileOutputStream) -> Unit) {
        val dir = file.parentFile ?: throw IOException("Нет каталога для записи")
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Не удалось создать каталог")
        val tmp = File(dir, file.name + ".tmp")
        try {
            tmp.outputStream().use {
                write(it)
                it.fd.sync()
            }
            if (!tmp.renameTo(file)) {
                file.delete()
                if (!tmp.renameTo(file)) throw IOException("Не удалось сохранить файл")
            }
        } finally {
            tmp.delete()
        }
    }

    fun saveMeta(m: NotebookMeta) = replace(File(dir(m.id), META)) {
        it.write(json.encodeToString(NotebookMeta.serializer(), m).toByteArray())
    }

    /** Новая тетрадь с одной чистой страницей (лист A4 или бесконечное полотно). */
    fun create(
        title: String,
        paper: Paper,
        subject: String = "",
        now: Long = System.currentTimeMillis(),
        infinite: Boolean = false,
    ): Pair<NotebookMeta, InkPage> {
        val page = InkPage(newId(now), paper, infinite = infinite)
        val m = NotebookMeta(newId(now), title, now, now, listOf(page.id), paper.name, subject = subject, lastEditedPageId = page.id)
        savePage(m.id, page)
        saveMeta(m)
        return m to page
    }

    /** Новая тетрадь из готовых страниц (фото, PDF). */
    fun createWith(title: String, pages: List<InkPage>, subject: String = "", now: Long = System.currentTimeMillis()): NotebookMeta {
        val m = NotebookMeta(newId(now), title, now, now, pages.map { it.id }, Paper.BLANK.name, subject = subject, lastEditedPageId = pages.firstOrNull()?.id ?: 0L)
        pages.forEach { savePage(m.id, it) }
        saveMeta(m)
        return m
    }

    fun loadPages(m: NotebookMeta): List<InkPage> = m.pages.distinct().mapNotNull { pid ->
        runCatching { File(dir(m.id), pageFile(pid)).inputStream().use { InkFormat.read(it) }.takeIf { it.id == pid } }.getOrNull()
    }

    fun savePage(notebookId: Long, page: InkPage) = replace(File(dir(notebookId), pageFile(page.id))) {
        InkFormat.write(page, it)
    }

    /** Добавить страницу после [afterIndex] (или в конец). */
    fun addPage(m: NotebookMeta, page: InkPage, afterIndex: Int = m.pages.lastIndex, now: Long = System.currentTimeMillis()): NotebookMeta {
        savePage(m.id, page)
        val pages = m.pages.toMutableList().apply { add((afterIndex + 1).coerceIn(0, size), page.id) }
        return m.copy(pages = pages, updatedAt = now, lastEditedPageId = page.id).also(::saveMeta)
    }

    fun removePage(m: NotebookMeta, pageId: Long, now: Long = System.currentTimeMillis()): NotebookMeta {
        if (m.pages.size <= 1) return m
        val left = m.pages - pageId
        val nextLast = if (m.lastEditedPageId == pageId) left.lastOrNull() ?: 0L else m.lastEditedPageId
        val updated = m.copy(pages = left, updatedAt = now, lastEditedPageId = nextLast)
        saveMeta(updated)
        deletePageFiles(m.id, pageId)
        return updated
    }

    fun deletePageFiles(notebookId: Long, pageId: Long) {
        File(dir(notebookId), pageFile(pageId)).delete()
        background(notebookId, backgroundName(pageId)).delete()
    }

    fun rename(m: NotebookMeta, title: String): NotebookMeta = m.copy(title = title.trim().ifEmpty { m.title }).also(::saveMeta)

    fun setSubject(m: NotebookMeta, subject: String): NotebookMeta = m.copy(subject = subject.trim()).also(::saveMeta)

    fun delete(id: Long) {
        dir(id).deleteRecursively()
    }

    /** Файл подложки страницы (без выхода за пределы каталога тетради). */
    fun background(notebookId: Long, name: String): File = File(dir(notebookId), File(name).name)

    /** Файл вырезки из учебника в папке тетради (`snip_<id>.jpg`). */
    fun snippetFile(notebookId: Long, name: String): File = File(dir(notebookId), File(name).name)

    /** Удаляет неиспользуемые файлы вырезок `snip_*.jpg`, на которые не ссылается ни одна страница. */
    fun pruneUnusedSnippets(notebookId: Long, activeFileNames: Set<String>) {
        dir(notebookId).listFiles()?.forEach { f ->
            if (f.isFile && f.name.startsWith(SNIP_PREFIX) && f.name.endsWith(".jpg") && f.name !in activeFileNames) {
                runCatching { f.delete() }
            }
        }
    }

    fun thumb(notebookId: Long): File = File(dir(notebookId), THUMB)

    /** Файл аудиодорожки лекции в папке тетради (`audio_<audioId>.m4a`). */
    fun audioFile(notebookId: Long, audioId: Long): File = File(dir(notebookId), audioFileName(audioId))

    fun deleteAudioFile(notebookId: Long, audioId: Long) {
        runCatching { audioFile(notebookId, audioId).delete() }
    }

    fun saveChat(notebookId: Long, jsonStr: String) = replace(File(dir(notebookId), CHAT)) {
        it.write(jsonStr.toByteArray())
    }

    fun loadChat(notebookId: Long): String? = runCatching {
        val f = File(dir(notebookId), CHAT)
        if (f.exists()) f.readText() else null
    }.getOrNull()

    fun deleteChat(notebookId: Long) {
        runCatching { File(dir(notebookId), CHAT).delete() }
    }

    /** Локальный сайдкар смысловых ИИ-выжимок страниц (синхронизируется между устройствами). */
    fun savePageIndexJson(notebookId: Long, jsonStr: String) = replace(File(dir(notebookId), PAGE_INDEX)) {
        it.write(jsonStr.toByteArray())
    }

    fun loadPageIndexJson(notebookId: Long): String? = runCatching {
        val f = File(dir(notebookId), PAGE_INDEX)
        if (f.exists()) f.readText() else null
    }.getOrNull()

    companion object {
        private const val META = "notebook.json"
        private const val CHAT = "chat.json"
        const val PAGE_INDEX = "page_index.json"
        private const val THUMB = "thumb.jpg"
        const val SNIP_PREFIX = "snip_"
        fun pageFile(id: Long) = "page_$id.ink"
        fun backgroundName(pageId: Long) = "bg_$pageId.jpg"
        fun snippetFileName(snippetId: Long) = "${SNIP_PREFIX}${snippetId}.jpg"
        fun audioFileName(audioId: Long) = "audio_$audioId.m4a"
    }
}
