package app.nastavnik.ui.mass

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.ai.Prompts
import app.nastavnik.app
import app.nastavnik.learn.CourseMaterial
import app.nastavnik.learn.Curriculum
import app.nastavnik.learn.ProgramMode
import app.nastavnik.program.SchoolSubject
import app.nastavnik.study.Homeworks
import app.nastavnik.ui.rememberImporters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Страница предмета («Тихая полка»):
 * обложка и учебник, текущая тема/глава, одно главное действие «Разобрать задание» (с выбором камеры/фото/текста),
 * вторичные учебные сценарии и прикреплённые материалы курса (открываются как тетради).
 */
@Composable
fun SubjectScreen(
    subject: SchoolSubject,
    onBack: () -> Unit,
    onPickTextbook: () -> Unit,
    onOpenCoach: (SchoolSubject, String?, Uri?) -> Unit,
    onPracticeTopic: (String) -> Unit,
    onOpenLab: (String) -> Unit,
    onOpenMap: () -> Unit,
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

    val activeChapter = remember(book, prog, experimental) {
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

    var showCoverSheet by remember { mutableStateOf(false) }
    var showHomeworkSheet by remember { mutableStateOf(false) }
    var showChapterSheet by remember { mutableStateOf(false) }
    var showTopicDialog by remember { mutableStateOf(false) }
    var showCustomTitleDialog by remember { mutableStateOf(false) }
    var showAddMaterialSheet by remember { mutableStateOf(false) }
    var materialPendingDelete by remember { mutableStateOf<CourseMaterial?>(null) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    // Автоочистка статусного сообщения через 4 секунды (UI-21)
    LaunchedEffect(statusMsg) {
        if (statusMsg != null) {
            delay(4000L)
            statusMsg = null
        }
    }

    val coverImporters = rememberImporters(
        onImages = { uris ->
            val first = uris.firstOrNull() ?: return@rememberImporters
            scope.launch {
                val ok = host.covers.saveUserCover(subject.id, first)
                statusMsg = if (ok) "Обложка сохранена" else "Не удалось сохранить фото обложки"
            }
        },
        onPdf = { _ -> },
    )

    val homeworkImporters = rememberImporters(
        onImages = { uris ->
            val first = uris.firstOrNull() ?: return@rememberImporters
            scope.launch {
                val staged = stageCoachAttachment(context, first)
                if (staged != null) {
                    onOpenCoach(subject, null, staged)
                } else {
                    statusMsg = "Не удалось прочитать снимок"
                }
            }
        },
        onPdf = { _ -> },
    )

    val materialImporters = rememberImporters(
        onImages = { uris ->
            if (uris.isEmpty()) return@rememberImporters
            scope.launch {
                statusMsg = "Готовлю конспект из фото…"
                val nb = host.notebooks.importImages(uris)
                if (nb != null) {
                    withContext(Dispatchers.IO) {
                        host.programs.registerLessonMaterial(
                            subject = subject,
                            title = "Конспект · ${nb.title}",
                            kind = "photo",
                            notebookId = nb.id,
                        )
                    }
                    statusMsg = null
                    onOpenNotebook(nb.id)
                } else {
                    statusMsg = "Не получилось импортировать фото"
                }
            }
        },
        onPdf = { uri ->
            scope.launch {
                statusMsg = "Импортирую PDF в тетрадь…"
                val nb = host.notebooks.importPdf(uri)
                if (nb != null) {
                    withContext(Dispatchers.IO) {
                        host.programs.registerLessonMaterial(
                            subject = subject,
                            title = nb.title,
                            kind = "pdf",
                            notebookId = nb.id,
                        )
                    }
                    statusMsg = null
                    onOpenNotebook(nb.id)
                } else {
                    statusMsg = "Не удалось открыть PDF (возможно, файл защищён паролем)"
                }
            }
        },
    )

    val topicForPrompt = activeTopicLabel.ifBlank {
        if (!experimental && book != null) "текущая тема учебника «${book.title}»" else "текущая тема курса «${subject.title}»"
    }

    MassScaffold(
        topBar = {
            MassTopBar(
                title = subject.title,
                onBack = onBack,
                actions = {
                    MassIconButton(
                        icon = R.drawable.ic_more,
                        contentDescription = "Настройки учебника",
                        onClick = { showCoverSheet = true },
                    )
                },
            )
        },
    ) {
        // 1. Шапка учебника
        MassCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val coverInteraction = remember { MutableInteractionSource() }
                TextbookCover(
                    subject = subject,
                    book = book,
                    grade = grade,
                    experimental = experimental,
                    modifier = Modifier
                        .width(84.dp)
                        .clickable(
                            interactionSource = coverInteraction,
                            indication = ripple(),
                            role = Role.Button,
                            onClickLabel = "Настроить учебник или обложку",
                            onClick = { showCoverSheet = true },
                        ),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (experimental) {
                            prog.customTitle.ifBlank { "Своя программа · ${subject.title}" }
                        } else {
                            book?.title ?: subject.title
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = mc.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (experimental) {
                            "Обучение по конспектам и материалам урока"
                        } else {
                            book?.authors?.ifBlank { book.publisher } ?: "Федеральный перечень учебников"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.inkSoft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(mc.surfaceAlt)
                                .border(1.dp, mc.line, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = book?.gradeLabel ?: "$grade кл.",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.inkSoft,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button, onClick = onPickTextbook)
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Сменить учебник",
                            style = MaterialTheme.typography.labelLarge,
                            color = mc.accentText,
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron),
                            contentDescription = null,
                            tint = mc.accentText,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }

        statusMsg?.let { msg ->
            MassCard(
                backgroundColor = mc.accentSoft,
                borderColor = mc.accent.copy(alpha = 0.35f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.accentText,
                )
            }
        }

        // 2. Сейчас проходим
        MassListRow(
            title = "Сейчас проходим",
            subtitle = activeTopicLabel.ifBlank { "Указать главу или тему урока" },
            icon = R.drawable.ic_book,
            iconTint = mc.accentText,
            iconBg = mc.surfaceAlt,
            onClick = {
                if (!experimental && book != null && book.chapters.isNotEmpty()) {
                    showChapterSheet = true
                } else {
                    showTopicDialog = true
                }
            },
        )

        // 3. Единственная главная кнопка «Разобрать задание»
        MassButton(
            text = "Разобрать задание",
            onClick = { showHomeworkSheet = true },
            modifier = Modifier.fillMaxWidth(),
            kind = MassButtonKind.Primary,
            size = MassButtonSize.Large,
            icon = R.drawable.ic_camera,
        )

        // 4. Вторичные учебные действия (сгруппированная карточка Linear / Notion)
        MassGroupCard {
            MassGroupRow(
                title = "Объяснить тему",
                subtitle = "Коротко по учебнику + пример и задача на проверку",
                icon = R.drawable.ic_bulb,
                showDivider = true,
                onClick = {
                    val prompt = "Объясни мне тему «$topicForPrompt» простыми словами строго по нашей школьной программе: главная идея, один понятный пример и типичная ошибка. Потом задай один короткий вопрос на понимание."
                    onOpenCoach(subject, prompt, null)
                },
            )

            MassGroupRow(
                title = "Проверить себя",
                subtitle = if (deterministicTopicId != null) {
                    "Тренажёр с мгновенной проверкой без интернета"
                } else {
                    "Мини-опрос из 5 вопросов по текущей теме"
                },
                icon = R.drawable.ic_target,
                showDivider = labId != null || subject.isMathTrack,
                onClick = {
                    if (deterministicTopicId != null) {
                        onPracticeTopic(deterministicTopicId)
                    } else {
                        val prompt = "Задай мне 5 вопросов по теме «$topicForPrompt» по одному, проверяй ответы и коротко объясняй ошибки."
                        onOpenCoach(subject, prompt, null)
                    }
                },
            )

            if (labId != null) {
                MassGroupRow(
                    title = "Живой график",
                    subtitle = "Интерактивная модель функций и фигур",
                    icon = R.drawable.ic_axes,
                    showDivider = subject.isMathTrack,
                    onClick = { onOpenLab(labId) },
                )
            }

            if (subject.isMathTrack) {
                MassGroupRow(
                    title = "Карта знаний",
                    subtitle = "Освоенные темы и пробелы по математике",
                    icon = R.drawable.ic_chart,
                    showDivider = false,
                    onClick = onOpenMap,
                )
            }
        }

        // 5. Материалы курса
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MassSectionHeader(
                title = "Материалы",
                actionText = "Добавить",
                onAction = { showAddMaterialSheet = true },
            )
            if (materials.isEmpty()) {
                MassCard(
                    backgroundColor = mc.surface,
                    contentPadding = PaddingValues(16.dp),
                ) {
                    Text(
                        text = "Прикрепи PDF учебника или фото конспектов — они откроются как тетради, а наставник учтёт их при разборе ДЗ.",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.inkSoft,
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    materials.forEach { mat ->
                        MassListRow(
                            title = mat.title,
                            subtitle = if (mat.kind.contains("pdf")) "PDF-тетрадь" else "Конспект из фото",
                            icon = if (mat.kind.contains("pdf")) R.drawable.ic_pdf else R.drawable.ic_notebook,
                            iconTint = mc.accentText,
                            iconBg = mc.surfaceAlt,
                            onClick = {
                                if (mat.notebookId != 0L) {
                                    onOpenNotebook(mat.notebookId)
                                } else if (mat.pdfBookId.isNotBlank()) {
                                    scope.launch {
                                        val pdfFile = Homeworks.bookFile(context, mat.pdfBookId)
                                        if (pdfFile.exists()) {
                                            statusMsg = "Открываю PDF в тетради…"
                                            val nb = host.notebooks.importPdf(Uri.fromFile(pdfFile), mat.title)
                                            statusMsg = null
                                            if (nb != null) onOpenNotebook(nb.id)
                                            else statusMsg = "Не удалось открыть прикреплённый PDF"
                                        } else {
                                            statusMsg = "Файл PDF не найден на устройстве"
                                        }
                                    }
                                }
                            },
                            trailing = {
                                MassIconButton(
                                    icon = R.drawable.ic_trash,
                                    contentDescription = "Удалить материал",
                                    tint = mc.inkMuted,
                                    bordered = false,
                                    onClick = { materialPendingDelete = mat },
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    // Шит настройки обложки и учебника
    if (showCoverSheet) {
        MassSheet(
            onDismiss = { showCoverSheet = false },
            title = subject.title,
        ) {
            MassListRow(
                title = "Сменить учебник",
                subtitle = "Каталог ФПУ Минпросвещения РФ",
                icon = R.drawable.ic_book,
                onClick = {
                    showCoverSheet = false
                    onPickTextbook()
                },
            )
            MassListRow(
                title = "Сфотографировать обложку",
                icon = R.drawable.ic_camera,
                onClick = {
                    showCoverSheet = false
                    coverImporters.camera()
                },
            )
            MassListRow(
                title = "Выбрать обложку из галереи",
                icon = R.drawable.ic_image,
                onClick = {
                    showCoverSheet = false
                    coverImporters.gallery()
                },
            )
            if (hasUserCover) {
                MassListRow(
                    title = "Убрать свою обложку",
                    icon = R.drawable.ic_trash,
                    iconTint = mc.danger,
                    iconBg = mc.dangerSoft,
                    onClick = {
                        showCoverSheet = false
                        scope.launch {
                            host.covers.deleteUserCover(subject.id)
                            statusMsg = "Своя обложка удалена"
                        }
                    },
                )
            }
            MassListRow(
                title = if (experimental) "Вернуться к учебнику ФПУ" else "Своя программа (конспекты)",
                icon = R.drawable.ic_pen,
                onClick = {
                    showCoverSheet = false
                    if (experimental) {
                        host.programs.setMode(subject, ProgramMode.TEXTBOOK, grade)
                    } else {
                        showCustomTitleDialog = true
                    }
                },
            )
            if (shelfCount > 1) {
                MassListRow(
                    title = "Убрать предмет с полки",
                    icon = R.drawable.ic_close,
                    iconTint = mc.danger,
                    iconBg = mc.dangerSoft,
                    showChevron = false,
                    onClick = {
                        showCoverSheet = false
                        host.programs.removeFromShelf(subject, grade)
                        onBack()
                    },
                )
            }
        }
    }

    // Шит «Разобрать задание» (камера / галерея / текст)
    if (showHomeworkSheet) {
        MassSheet(
            onDismiss = { showHomeworkSheet = false },
            title = "Разобрать задание",
        ) {
            MassListRow(
                title = "Сфотографировать",
                subtitle = "Снять условие или черновик в тетради",
                icon = R.drawable.ic_camera,
                iconTint = mc.accentText,
                iconBg = mc.accentSoft,
                onClick = {
                    showHomeworkSheet = false
                    homeworkImporters.camera()
                },
            )
            MassListRow(
                title = "Выбрать фото",
                subtitle = "Загрузить снимок из галереи",
                icon = R.drawable.ic_image,
                onClick = {
                    showHomeworkSheet = false
                    homeworkImporters.gallery()
                },
            )
            MassListRow(
                title = "Написать текстом",
                subtitle = "Ввести условие или вопрос вручную",
                icon = R.drawable.ic_pen,
                onClick = {
                    showHomeworkSheet = false
                    onOpenCoach(subject, null, null)
                },
            )
        }
    }

    // Шит «Добавить материал»
    if (showAddMaterialSheet) {
        MassSheet(
            onDismiss = { showAddMaterialSheet = false },
            title = "Добавить материал",
        ) {
            MassListRow(
                title = "Сфотографировать конспект",
                icon = R.drawable.ic_camera,
                onClick = {
                    showAddMaterialSheet = false
                    materialImporters.camera()
                },
            )
            MassListRow(
                title = "Фото из галереи",
                icon = R.drawable.ic_image,
                onClick = {
                    showAddMaterialSheet = false
                    materialImporters.gallery()
                },
            )
            MassListRow(
                title = "Прикрепить PDF",
                subtitle = "Откроется как тетрадь с возможностью писать поверх страниц",
                icon = R.drawable.ic_pdf,
                onClick = {
                    showAddMaterialSheet = false
                    materialImporters.pdf()
                },
            )
        }
    }

    // Шит выбора главы учебника
    if (showChapterSheet && book != null && book.chapters.isNotEmpty()) {
        val currentIdx = prog.currentChapter.coerceIn(0, book.chapters.lastIndex)
        MassSheet(
            onDismiss = { showChapterSheet = false },
            title = "Какую главу сейчас проходите?",
            scrollable = false,
        ) {
            Text(
                text = "Наставник не использует формулы и теоремы из ещё не пройденных глав.",
                style = MaterialTheme.typography.bodySmall,
                color = mc.inkSoft,
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(book.chapters) { idx, ch ->
                    val isSelected = idx == currentIdx && prog.currentTopicText.isBlank()
                    val shape = RoundedCornerShape(10.dp)
                    val interaction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(shape)
                            .background(if (isSelected) mc.accentSoft else mc.surface)
                            .border(1.dp, if (isSelected) mc.accent else mc.line, shape)
                            .selectable(
                                selected = isSelected,
                                interactionSource = interaction,
                                indication = ripple(),
                                role = Role.RadioButton,
                                onClick = {
                                    scope.launch(Dispatchers.IO) {
                                        host.programs.setCurrentChapter(subject, idx, grade)
                                        host.programs.setCurrentTopicText(subject, "")
                                    }
                                    showChapterSheet = false
                                },
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = ch.number,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) mc.accentText else mc.inkMuted,
                            )
                            Text(
                                text = ch.title,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = mc.ink,
                            )
                        }
                        if (isSelected) {
                            Icon(
                                painter = painterResource(R.drawable.ic_check),
                                contentDescription = null,
                                tint = mc.accentText,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            MassButton(
                text = "Написать свою тему вручную",
                onClick = {
                    showChapterSheet = false
                    showTopicDialog = true
                },
                modifier = Modifier.fillMaxWidth(),
                kind = MassButtonKind.Outline,
                size = MassButtonSize.Medium,
            )
        }
    }

    if (showTopicDialog) {
        var topicDraft by remember(prog.currentTopicText) { mutableStateOf(prog.currentTopicText) }
        MassDialog(
            onDismiss = { showTopicDialog = false },
            title = "Текущая тема урока",
            bodyContent = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MassTextField(
                        value = topicDraft,
                        onValueChange = { topicDraft = it },
                        placeholder = "Например: § 14 · Теорема Пифагора",
                        onClear = { topicDraft = "" },
                    )
                }
            },
            confirmText = "Сохранить",
            onConfirm = {
                scope.launch(Dispatchers.IO) {
                    host.programs.setCurrentTopicText(subject, topicDraft)
                }
                showTopicDialog = false
            },
        )
    }

    if (showCustomTitleDialog) {
        var customDraft by remember(prog.customTitle) { mutableStateOf(prog.customTitle) }
        MassDialog(
            onDismiss = { showCustomTitleDialog = false },
            title = "Своя программа",
            bodyContent = {
                MassTextField(
                    value = customDraft,
                    onValueChange = { customDraft = it },
                    placeholder = "Например: Лицейский курс / конспекты",
                    onClear = { customDraft = "" },
                )
            },
            confirmText = "Включить",
            onConfirm = {
                scope.launch(Dispatchers.IO) {
                    host.programs.setExperimental(subject, customDraft)
                }
                showCustomTitleDialog = false
            },
        )
    }

    materialPendingDelete?.let { target ->
        MassDialog(
            onDismiss = { materialPendingDelete = null },
            title = "Удалить материал из предмета?",
            body = "Запись «${target.title}» уберётся со страницы предмета. Сама тетрадь в разделе «Тетради» сохранится.",
            confirmText = "Удалить",
            destructive = true,
            onConfirm = {
                val id = target.id
                materialPendingDelete = null
                scope.launch(Dispatchers.IO) {
                    host.programs.removeMaterial(id)
                }
            },
        )
    }
}
