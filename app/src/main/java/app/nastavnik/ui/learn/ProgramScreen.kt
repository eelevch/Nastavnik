package app.nastavnik.ui.learn

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.learn.CourseMaterial
import app.nastavnik.learn.Curriculum
import app.nastavnik.learn.ProgramMode
import app.nastavnik.learn.ProgramRepo
import app.nastavnik.learn.TheoryCard
import app.nastavnik.learn.TopicTheory
import app.nastavnik.program.ProgramCatalog
import app.nastavnik.program.SchoolSubject
import app.nastavnik.study.Homeworks
import app.nastavnik.ui.Brand
import app.nastavnik.ui.FieldLabel
import app.nastavnik.ui.ScreenScaffold
import app.nastavnik.ui.SectionCard
import app.nastavnik.ui.Segmented
import app.nastavnik.ui.SoftButton
import app.nastavnik.ui.glass
import app.nastavnik.ui.rememberImporters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Экран «Моя программа и учебники»:
 * - выбор учебника ФПУ Минпросвещения РФ по всем школьным предметам (5–11 кл.) и отметка текущей главы
 *   (чтобы ИИ-наставник не использовал теоремы из будущих глав);
 * - прикрепление собственного PDF-учебника (сразу работает и в «Домашке»);
 * - режим экспериментальной / авторской программы с регулярной загрузкой фото доски, конспектов и PDF листков.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgramScreen(
    initialSubject: SchoolSubject? = null,
    onBack: () -> Unit,
    onOpenNotebook: (Long) -> Unit,
    onOpenHomework: () -> Unit,
    onPracticeTopic: (String) -> Unit,
    onOpenLab: (String) -> Unit,
    onOpenCoach: (SchoolSubject, String) -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()

    val settings by remember { host.settings.flow() }.collectAsStateWithLifecycle(initialValue = host.settings.load())
    val grade = settings.learnerGrade.let { if (it <= 0) 9 else it }
    val subjects = remember(grade) { SchoolSubject.forGrade(grade) }

    LaunchedEffect(grade) {
        host.programs.ensureDefaultsForGrade(grade)
    }

    val progState by host.programs.flow.collectAsStateWithLifecycle()

    var selectedSubjectId by rememberSaveable(initialSubject?.id, grade) {
        val def = initialSubject?.takeIf { it in subjects } ?: host.programs.primaryMathSubject(grade)
        mutableStateOf(def.id)
    }
    val selectedSubject = subjects.firstOrNull { it.id == selectedSubjectId } ?: subjects.first()
    val subjectProgram = remember(progState, selectedSubject, grade) {
        host.programs.programFor(selectedSubject, grade)
    }
    val subjectMaterials = remember(progState, selectedSubject) {
        progState.materials.filter { it.subjectId == selectedSubject.id }.sortedByDescending { it.addedAt }
    }

    var activeTheory by remember { mutableStateOf<TheoryCard?>(null) }
    var busy by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var customCourseInput by remember(selectedSubject.id, subjectProgram.customTitle) {
        mutableStateOf(subjectProgram.customTitle)
    }

    val textbookPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || busy) return@rememberLauncherForActivityResult
        busy = true
        errorMsg = null
        statusMsg = null
        scope.launch {
            try {
                val res = host.programs.attachTextbookPdf(context, selectedSubject, uri)
                res.onSuccess { book ->
                    statusMsg = "Прикреплён PDF «${book.title}» (${book.pages} стр.) — доступен и в Домашке."
                }.onFailure { e ->
                    errorMsg = e.message ?: "Не удалось прочитать PDF учебника"
                }
            } finally {
                busy = false
            }
        }
    }

    val materialImporters = rememberImporters(
        onImages = { uris ->
            if (busy || uris.isEmpty()) return@rememberImporters
            busy = true
            errorMsg = null
            statusMsg = null
            scope.launch {
                try {
                    val stamp = SimpleDateFormat("d MMM", Locale.forLanguageTag("ru")).format(Date())
                    val title = "${selectedSubject.shortTitle} · Конспект $stamp"
                    val meta = host.notebooks.importImages(uris, title = title)
                    if (meta != null) {
                        withContext(Dispatchers.IO) {
                            host.notebooks.store.saveMeta(meta.copy(subject = selectedSubject.title))
                        }
                        host.programs.registerLessonMaterial(
                            subject = selectedSubject,
                            title = title,
                            kind = "photo",
                            notebookId = meta.id,
                        )
                        statusMsg = "Добавлен конспект «$title» (${uris.size} стр.)"
                    } else {
                        errorMsg = "Не удалось импортировать снимки"
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    errorMsg = e.message ?: "Ошибка при загрузке фото"
                } finally {
                    busy = false
                }
            }
        },
        onPdf = { uri ->
            if (busy) return@rememberImporters
            busy = true
            errorMsg = null
            statusMsg = null
            scope.launch {
                try {
                    val rawName = host.notebooks.displayName(uri)?.removeSuffix(".pdf")?.ifBlank { null }
                    val stamp = SimpleDateFormat("d MMM", Locale.forLanguageTag("ru")).format(Date())
                    val title = rawName?.let { "${selectedSubject.shortTitle} · $it" } ?: "${selectedSubject.shortTitle} · Материал $stamp"
                    val meta = host.notebooks.importPdf(uri, title = title)
                    if (meta != null) {
                        withContext(Dispatchers.IO) {
                            host.notebooks.store.saveMeta(meta.copy(subject = selectedSubject.title))
                        }
                        host.programs.registerLessonMaterial(
                            subject = selectedSubject,
                            title = title,
                            kind = "pdf",
                            notebookId = meta.id,
                        )
                        statusMsg = "Добавлен материал «$title» (${meta.pages.size} стр.)"
                    } else {
                        errorMsg = "Не удалось прочитать PDF файл"
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    errorMsg = e.message ?: "Ошибка при загрузке PDF"
                } finally {
                    busy = false
                }
            }
        },
    )

    activeTheory?.let { card ->
        TheoryBottomSheet(
            card = card,
            onDismiss = { activeTheory = null },
            onOpenLab = onOpenLab,
            onPracticeTopic = onPracticeTopic,
        )
    }

    ScreenScaffold(title = "Моя программа · ${ProgramRepo.gradeShortLabel(grade)}", onBack = onBack) {
        Text(
            "Выбери учебник или свою программу по каждому предмету — Наставник будет помогать с ДЗ и объяснять темы строго теми методами, которые вы уже прошли в классе.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Горизонтальная лента предметов класса
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            subjects.forEach { subj ->
                val isSelected = subj.id == selectedSubject.id
                val subjProg = host.programs.programFor(subj, grade)
                val hasCustom = subjProg.mode == ProgramMode.EXPERIMENTAL ||
                    progState.materials.any { it.subjectId == subj.id }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (isSelected) Brand.Accent else Brand.Glass)
                        .border(1.dp, if (isSelected) Brand.Accent else Brand.Line, CircleShape)
                        .clickable {
                            selectedSubjectId = subj.id
                            statusMsg = null
                            errorMsg = null
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = subj.title,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isSelected) Brand.OnAccent else MaterialTheme.colorScheme.onSurface,
                    )
                    if (hasCustom) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) Brand.OnAccent else Brand.Ok),
                        )
                    }
                }
            }
        }

        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        statusMsg?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = Brand.Ok)
        }
        errorMsg?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = Brand.Error)
        }

        // Переключатель режима предмета: Учебник ФПУ / Своя или экспериментальная программа
        SectionCard(selectedSubject.title) {
            FieldLabel(
                text = "По чему учитесь в школе",
                hint = "В режиме учебника ФПУ отметь текущую главу. В экспериментальной программе — загружай фото и PDF с уроков.",
            )
            Segmented(
                options = listOf(
                    ProgramMode.TEXTBOOK to "Учебник ФПУ",
                    ProgramMode.EXPERIMENTAL to "Своя программа",
                ),
                selected = subjectProgram.mode,
            ) { mode ->
                host.programs.setMode(selectedSubject, mode, grade)
            }

            if (subjectProgram.mode == ProgramMode.EXPERIMENTAL) {
                OutlinedTextField(
                    value = customCourseInput,
                    onValueChange = {
                        customCourseInput = it
                        host.programs.setExperimental(selectedSubject, it)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Название курса или профиля") },
                    placeholder = { Text("Например: Физмат-лицей, Сириус, листки учителя") },
                )
            }
        }

        if (subjectProgram.mode == ProgramMode.TEXTBOOK) {
            val catalogBooks = remember(grade, selectedSubject) {
                ProgramCatalog.forGradeAndSubject(grade, selectedSubject)
            }
            val activeBook = remember(subjectProgram, catalogBooks, grade) {
                host.programs.resolvedTextbook(selectedSubject, grade) ?: catalogBooks.firstOrNull()
            }

            // Выбор учебника автора
            SectionCard("Учебник (${selectedSubject.shortTitle})") {
                catalogBooks.forEachIndexed { idx, book ->
                    if (idx > 0) HorizontalDivider(color = Brand.Line)
                    val isChosen = book.id == activeBook?.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isChosen) Brand.AccentSoft else Brand.Paper.copy(alpha = 0f))
                            .clickable { host.programs.selectTextbook(selectedSubject, book.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .border(2.dp, if (isChosen) Brand.Accent else Brand.InkSoft, CircleShape)
                                .background(if (isChosen) Brand.Accent else Brand.Paper.copy(alpha = 0f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isChosen) {
                                Icon(
                                    painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = Brand.OnAccent,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                book.title,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Text(
                                book.authors,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                HorizontalDivider(color = Brand.Line)

                val attachedBook = remember(subjectProgram.pdfBookId, progState) {
                    subjectProgram.pdfBookId.takeIf { it.isNotBlank() }?.let { Homeworks.book(context, it) }
                }
                if (attachedBook != null) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Brand.OkSoft)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_pdf), contentDescription = null, tint = Brand.Ok, modifier = Modifier.size(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text("PDF прикреплён: ${attachedBook.title}", style = MaterialTheme.typography.labelLarge, color = Brand.Ok)
                            Text("${attachedBook.pages} стр. · можно искать задачи по номеру в Домашке", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftButton("Открыть Домашку", Modifier.weight(1f), icon = R.drawable.ic_book, onClick = onOpenHomework)
                        SoftButton(
                            "Заменить PDF",
                            Modifier.weight(1f),
                            icon = R.drawable.ic_pdf,
                            onClick = { runCatching { textbookPdfLauncher.launch(arrayOf("application/pdf")) } },
                        )
                    }
                } else {
                    SoftButton(
                        text = "Прикрепить свой PDF этого учебника",
                        modifier = Modifier.fillMaxWidth(),
                        icon = R.drawable.ic_pdf,
                        onClick = { runCatching { textbookPdfLauncher.launch(arrayOf("application/pdf")) } },
                    )
                }
            }

            // Оглавление учебника и выбор текущей главы
            if (activeBook != null && activeBook.chapters.isNotEmpty()) {
                val currentIdx = subjectProgram.currentChapter.coerceIn(0, activeBook.chapters.lastIndex)
                SectionCard("Какую главу проходите сейчас") {
                    Text(
                        "Нажми на текущую главу. Наставник опирается на неё и предыдущие разделы, не забегая в будущие темы.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    activeBook.chapters.forEachIndexed { idx, ch ->
                        if (idx > 0) HorizontalDivider(color = Brand.Line)
                        val isCurrent = idx == currentIdx
                        val isCovered = idx < currentIdx
                        val badgeText = when {
                            isCurrent -> "Проходим сейчас"
                            isCovered -> "Пройдено"
                            else -> "Впереди"
                        }
                        val badgeBg = when {
                            isCurrent -> Brand.Accent
                            isCovered -> Brand.OkSoft
                            else -> Brand.Line
                        }
                        val badgeFg = when {
                            isCurrent -> Brand.OnAccent
                            isCovered -> Brand.Ok
                            else -> Brand.InkSoft
                        }

                        val practiceTopic = ch.topicIds
                            .mapNotNull { Curriculum.get(it) }
                            .firstOrNull { it.generators.isNotEmpty() }
                        val theoryCard = ch.topicIds.firstNotNullOfOrNull { TopicTheory.get(it) }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isCurrent) Brand.AccentSoft else Brand.Paper.copy(alpha = 0f))
                                .border(
                                    width = if (isCurrent) 1.2.dp else 0.dp,
                                    color = if (isCurrent) Brand.Accent else Brand.Paper.copy(alpha = 0f),
                                    shape = RoundedCornerShape(16.dp),
                                )
                                .clickable { host.programs.setCurrentChapter(selectedSubject, idx, grade) }
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    ch.number,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (isCurrent) Brand.Accent else Brand.InkSoft,
                                )
                                Box(
                                    Modifier
                                        .clip(CircleShape)
                                        .background(badgeBg)
                                        .padding(horizontal = 10.dp, vertical = 3.dp),
                                ) {
                                    Text(badgeText, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = badgeFg)
                                }
                            }
                            Text(
                                ch.title,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                            )

                            if (isCurrent || theoryCard != null || practiceTopic != null) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (theoryCard != null) {
                                        ChapterActionPill(R.drawable.ic_book, "Суть · 30 сек") {
                                            activeTheory = theoryCard
                                        }
                                    }
                                    if (practiceTopic != null) {
                                        ChapterActionPill(R.drawable.ic_target, "Тренировать") {
                                            onPracticeTopic(practiceTopic.id)
                                        }
                                    }
                                    if (isCurrent) {
                                        ChapterActionPill(R.drawable.ic_sparkle, "Разобрать ДЗ по главе") {
                                            host.programs.setCurrentChapter(selectedSubject, idx, grade)
                                            onOpenCoach(
                                                selectedSubject,
                                                "Помоги разобраться с задачей ДЗ по текущей главе (${ch.number} «${ch.title}», учебник ${ProgramRepo.primaryAuthorLabel(activeBook)}).",
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Загрузка материалов с уроков (и для экспериментальной программы, и как конспекты к обычному учебнику)
        SectionCard(
            if (subjectProgram.mode == ProgramMode.EXPERIMENTAL) {
                "Материалы экспериментального курса (${selectedSubject.shortTitle})"
            } else {
                "Материалы с уроков и распечатки (${selectedSubject.shortTitle})"
            },
        ) {
            Text(
                if (subjectProgram.mode == ProgramMode.EXPERIMENTAL) {
                    "Фотографируй доску, рабочие листки или загружай PDF после уроков — они сохраняются как тетради по предмету, на них можно писать решение и разбирать шаги с Наставником."
                } else {
                    "Если учитель дал свою распечатку или конспект на доске — сохрани сюда, чтобы решать и повторять всё в одном месте."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton(
                    text = "Камера",
                    modifier = Modifier.weight(1f),
                    icon = R.drawable.ic_camera,
                    onClick = { materialImporters.camera() },
                )
                SoftButton(
                    text = "Фото",
                    modifier = Modifier.weight(1f),
                    icon = R.drawable.ic_image,
                    onClick = { materialImporters.gallery() },
                )
            }
            SoftButton(
                text = "Загрузить PDF листка / конспекта",
                modifier = Modifier.fillMaxWidth(),
                icon = R.drawable.ic_pdf,
                onClick = { materialImporters.pdf() },
            )

            if (subjectMaterials.isNotEmpty()) {
                HorizontalDivider(color = Brand.Line)
                subjectMaterials.forEach { mat ->
                    MaterialRow(
                        material = mat,
                        onOpen = {
                            when {
                                mat.notebookId != 0L -> onOpenNotebook(mat.notebookId)
                                mat.pdfBookId.isNotBlank() -> onOpenHomework()
                            }
                        },
                        onDelete = { host.programs.removeMaterial(mat.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChapterActionPill(icon: Int, text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Brand.Glass)
            .border(1.dp, Brand.Line, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Brand.Accent, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = Brand.Accent)
    }
}

@Composable
private fun MaterialRow(
    material: CourseMaterial,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val icon = when (material.kind) {
        "pdf", "textbook_pdf" -> R.drawable.ic_pdf
        else -> R.drawable.ic_notebook
    }
    val dateStr = remember(material.addedAt) {
        SimpleDateFormat("d MMM, HH:mm", Locale.forLanguageTag("ru")).format(Date(material.addedAt))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Brand.Paper.copy(alpha = 0.6f))
            .clickable(onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Brand.Accent, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(material.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(dateStr, style = MaterialTheme.typography.labelSmall, color = Brand.InkSoft)
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            painterResource(R.drawable.ic_trash),
            contentDescription = "Убрать из списка",
            tint = Brand.InkSoft,
            modifier = Modifier
                .size(20.dp)
                .clickable(onClick = onDelete),
        )
    }
}
