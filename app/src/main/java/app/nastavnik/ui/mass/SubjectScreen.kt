package app.nastavnik.ui.mass

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.ai.Prompts
import app.nastavnik.app
import app.nastavnik.learn.Curriculum
import app.nastavnik.learn.ProgramMode
import app.nastavnik.program.SchoolSubject
import app.nastavnik.ui.rememberImporters
import kotlinx.coroutines.launch

/**
 * Страница предмета (открывается по нажатию на обложку с «Книжной полки»):
 * учебник и его обложка, текущая тема/глава, действия (ДЗ, Объясни тему, Проверь себя, Живой график) и материалы.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SubjectScreen(
    subject: SchoolSubject,
    onBack: () -> Unit,
    onPickTextbook: () -> Unit,
    onOpenCoach: (SchoolSubject, String?, Uri?) -> Unit,
    onPracticeTopic: (String) -> Unit,
    onOpenLab: (String) -> Unit,
    onOpenMap: () -> Unit,
    onRunDiagnostic: () -> Unit,
    onOpenHomework: () -> Unit,
    onOpenNotebook: (Long) -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()
    val mc = MassColors.current

    val settings by remember { host.settings.flow() }.collectAsStateWithLifecycle(initialValue = host.settings.load())
    val progState by host.programs.flow.collectAsStateWithLifecycle()
    val coverRev by host.covers.revision.collectAsStateWithLifecycle()
    val grade = Prompts.effectiveMassGrade(settings.learnerGrade)

    val prog = remember(progState, subject, grade) { host.programs.programFor(subject, grade) }
    val book = remember(progState, subject, grade) { host.programs.resolvedTextbook(subject, grade) }
    val experimental = prog.mode == ProgramMode.EXPERIMENTAL
    val materials = remember(progState, subject) { host.programs.materialsFor(subject) }
    val hasUserCover = remember(coverRev, subject) { host.covers.hasUserCover(subject.id) }
    val shelfCount = remember(progState, grade) { host.programs.shelfSubjects(grade).size }

    val activeChapter = remember(book, prog) {
        if (!experimental && book != null && book.chapters.isNotEmpty()) {
            book.chapters[prog.currentChapter.coerceIn(0, book.chapters.lastIndex)]
        } else {
            null
        }
    }
    val activeTopicLabel = remember(prog, activeChapter) {
        when {
            prog.currentTopicText.isNotBlank() -> prog.currentTopicText
            activeChapter != null -> "${activeChapter.number} · ${activeChapter.title}"
            else -> ""
        }
    }

    val deterministicTopicId = remember(subject, grade, activeChapter) {
        if (!subject.isMathTrack || grade < 5) null
        else {
            activeChapter?.topicIds
                ?.mapNotNull { Curriculum.get(it) }
                ?.firstOrNull { it.generators.isNotEmpty() }
                ?.id
                ?: Curriculum.practiceTopicsForGrade(grade).firstOrNull()?.id
        }
    }

    val labId: String? = remember(subject, grade) {
        when (subject) {
            SchoolSubject.MATH -> "line"
            SchoolSubject.ALGEBRA -> if (grade >= 10) "exp_log" else "parabola"
            SchoolSubject.GEOMETRY -> "triangle"
            else -> null
        }
    }

    var menuOpen by remember { mutableStateOf(false) }
    var showChapterSheet by remember { mutableStateOf(false) }
    var showTopicDialog by remember { mutableStateOf(false) }
    var showCustomTitleDialog by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    // Импортер для фотографии собственной обложки
    val coverImporters = rememberImporters(
        onImages = { uris ->
            val first = uris.firstOrNull() ?: return@rememberImporters
            scope.launch {
                val ok = host.covers.saveUserCover(subject.id, first)
                statusMsg = if (ok) "Своя обложка сохранена!" else "Не удалось сохранить фото обложки."
            }
        },
        onPdf = { _ -> },
    )

    // Импортер для PDF учебника или фото конспекта
    val materialImporters = rememberImporters(
        onImages = { uris ->
            if (uris.isEmpty()) return@rememberImporters
            scope.launch {
                statusMsg = "Добавляю фото в конспект…"
                val nb = host.notebooks.importImages(uris)
                if (nb != null) {
                    host.programs.registerLessonMaterial(
                        subject = subject,
                        title = "Конспект · ${nb.title}",
                        kind = "photo",
                        notebookId = nb.id,
                    )
                    statusMsg = null
                    onOpenNotebook(nb.id)
                } else {
                    statusMsg = "Не получилось импортировать фото."
                }
            }
        },
        onPdf = { uri ->
            scope.launch {
                statusMsg = "Прикрепляю PDF учебника…"
                val res = host.programs.attachTextbookPdf(context, subject, uri)
                statusMsg = res.fold(
                    onSuccess = { "PDF «${it.title}» прикреплён к предмету!" },
                    onFailure = { it.message ?: "Не удалось открыть PDF." },
                )
            }
        },
    )

    MassScaffold(
        topBar = {
            MassTopBar(
                title = subject.title,
                onBack = onBack,
                actions = {
                    Box {
                        MassIconButton(R.drawable.ic_more, "Меню предмета", onClick = { menuOpen = true })
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Сменить учебник") },
                                onClick = {
                                    menuOpen = false
                                    onPickTextbook()
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(if (experimental) "Вернуться к учебнику ФПУ" else "Своя / экспериментальная программа")
                                },
                                onClick = {
                                    menuOpen = false
                                    if (experimental) {
                                        host.programs.setMode(subject, ProgramMode.TEXTBOOK, grade)
                                    } else {
                                        showCustomTitleDialog = true
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Сфоткать свою обложку") },
                                onClick = {
                                    menuOpen = false
                                    coverImporters.camera()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Выбрать обложку из галереи") },
                                onClick = {
                                    menuOpen = false
                                    coverImporters.gallery()
                                },
                            )
                            if (hasUserCover) {
                                DropdownMenuItem(
                                    text = { Text("Убрать свою обложку") },
                                    onClick = {
                                        menuOpen = false
                                        scope.launch { host.covers.deleteUserCover(subject.id) }
                                    },
                                )
                            }
                            if (shelfCount > 1) {
                                DropdownMenuItem(
                                    text = { Text("Убрать с полки", color = mc.red) },
                                    onClick = {
                                        menuOpen = false
                                        host.programs.removeFromShelf(subject, grade)
                                        onBack()
                                    },
                                )
                            }
                        }
                    }
                },
            )
        },
    ) {
        // 1. Шапка с обложкой 120.dp и метаданными учебника
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            TextbookCover(
                subject = subject,
                book = book,
                grade = grade,
                experimental = experimental,
                modifier = Modifier
                    .width(116.dp)
                    .clickable { coverImporters.camera() },
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (experimental) {
                        prog.customTitle.ifBlank { "Своя программа · ${subject.title}" }
                    } else {
                        book?.title ?: subject.title
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = mc.ink,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!experimental && book != null && book.authors.isNotBlank()) {
                    Text(
                        text = book.authors,
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.inkSoft,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (experimental) {
                        MetaBadge("Своя программа", mc.orangeSoft, mc.orangeEdge)
                    } else if (book != null) {
                        MetaBadge(book.gradeLabel, mc.surfaceAlt, mc.inkSoft)
                        if (book.inCurrentFpu) {
                            MetaBadge("ФПУ", mc.greenSoft, mc.greenEdge)
                        } else {
                            MetaBadge("Ранее в ФПУ", mc.surfaceAlt, mc.inkSoft)
                        }
                        if (book.level.isNotBlank()) {
                            MetaBadge(book.level, mc.blueSoft, mc.blueEdge)
                        }
                    }
                }
                Text(
                    text = "Сменить учебник →",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = mc.blue,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onPickTextbook)
                        .padding(vertical = 2.dp),
                )
            }
        }

        statusMsg?.let { msg ->
            Text(msg, style = MaterialTheme.typography.bodySmall, color = mc.blueEdge)
        }

        // 2. Карточка «Сейчас проходим»
        ChunkyCard(
            onClick = {
                if (!experimental && book != null && book.chapters.isNotEmpty()) {
                    showChapterSheet = true
                } else {
                    showTopicDialog = true
                }
            },
            backgroundColor = mc.surface,
            contentPadding = PaddingValues(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "СЕЙЧАС ПРОХОДИМ",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = mc.inkSoft,
                    )
                    Text(
                        text = activeTopicLabel.ifBlank { "Укажи текущую тему или параграф" },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (activeTopicLabel.isNotBlank()) mc.ink else mc.blue,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_chevron),
                    contentDescription = null,
                    tint = mc.inkSoft,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        // 3. Главные действия по предмету
        val topicPromptName = activeTopicLabel.ifBlank { subject.title }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ChunkyButton(
                text = "Помочь с ДЗ",
                onClick = { onOpenCoach(subject, null, null) },
                modifier = Modifier.fillMaxWidth(),
                color = mc.green,
                edgeColor = mc.greenEdge,
                icon = R.drawable.ic_camera,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ChunkyButton(
                    text = "Объясни тему",
                    onClick = {
                        onOpenCoach(
                            subject,
                            "Объясни тему «$topicPromptName» простыми словами по нашей программе: главная идея, 1 понятный пример и частая ошибка, а потом задай 1 короткий вопрос на проверку.",
                            null,
                        )
                    },
                    modifier = Modifier.weight(1f),
                    style = ChunkyStyle.Outline,
                    color = mc.blue,
                    textColor = mc.blueEdge,
                    icon = R.drawable.ic_bulb,
                )
                ChunkyButton(
                    text = "Проверь себя",
                    onClick = {
                        if (deterministicTopicId != null) {
                            onPracticeTopic(deterministicTopicId)
                        } else {
                            onOpenCoach(
                                subject,
                                "Проведи короткую самопроверку по теме «$topicPromptName» (3 вопроса по одному за раз, без готовых ответов).",
                                null,
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                    style = ChunkyStyle.Outline,
                    color = mc.orange,
                    textColor = mc.orangeEdge,
                    icon = R.drawable.ic_target,
                )
            }

            if (labId != null) {
                ChunkyButton(
                    text = "Живой график",
                    onClick = { onOpenLab(labId) },
                    modifier = Modifier.fillMaxWidth(),
                    style = ChunkyStyle.Outline,
                    color = mc.purple,
                    textColor = mc.purpleEdge,
                    icon = R.drawable.ic_axes,
                    minHeight = 48.dp,
                )
            }

            if (subject.isMathTrack) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ChunkyButton(
                        text = "Карта знаний",
                        onClick = onOpenMap,
                        modifier = Modifier.weight(1f),
                        style = ChunkyStyle.Outline,
                        color = mc.border,
                        textColor = mc.ink,
                        icon = R.drawable.ic_chart,
                        minHeight = 46.dp,
                    )
                    ChunkyButton(
                        text = "Пробелы",
                        onClick = onRunDiagnostic,
                        modifier = Modifier.weight(1f),
                        style = ChunkyStyle.Outline,
                        color = mc.border,
                        textColor = mc.ink,
                        icon = R.drawable.ic_sparkle,
                        minHeight = 46.dp,
                    )
                }
            }
        }

        // 4. Материалы: PDF учебника и фото уроков/конспектов
        ChunkyCard(contentPadding = PaddingValues(16.dp)) {
            Text(
                text = "Материалы",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = mc.ink,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ChunkyButton(
                    text = if (prog.pdfBookId.isNotBlank()) "Открыть PDF" else "Свой PDF",
                    onClick = {
                        if (prog.pdfBookId.isNotBlank()) onOpenHomework() else materialImporters.pdf()
                    },
                    modifier = Modifier.weight(1f),
                    style = ChunkyStyle.Outline,
                    color = mc.border,
                    textColor = mc.ink,
                    icon = R.drawable.ic_pdf,
                    minHeight = 46.dp,
                )
                ChunkyButton(
                    text = "Фото урока",
                    onClick = { materialImporters.camera() },
                    modifier = Modifier.weight(1f),
                    style = ChunkyStyle.Outline,
                    color = mc.border,
                    textColor = mc.ink,
                    icon = R.drawable.ic_camera,
                    minHeight = 46.dp,
                )
            }

            if (materials.isEmpty()) {
                Text(
                    text = "Можно прикрепить свой PDF учебника или фотки конспектов — Наставник учтёт их в разборе ДЗ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.inkSoft,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    materials.forEach { mat ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(mc.surfaceAlt)
                                .clickable {
                                    when {
                                        mat.notebookId != 0L -> onOpenNotebook(mat.notebookId)
                                        mat.pdfBookId.isNotBlank() -> onOpenHomework()
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                painter = painterResource(if (mat.kind == "photo") R.drawable.ic_image else R.drawable.ic_pdf),
                                contentDescription = null,
                                tint = mc.blue,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = mat.title,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = mc.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_trash),
                                contentDescription = "Удалить",
                                tint = mc.inkSoft,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { host.programs.removeMaterial(mat.id) },
                            )
                        }
                    }
                }
            }
        }
    }

    // Выбор главы для кураторских учебников
    if (showChapterSheet && book != null && book.chapters.isNotEmpty()) {
        ModalBottomSheet(
            onDismissRequest = { showChapterSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = mc.bg,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Какую главу сейчас проходите?",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = mc.ink,
                )
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    book.chapters.forEachIndexed { idx, ch ->
                        val selected = idx == prog.currentChapter && prog.currentTopicText.isBlank()
                        val shape = RoundedCornerShape(14.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(if (selected) mc.greenSoft else mc.surface)
                                .border(2.dp, if (selected) mc.green else mc.border, shape)
                                .clickable {
                                    host.programs.setCurrentChapter(subject, idx, grade)
                                    host.programs.setCurrentTopicText(subject, "")
                                    showChapterSheet = false
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = ch.number,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                                color = if (selected) mc.greenEdge else mc.blue,
                            )
                            Text(
                                text = ch.title,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = mc.ink,
                                modifier = Modifier.weight(1f),
                            )
                            if (selected) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = mc.greenEdge,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                ChunkyButton(
                    text = "Написать свою тему вручную",
                    onClick = {
                        showChapterSheet = false
                        showTopicDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    style = ChunkyStyle.Outline,
                    color = mc.border,
                    textColor = mc.ink,
                    minHeight = 46.dp,
                )
                Spacer(Modifier.height(6.dp))
            }
        }
    }

    // Ввод текущей темы вручную (для любого учебника ФПУ или своей программы)
    if (showTopicDialog) {
        var topicInput by remember(prog.currentTopicText) { mutableStateOf(prog.currentTopicText) }
        AlertDialog(
            onDismissRequest = { showTopicDialog = false },
            title = { Text("Текущая тема урока") },
            text = {
                OutlinedTextField(
                    value = topicInput,
                    onValueChange = { topicInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Например: § 14 · Теорема Пифагора") },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        host.programs.setCurrentTopicText(subject, topicInput)
                        showTopicDialog = false
                    },
                ) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(onClick = { showTopicDialog = false }) { Text("Отмена") }
            },
        )
    }

    // Переключение на свою / экспериментальную программу
    if (showCustomTitleDialog) {
        var titleInput by remember(prog.customTitle) { mutableStateOf(prog.customTitle) }
        AlertDialog(
            onDismissRequest = { showCustomTitleDialog = false },
            title = { Text("Своя программа") },
            text = {
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Например: Лицейский курс / конспекты") },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        host.programs.setExperimental(subject, titleInput)
                        showCustomTitleDialog = false
                    },
                ) { Text("Включить") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomTitleDialog = false }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun MetaBadge(text: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
            color = fg,
            maxLines = 1,
        )
    }
}
