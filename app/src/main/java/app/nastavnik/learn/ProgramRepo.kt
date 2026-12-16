package app.nastavnik.learn

import android.content.Context
import android.net.Uri
import app.nastavnik.ai.Prompts
import app.nastavnik.program.CatalogChapter
import app.nastavnik.program.CatalogTextbook
import app.nastavnik.program.ProgramCatalog
import app.nastavnik.program.SchoolSubject
import app.nastavnik.study.Homeworks
import app.nastavnik.study.Textbook
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID

/** Режим обучения по предмету: стандартный учебник из ФПУ или экспериментальная / авторская программа. */
@Serializable
enum class ProgramMode { TEXTBOOK, EXPERIMENTAL }

/**
 * Загруженный учеником материал курса (фото доски/конспекта, PDF распечатки или свой PDF учебника).
 */
@Serializable
data class CourseMaterial(
    val id: String,
    val subjectId: String,
    val title: String,
    /** "photo" | "pdf" | "textbook_pdf" */
    val kind: String,
    val notebookId: Long = 0L,
    val pdfBookId: String = "",
    val addedAt: Long,
)

/** Выбранная учеником программа по конкретному школьному предмету. */
@Serializable
data class SubjectProgram(
    val subjectId: String,
    val mode: ProgramMode = ProgramMode.TEXTBOOK,
    val catalogBookId: String = "",
    val currentChapter: Int = 0,
    val currentTopicText: String = "",
    val customTitle: String = "",
    val pdfBookId: String = "",
    val pinned: Boolean = false,
)

@Serializable
data class ProgramState(
    val subjects: Map<String, SubjectProgram> = emptyMap(),
    val materials: List<CourseMaterial> = emptyList(),
    val shelf: List<String> = emptyList(),
    val shelfGrade: Int = 0,
    val lastCoachSubject: String = "",
)

/**
 * Локальное хранилище школьной программы ученика, полки предметов, выбранных учебников ФПУ,
 * текущей главы/темы и загружаемых материалов экспериментального курса (`files/programs/state.json`).
 */
class ProgramRepo(private val stateFile: File) {

    constructor(context: Context) : this(File(context.filesDir, "programs/state.json"))

    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
        coerceInputValues = true
    }

    private val _flow = MutableStateFlow(readFromDisk())
    val flow: StateFlow<ProgramState> = _flow.asStateFlow()

    fun state(): ProgramState = _flow.value

    private fun readFromDisk(): ProgramState {
        if (!stateFile.exists()) return ProgramState()
        return try {
            json.decodeFromString(ProgramState.serializer(), stateFile.readText(StandardCharsets.UTF_8))
        } catch (_: Exception) {
            runCatching {
                val backup = File(stateFile.parentFile, "${stateFile.name}.bad-${System.currentTimeMillis()}")
                stateFile.renameTo(backup)
            }
            ProgramState()
        }
    }

    private fun update(transform: (ProgramState) -> ProgramState): ProgramState = synchronized(lock) {
        val cur = _flow.value
        val next = transform(cur)
        if (next == cur) return cur
        runCatching {
            stateFile.parentFile?.mkdirs()
            val tmp = File(stateFile.path + ".tmp")
            val bytes = json.encodeToString(ProgramState.serializer(), next).toByteArray(StandardCharsets.UTF_8)
            FileOutputStream(tmp).use { fos ->
                fos.write(bytes)
                fos.fd.sync()
            }
            if (!tmp.renameTo(stateFile)) {
                stateFile.delete()
                tmp.renameTo(stateFile)
            }
        }
        _flow.value = next
        next
    }

    /**
     * Заполняет предметы выбранного класса учебниками ФПУ по умолчанию (или включает экспериментальный режим),
     * а также инициализирует/пересобирает «Книжную полку» при первом запуске или смене класса.
     */
    fun ensureDefaultsForGrade(grade: Int, experimentalAll: Boolean = false): ProgramState {
        val normalizedGrade = Prompts.effectiveMassGrade(grade)
        return update { cur ->
            val gradeChanged = cur.shelfGrade != 0 && cur.shelfGrade != normalizedGrade
            val nextShelf = if (cur.shelf.isEmpty() || cur.shelfGrade != normalizedGrade) {
                SchoolSubject.defaultShelf(normalizedGrade).map { it.id }
            } else {
                cur.shelf
            }
            val nextSubjects = cur.subjects.toMutableMap()
            val subjectsToEnsure = (SchoolSubject.forGrade(normalizedGrade) + nextShelf.mapNotNull(SchoolSubject::byId)).distinct()
            for (subj in subjectsToEnsure) {
                val existing = nextSubjects[subj.id]
                when {
                    experimentalAll && existing == null -> {
                        val defaultBook = ProgramCatalog.defaultTextbook(normalizedGrade, subj)
                        nextSubjects[subj.id] = SubjectProgram(
                            subjectId = subj.id,
                            mode = ProgramMode.EXPERIMENTAL,
                            catalogBookId = defaultBook?.id.orEmpty(),
                        )
                    }
                    experimentalAll -> {
                        nextSubjects[subj.id] = existing!!.copy(mode = ProgramMode.EXPERIMENTAL)
                    }
                    existing == null -> {
                        val defaultBook = ProgramCatalog.defaultTextbook(normalizedGrade, subj)
                        nextSubjects[subj.id] = SubjectProgram(
                            subjectId = subj.id,
                            mode = ProgramMode.TEXTBOOK,
                            catalogBookId = defaultBook?.id.orEmpty(),
                            currentChapter = 0,
                        )
                    }
                    existing.mode == ProgramMode.TEXTBOOK -> {
                        val book = ProgramCatalog.byId(existing.catalogBookId)
                        val keepPinned = existing.pinned && !gradeChanged && book != null
                        if (!keepPinned && (book == null || !book.matchesGrade(normalizedGrade))) {
                            val defaultBook = ProgramCatalog.defaultTextbook(normalizedGrade, subj)
                            nextSubjects[subj.id] = existing.copy(
                                catalogBookId = defaultBook?.id.orEmpty(),
                                currentChapter = 0,
                                pinned = false,
                            )
                        } else if (gradeChanged && existing.pinned) {
                            nextSubjects[subj.id] = existing.copy(pinned = false)
                        }
                    }
                }
            }
            cur.copy(
                subjects = nextSubjects,
                shelf = nextShelf,
                shelfGrade = normalizedGrade,
            )
        }
    }

    /** Предметы на «Книжной полке» ученика для класса [grade]. */
    fun shelfSubjects(grade: Int): List<SchoolSubject> {
        val normalizedGrade = Prompts.effectiveMassGrade(grade)
        val cur = _flow.value
        val resolved = if (cur.shelf.isNotEmpty() && (cur.shelfGrade == 0 || cur.shelfGrade == normalizedGrade)) {
            cur.shelf.mapNotNull(SchoolSubject::byId).distinct()
        } else {
            emptyList()
        }
        return resolved.ifEmpty { SchoolSubject.defaultShelf(normalizedGrade) }
    }

    fun setShelf(ids: List<String>, grade: Int) {
        val normalizedGrade = Prompts.effectiveMassGrade(grade)
        val clean = ids.mapNotNull { SchoolSubject.byId(it)?.id }.distinct()
        update { cur ->
            val nextSubjects = cur.subjects.toMutableMap()
            clean.forEach { sid ->
                val subj = SchoolSubject.byId(sid) ?: return@forEach
                if (nextSubjects[sid] == null) {
                    nextSubjects[sid] = SubjectProgram(
                        subjectId = sid,
                        mode = ProgramMode.TEXTBOOK,
                        catalogBookId = ProgramCatalog.defaultTextbook(normalizedGrade, subj)?.id.orEmpty(),
                    )
                }
            }
            cur.copy(
                subjects = nextSubjects,
                shelf = clean.ifEmpty { SchoolSubject.defaultShelf(normalizedGrade).map { it.id } },
                shelfGrade = normalizedGrade,
            )
        }
    }

    fun addToShelf(subject: SchoolSubject, grade: Int) {
        val currentIds = shelfSubjects(grade).map { it.id }
        if (subject.id in currentIds) return
        setShelf(currentIds + subject.id, grade)
    }

    fun removeFromShelf(subject: SchoolSubject, grade: Int) {
        val currentIds = shelfSubjects(grade).map { it.id }
        val remaining = currentIds.filterNot { it == subject.id }
        if (remaining.isEmpty()) return
        setShelf(remaining, grade)
    }

    /** Возвращает актуальную настройку предмета для класса [grade] с безопасным подбором учебника по умолчанию. */
    fun programFor(subject: SchoolSubject, grade: Int): SubjectProgram {
        val normalizedGrade = Prompts.effectiveMassGrade(grade)
        val existing = _flow.value.subjects[subject.id]
        if (existing == null) {
            val fallbackBook = ProgramCatalog.defaultTextbook(normalizedGrade, subject)
            return SubjectProgram(
                subjectId = subject.id,
                mode = ProgramMode.TEXTBOOK,
                catalogBookId = fallbackBook?.id.orEmpty(),
                currentChapter = 0,
            )
        }
        if (existing.mode == ProgramMode.TEXTBOOK) {
            val chosen = ProgramCatalog.byId(existing.catalogBookId)
            val valid = chosen != null && (existing.pinned || chosen.matchesGrade(normalizedGrade))
            if (!valid) {
                val fallbackBook = ProgramCatalog.defaultTextbook(normalizedGrade, subject)
                return existing.copy(
                    catalogBookId = fallbackBook?.id.orEmpty(),
                    currentChapter = 0,
                    pinned = false,
                )
            }
        }
        return existing
    }

    fun resolvedTextbook(subject: SchoolSubject, grade: Int): CatalogTextbook? {
        val prog = programFor(subject, grade)
        if (prog.mode != ProgramMode.TEXTBOOK) return null
        return ProgramCatalog.byId(prog.catalogBookId)
            ?: ProgramCatalog.defaultTextbook(Prompts.effectiveMassGrade(grade), subject)
    }

    fun lastCoachSubject(): SchoolSubject? =
        _flow.value.lastCoachSubject.takeIf { it.isNotBlank() }?.let(SchoolSubject::byId)

    fun setLastCoachSubject(subject: SchoolSubject) {
        update { cur -> cur.copy(lastCoachSubject = subject.id) }
    }

    fun selectTextbook(subject: SchoolSubject, bookId: String) {
        val book = ProgramCatalog.byId(bookId)
        update { cur ->
            val prev = cur.subjects[subject.id] ?: SubjectProgram(subjectId = subject.id)
            val maxIdx = (book?.chapters?.lastIndex ?: 0).coerceAtLeast(0)
            val next = prev.copy(
                mode = ProgramMode.TEXTBOOK,
                catalogBookId = bookId,
                currentChapter = if (prev.catalogBookId == bookId) prev.currentChapter.coerceIn(0, maxIdx) else 0,
                pinned = true,
            )
            cur.copy(subjects = cur.subjects + (subject.id to next))
        }
    }

    fun setMode(subject: SchoolSubject, mode: ProgramMode, grade: Int) {
        val normalizedGrade = Prompts.effectiveMassGrade(grade)
        update { cur ->
            val prev = cur.subjects[subject.id] ?: SubjectProgram(subjectId = subject.id)
            val bookId = prev.catalogBookId.ifBlank {
                ProgramCatalog.defaultTextbook(normalizedGrade, subject)?.id.orEmpty()
            }
            val next = prev.copy(mode = mode, catalogBookId = bookId)
            cur.copy(subjects = cur.subjects + (subject.id to next))
        }
    }

    fun setExperimental(subject: SchoolSubject, customTitle: String = "") {
        update { cur ->
            val prev = cur.subjects[subject.id] ?: SubjectProgram(subjectId = subject.id)
            val next = prev.copy(
                mode = ProgramMode.EXPERIMENTAL,
                customTitle = customTitle.trim(),
            )
            cur.copy(subjects = cur.subjects + (subject.id to next))
        }
    }

    fun setCurrentChapter(subject: SchoolSubject, chapterIndex: Int, grade: Int = 9) {
        val book = resolvedTextbook(subject, grade) ?: ProgramCatalog.byId(_flow.value.subjects[subject.id]?.catalogBookId)
        val maxIdx = (book?.chapters?.lastIndex ?: Int.MAX_VALUE).coerceAtLeast(0)
        update { cur ->
            val prev = cur.subjects[subject.id] ?: SubjectProgram(
                subjectId = subject.id,
                catalogBookId = book?.id.orEmpty(),
            )
            val next = prev.copy(
                mode = ProgramMode.TEXTBOOK,
                catalogBookId = prev.catalogBookId.ifBlank { book?.id.orEmpty() },
                currentChapter = chapterIndex.coerceIn(0, maxIdx),
            )
            cur.copy(subjects = cur.subjects + (subject.id to next))
        }
    }

    fun setCurrentTopicText(subject: SchoolSubject, text: String) {
        val clean = text.trim().take(160)
        update { cur ->
            val prev = cur.subjects[subject.id] ?: SubjectProgram(subjectId = subject.id)
            cur.copy(subjects = cur.subjects + (subject.id to prev.copy(currentTopicText = clean)))
        }
    }

    fun registerLessonMaterial(
        subject: SchoolSubject,
        title: String,
        kind: String,
        notebookId: Long = 0L,
        pdfBookId: String = "",
        now: Long = System.currentTimeMillis(),
    ): CourseMaterial {
        val item = CourseMaterial(
            id = UUID.randomUUID().toString().take(12),
            subjectId = subject.id,
            title = title.trim().ifBlank { subject.title },
            kind = kind,
            notebookId = notebookId,
            pdfBookId = pdfBookId,
            addedAt = now,
        )
        update { cur ->
            cur.copy(materials = listOf(item) + cur.materials)
        }
        return item
    }

    fun removeMaterial(materialId: String) {
        update { cur ->
            val removed = cur.materials.firstOrNull { it.id == materialId }
            val nextSubjects = if (removed != null && removed.pdfBookId.isNotBlank()) {
                val sp = cur.subjects[removed.subjectId]
                if (sp != null && sp.pdfBookId == removed.pdfBookId) {
                    cur.subjects + (removed.subjectId to sp.copy(pdfBookId = ""))
                } else {
                    cur.subjects
                }
            } else {
                cur.subjects
            }
            cur.copy(
                subjects = nextSubjects,
                materials = cur.materials.filterNot { it.id == materialId },
            )
        }
    }

    /**
     * Прикрепляет PDF учебника к предмету через существующую подсистему `Homeworks.importBook`,
     * чтобы он сразу работал и в поиске задач ДЗ по номеру, и в материалах курса.
     */
    suspend fun attachTextbookPdf(context: Context, subject: SchoolSubject, uri: Uri): Result<Textbook> {
        val imported = Homeworks.importBook(context, uri, subject.title)
        imported.onSuccess { book ->
            update { cur ->
                val prev = cur.subjects[subject.id] ?: SubjectProgram(subjectId = subject.id)
                val nextProg = prev.copy(pdfBookId = book.id)
                val mat = CourseMaterial(
                    id = UUID.randomUUID().toString().take(12),
                    subjectId = subject.id,
                    title = "PDF учебника · ${book.title} (${book.pages} стр.)",
                    kind = "textbook_pdf",
                    pdfBookId = book.id,
                    addedAt = System.currentTimeMillis(),
                )
                cur.copy(
                    subjects = cur.subjects + (subject.id to nextProg),
                    materials = listOf(mat) + cur.materials.filterNot {
                        it.subjectId == subject.id && it.kind == "textbook_pdf"
                    },
                )
            }
        }
        return imported
    }

    fun materialsFor(subject: SchoolSubject): List<CourseMaterial> =
        _flow.value.materials.filter { it.subjectId == subject.id }.sortedByDescending { it.addedAt }

    /** Главный математический предмет класса (1–6 → Математика, 7+ → Алгебра). */
    fun primaryMathSubject(grade: Int): SchoolSubject =
        if (grade in 1..6) SchoolSubject.MATH else SchoolSubject.ALGEBRA

    /** Активный математический учебник и текущая глава (если выбран режим учебника ФПУ с главами). */
    fun activeMathFocus(grade: Int): Pair<CatalogTextbook, CatalogChapter>? {
        val normalizedGrade = Prompts.effectiveMassGrade(grade)
        val mathSubj = primaryMathSubject(normalizedGrade)
        val prog = programFor(mathSubj, normalizedGrade)
        if (prog.mode != ProgramMode.TEXTBOOK) return null
        val book = resolvedTextbook(mathSubj, normalizedGrade) ?: return null
        if (book.chapters.isEmpty()) return null
        val ch = book.chapters[prog.currentChapter.coerceIn(0, book.chapters.lastIndex)]
        return book to ch
    }

    /** Первая тема с детерминированным генератором из текущей главы математического учебника. */
    fun activeChapterPracticeTopic(grade: Int): Topic? {
        val (_, chapter) = activeMathFocus(grade) ?: return null
        return chapter.topicIds
            .mapNotNull { Curriculum.get(it) }
            .firstOrNull { it.generators.isNotEmpty() }
    }

    /** Текущая подпись темы по предмету (из оглавления учебника или введённая вручную). */
    fun activeTopicLabel(subject: SchoolSubject, grade: Int): String {
        val prog = programFor(subject, grade)
        if (prog.currentTopicText.isNotBlank()) return prog.currentTopicText
        if (prog.mode == ProgramMode.TEXTBOOK) {
            val book = resolvedTextbook(subject, grade)
            if (book != null && book.chapters.isNotEmpty()) {
                val ch = book.chapters[prog.currentChapter.coerceIn(0, book.chapters.lastIndex)]
                return "${ch.number} · ${ch.title}"
            }
        }
        return ""
    }

    /** Короткая подпись для профиля («9 кл · Макарычев · Атанасян · Перышкин»). */
    fun shortProgramSummary(grade: Int): String {
        val normalizedGrade = Prompts.effectiveMassGrade(grade)
        val gLabel = gradeShortLabel(normalizedGrade)
        val subjects = shelfSubjects(normalizedGrade)
        val expCount = subjects.count { programFor(it, normalizedGrade).mode == ProgramMode.EXPERIMENTAL }
        if (expCount >= subjects.size / 2 && subjects.isNotEmpty()) {
            val matCount = _flow.value.materials.size
            return if (matCount > 0) "$gLabel · Своя программа · $matCount матер." else "$gLabel · Своя программа"
        }
        val featured = buildList {
            add(primaryMathSubject(normalizedGrade))
            if (SchoolSubject.GEOMETRY in subjects) add(SchoolSubject.GEOMETRY)
            if (SchoolSubject.PHYSICS in subjects) add(SchoolSubject.PHYSICS)
            else if (SchoolSubject.RUSSIAN in subjects) add(SchoolSubject.RUSSIAN)
        }
        val labels = featured.mapNotNull { subj ->
            val prog = programFor(subj, normalizedGrade)
            if (prog.mode == ProgramMode.EXPERIMENTAL) {
                prog.customTitle.takeIf { it.isNotBlank() } ?: "Своя (${subj.shortTitle})"
            } else {
                resolvedTextbook(subj, normalizedGrade)?.let { primaryAuthorLabel(it) }
            }
        }.distinct().take(3)
        return if (labels.isEmpty()) gLabel else "$gLabel · ${labels.joinToString(" · ")}"
    }

    /**
     * Подробный контекст школьной программы по предмету [subject] для пошагового ИИ-коуча:
     * сообщает точный учебник, текущую главу или тему и строго запрещает методы из ещё не пройденных глав.
     */
    fun promptContextFor(subject: SchoolSubject?, grade: Int): List<String> {
        val normalizedGrade = Prompts.effectiveMassGrade(grade)
        val target = subject ?: primaryMathSubject(normalizedGrade)
        val prog = programFor(target, normalizedGrade)
        val out = ArrayList<String>(5)
        if (prog.mode == ProgramMode.EXPERIMENTAL) {
            val courseName = prog.customTitle.ifBlank { "экспериментальная / авторская программа" }
            out += "Программа ученика (${target.title}, ${gradeFullLabel(normalizedGrade)}): $courseName."
            if (prog.currentTopicText.isNotBlank()) {
                out += "Сейчас в школе проходят тему: «${prog.currentTopicText}»."
            }
            val mats = materialsFor(target).take(5)
            if (mats.isNotEmpty()) {
                out += "Загруженные материалы ученика по курсу: ${mats.joinToString("; ") { it.title }}."
            }
            out += "Опирайся на уровень ${gradeFullLabel(normalizedGrade)} и материалы ученика, не забегай вперёд программы."
        } else {
            val book = resolvedTextbook(target, normalizedGrade)
            if (book != null) {
                out += "Учебник ученика (${target.title}, ${gradeFullLabel(normalizedGrade)}): «${book.title}» (${book.authors})."
                if (book.chapters.isNotEmpty()) {
                    val idx = prog.currentChapter.coerceIn(0, book.chapters.lastIndex)
                    val current = book.chapters[idx]
                    val covered = book.chapters.take(idx)
                    val future = book.chapters.drop(idx + 1)
                    out += "Сейчас в школе проходят: ${current.number} «${current.title}»."
                    if (prog.currentTopicText.isNotBlank()) {
                        out += "Текущая тема урока: «${prog.currentTopicText}»."
                    }
                    if (covered.isNotEmpty()) {
                        out += "Уже пройдено ранее в этом учебнике: ${covered.takeLast(3).joinToString("; ") { "${it.number} ${it.title}" }}."
                    }
                    if (future.isNotEmpty()) {
                        out += "Ещё НЕ проходили (НЕ используй теоремы и методы из этих будущих глав): ${future.take(4).joinToString("; ") { "${it.number} ${it.title}" }}."
                    }
                } else if (prog.currentTopicText.isNotBlank()) {
                    out += "Сейчас в школе проходят тему: «${prog.currentTopicText}». Не используй материал, который ещё не проходили."
                }
            }
            val mats = materialsFor(target).take(3)
            if (mats.isNotEmpty()) {
                out += "Дополнительные материалы ученика: ${mats.joinToString("; ") { it.title }}."
            }
        }
        return out
    }

    /** Короткая 1–2 строчная сводка программы для общего системного промта в тетрадях. */
    fun promptSummaryLines(grade: Int): List<String> {
        val normalizedGrade = Prompts.effectiveMassGrade(grade)
        val mathSubj = primaryMathSubject(normalizedGrade)
        val prog = programFor(mathSubj, normalizedGrade)
        return if (prog.mode == ProgramMode.EXPERIMENTAL) {
            val title = prog.customTitle.ifBlank { "экспериментальная программа" }
            listOf("Программа (${mathSubj.title}): $title")
        } else {
            val focus = activeMathFocus(normalizedGrade)
            if (focus != null) {
                val (book, ch) = focus
                listOf("Учебник (${mathSubj.title}): ${primaryAuthorLabel(book)}, сейчас ${ch.number} «${ch.title}» (не используй будущие главы)")
            } else {
                val book = resolvedTextbook(mathSubj, normalizedGrade) ?: return emptyList()
                val topicSuffix = prog.currentTopicText.takeIf { it.isNotBlank() }?.let { ", тема «$it»" }.orEmpty()
                listOf("Учебник (${mathSubj.title}): ${primaryAuthorLabel(book)}$topicSuffix")
            }
        }
    }

    companion object {
        fun primaryAuthorLabel(book: CatalogTextbook): String {
            val surname = book.firstAuthorSurname
            return surname.ifBlank { book.subject.shortTitle }
        }

        fun gradeShortLabel(grade: Int): String = when (grade) {
            in 1..11 -> "$grade кл"
            12 -> "Вуз"
            13 -> "Для себя"
            else -> "9 кл"
        }

        fun gradeFullLabel(grade: Int): String = when (grade) {
            in 1..11 -> "$grade класс"
            12 -> "1 курс вуза"
            13 -> "самостоятельное обучение"
            else -> "9 класс"
        }
    }
}
