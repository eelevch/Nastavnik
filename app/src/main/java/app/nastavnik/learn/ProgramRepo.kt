package app.nastavnik.learn

import android.content.Context
import android.net.Uri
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
    val customTitle: String = "",
    val pdfBookId: String = "",
)

@Serializable
data class ProgramState(
    val subjects: Map<String, SubjectProgram> = emptyMap(),
    val materials: List<CourseMaterial> = emptyList(),
)

/**
 * Локальное хранилище школьной программы ученика, выбранных учебников ФПУ, текущей главы
 * и регулярно загружаемых материалов экспериментального курса (`files/programs/state.json`).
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

    private fun readFromDisk(): ProgramState = runCatching {
        if (!stateFile.exists()) ProgramState()
        else json.decodeFromString(ProgramState.serializer(), stateFile.readText())
    }.getOrDefault(ProgramState())

    private fun update(transform: (ProgramState) -> ProgramState): ProgramState = synchronized(lock) {
        val next = transform(_flow.value)
        runCatching {
            stateFile.parentFile?.mkdirs()
            val tmp = File(stateFile.path + ".tmp")
            tmp.writeText(json.encodeToString(ProgramState.serializer(), next))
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
     * если они ещё не выбраны либо старый учебник не подходит к новому классу.
     */
    fun ensureDefaultsForGrade(grade: Int, experimentalAll: Boolean = false): ProgramState {
        val normalizedGrade = if (grade <= 0) 9 else grade
        return update { cur ->
            val nextSubjects = cur.subjects.toMutableMap()
            for (subj in SchoolSubject.forGrade(normalizedGrade)) {
                val existing = nextSubjects[subj.id]
                val defaultBook = ProgramCatalog.defaultTextbook(normalizedGrade, subj)
                when {
                    experimentalAll && existing == null -> {
                        nextSubjects[subj.id] = SubjectProgram(
                            subjectId = subj.id,
                            mode = ProgramMode.EXPERIMENTAL,
                            catalogBookId = defaultBook?.id.orEmpty(),
                        )
                    }
                    existing == null -> {
                        nextSubjects[subj.id] = SubjectProgram(
                            subjectId = subj.id,
                            mode = ProgramMode.TEXTBOOK,
                            catalogBookId = defaultBook?.id.orEmpty(),
                            currentChapter = 0,
                        )
                    }
                    existing.mode == ProgramMode.TEXTBOOK -> {
                        val book = ProgramCatalog.byId(existing.catalogBookId)
                        if (book == null || !book.matchesGrade(normalizedGrade)) {
                            nextSubjects[subj.id] = existing.copy(
                                catalogBookId = defaultBook?.id.orEmpty(),
                                currentChapter = 0,
                            )
                        }
                    }
                }
            }
            cur.copy(subjects = nextSubjects)
        }
    }

    /** Возвращает актуальную настройку предмета для класса [grade] с безопасным подбором учебника по умолчанию. */
    fun programFor(subject: SchoolSubject, grade: Int): SubjectProgram {
        val normalizedGrade = if (grade <= 0) 9 else grade
        val existing = _flow.value.subjects[subject.id]
        val fallbackBook = ProgramCatalog.defaultTextbook(normalizedGrade, subject)
        if (existing == null) {
            return SubjectProgram(
                subjectId = subject.id,
                mode = ProgramMode.TEXTBOOK,
                catalogBookId = fallbackBook?.id.orEmpty(),
                currentChapter = 0,
            )
        }
        if (existing.mode == ProgramMode.TEXTBOOK) {
            val chosen = ProgramCatalog.byId(existing.catalogBookId)
            if (chosen == null || !chosen.matchesGrade(normalizedGrade)) {
                return existing.copy(
                    catalogBookId = fallbackBook?.id.orEmpty(),
                    currentChapter = 0,
                )
            }
        }
        return existing
    }

    fun resolvedTextbook(subject: SchoolSubject, grade: Int): CatalogTextbook? {
        val prog = programFor(subject, grade)
        if (prog.mode != ProgramMode.TEXTBOOK) return null
        return ProgramCatalog.byId(prog.catalogBookId)
            ?: ProgramCatalog.defaultTextbook(if (grade <= 0) 9 else grade, subject)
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
            )
            cur.copy(subjects = cur.subjects + (subject.id to next))
        }
    }

    fun setMode(subject: SchoolSubject, mode: ProgramMode, grade: Int) {
        val normalizedGrade = if (grade <= 0) 9 else grade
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

    /** Главный математический предмет класса (5–6 → Математика, 7+ → Алгебра). */
    fun primaryMathSubject(grade: Int): SchoolSubject =
        if (grade in 5..6) SchoolSubject.MATH else SchoolSubject.ALGEBRA

    /** Активный математический учебник и текущая глава (если выбран режим учебника ФПУ). */
    fun activeMathFocus(grade: Int): Pair<CatalogTextbook, CatalogChapter>? {
        val normalizedGrade = if (grade <= 0) 9 else grade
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

    /** Короткая подпись для пилюли программы на главном экране («9 кл · Макарычев · Атанасян · Перышкин»). */
    fun shortProgramSummary(grade: Int): String {
        val normalizedGrade = if (grade <= 0) 9 else grade
        val gLabel = gradeShortLabel(normalizedGrade)
        val subjects = SchoolSubject.forGrade(normalizedGrade)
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
     * сообщает точный учебник, текущую главу и строго запрещает методы из ещё не пройденных глав.
     */
    fun promptContextFor(subject: SchoolSubject?, grade: Int): List<String> {
        val normalizedGrade = if (grade <= 0) 9 else grade
        val target = subject ?: primaryMathSubject(normalizedGrade)
        val prog = programFor(target, normalizedGrade)
        val out = ArrayList<String>(4)
        if (prog.mode == ProgramMode.EXPERIMENTAL) {
            val courseName = prog.customTitle.ifBlank { "экспериментальная / авторская программа" }
            out += "Программа ученика (${target.title}, ${gradeFullLabel(normalizedGrade)}): $courseName."
            val mats = materialsFor(target).take(5)
            if (mats.isNotEmpty()) {
                out += "Загруженные материалы ученика по курсу: ${mats.joinToString("; ") { it.title }}."
            }
            out += "Опирайся на уровень ${gradeFullLabel(normalizedGrade)} и материалы ученика, не забегай вперёд программы."
        } else {
            val book = resolvedTextbook(target, normalizedGrade)
            if (book != null && book.chapters.isNotEmpty()) {
                val idx = prog.currentChapter.coerceIn(0, book.chapters.lastIndex)
                val current = book.chapters[idx]
                val covered = book.chapters.take(idx)
                val future = book.chapters.drop(idx + 1)
                out += "Учебник ученика (${target.title}, ${gradeFullLabel(normalizedGrade)}): «${book.title}» (${book.authors})."
                out += "Сейчас в школе проходят: ${current.number} «${current.title}»."
                if (covered.isNotEmpty()) {
                    out += "Уже пройдено ранее в этом учебнике: ${covered.takeLast(3).joinToString("; ") { "${it.number} ${it.title}" }}."
                }
                if (future.isNotEmpty()) {
                    out += "Ещё НЕ проходили (НЕ используй теоремы и методы из этих будущих глав): ${future.take(4).joinToString("; ") { "${it.number} ${it.title}" }}."
                }
            }
        }
        return out
    }

    /** Короткая 1–2 строчная сводка программы для общего системного промта в тетрадях. */
    fun promptSummaryLines(grade: Int): List<String> {
        val normalizedGrade = if (grade <= 0) 9 else grade
        val mathSubj = primaryMathSubject(normalizedGrade)
        val prog = programFor(mathSubj, normalizedGrade)
        return if (prog.mode == ProgramMode.EXPERIMENTAL) {
            val title = prog.customTitle.ifBlank { "экспериментальная программа" }
            listOf("Программа (${mathSubj.title}): $title")
        } else {
            val focus = activeMathFocus(normalizedGrade) ?: return emptyList()
            val (book, ch) = focus
            listOf("Учебник (${mathSubj.title}): ${primaryAuthorLabel(book)}, сейчас ${ch.number} «${ch.title}» (не используй будущие главы)")
        }
    }

    companion object {
        fun primaryAuthorLabel(book: CatalogTextbook): String {
            val clean = book.authors
                .removePrefix("Под ред. ")
                .removePrefix("под ред. ")
                .trim()
            val firstAuthor = clean.substringBefore(',').trim()
            return firstAuthor.substringBefore(' ').ifBlank { book.subject.shortTitle }
        }

        fun gradeShortLabel(grade: Int): String = when (grade) {
            in 5..11 -> "$grade кл"
            12 -> "Вуз"
            13 -> "Для себя"
            else -> "9 кл"
        }

        fun gradeFullLabel(grade: Int): String = when (grade) {
            in 5..11 -> "$grade класс"
            12 -> "1 курс вуза"
            13 -> "самостоятельное обучение"
            else -> "9 класс"
        }
    }
}
