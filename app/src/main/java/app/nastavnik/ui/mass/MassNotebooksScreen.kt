package app.nastavnik.ui.mass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.ink.NotebookMeta
import app.nastavnik.ink.Paper
import app.nastavnik.program.SchoolSubject
import app.nastavnik.study.ruPlural
import app.nastavnik.ui.dayLabel
import app.nastavnik.ui.rememberImporters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Экран вкладки «Тетради» для массовой редакции («Тихая полка»):
 * без двойных нижних отступов, с нейтральным описанием для телефона и планшета,
 * скелетонами загрузки, полноценным пустым состоянием и подтверждением удаления.
 */
@Composable
fun MassNotebooksScreen(
    resumeTick: Int,
    onOpen: (Long) -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val nbs = host.notebooks
    val scope = rememberCoroutineScope()
    val mc = MassColors.current

    var reload by remember { mutableIntStateOf(0) }
    var list by remember { mutableStateOf<List<NotebookMeta>?>(null) }
    var busyText by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var showCreateSheet by remember { mutableStateOf(false) }
    var showImportSheet by remember { mutableStateOf(false) }
    var notebookToRename by remember { mutableStateOf<NotebookMeta?>(null) }
    var notebookToDelete by remember { mutableStateOf<NotebookMeta?>(null) }

    LaunchedEffect(reload, resumeTick) {
        list = withContext(Dispatchers.IO) {
            nbs.store.list().sortedByDescending { it.updatedAt }
        }
    }

    val importers = rememberImporters(
        onImages = { uris ->
            if (uris.isEmpty()) return@rememberImporters
            scope.launch {
                busyText = "Готовлю страницы из фото…"
                errorText = null
                val meta = nbs.importImages(uris)
                busyText = null
                if (meta != null) onOpen(meta.id) else errorText = "Не получилось открыть выбранные фото."
            }
        },
        onPdf = { uri ->
            scope.launch {
                busyText = "Открываю PDF…"
                errorText = null
                val meta = nbs.importPdf(uri)
                busyText = null
                if (meta != null) onOpen(meta.id) else errorText = "Не удалось открыть PDF (возможно, файл защищён паролем)."
            }
        },
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(mc.bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Тетради",
                style = MaterialTheme.typography.headlineMedium,
                color = mc.ink,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MassButton(
                    text = "Новая тетрадь",
                    onClick = { showCreateSheet = true },
                    modifier = Modifier.weight(1f),
                    kind = MassButtonKind.Primary,
                    size = MassButtonSize.Medium,
                    icon = R.drawable.ic_plus,
                )
                MassButton(
                    text = "Импорт файла",
                    onClick = { showImportSheet = true },
                    modifier = Modifier.weight(1f),
                    kind = MassButtonKind.Secondary,
                    size = MassButtonSize.Medium,
                    icon = R.drawable.ic_pdf,
                )
            }

            busyText?.let { msg ->
                MassCard(
                    backgroundColor = mc.accentSoft,
                    borderColor = mc.accent.copy(alpha = 0.35f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = mc.accentText)
                }
            }

            errorText?.let { err ->
                MassErrorBox(message = err)
            }

            val items = list
            when {
                items == null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(3) {
                            MassSkeleton(height = 72.dp, cornerRadius = 12.dp)
                        }
                    }
                }
                items.isEmpty() -> {
                    MassEmptyState(
                        icon = R.drawable.ic_notebook,
                        title = "Тетрадей пока нет",
                        body = "Создай чистую тетрадь или импортируй фото конспекта и PDF — поверх страниц можно писать, выделять важное и просить подсказки у наставника.",
                        actionText = "Создать тетрадь",
                        onAction = { showCreateSheet = true },
                    )
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items.forEach { nb ->
                            MassNotebookRowCard(
                                meta = nb,
                                onOpen = { onOpen(nb.id) },
                                onRename = { notebookToRename = nb },
                                onDelete = { notebookToDelete = nb },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.navigationBarsPadding().height(92.dp))
        }
    }

    if (showCreateSheet) {
        MassSheet(
            onDismiss = { showCreateSheet = false },
            title = "Новая тетрадь",
        ) {
            Text(
                text = "Выбери разлиновку листа:",
                style = MaterialTheme.typography.bodySmall,
                color = mc.inkSoft,
            )
            Paper.entries.forEach { paper ->
                MassListRow(
                    title = paper.label,
                    subtitle = when (paper) {
                        Paper.GRID -> "Для математики, физики и черновиков"
                        Paper.LINED -> "Для русского языка, истории и конспектов"
                        Paper.DOTS -> "Для схем, графиков и заметок"
                        Paper.BLANK -> "Свободный лист без линий"
                    },
                    icon = R.drawable.ic_notebook,
                    onClick = {
                        showCreateSheet = false
                        scope.launch {
                            val (meta, _) = withContext(Dispatchers.IO) {
                                nbs.store.create(nbs.defaultTitle(), paper)
                            }
                            onOpen(meta.id)
                        }
                    },
                )
            }
        }
    }

    if (showImportSheet) {
        MassSheet(
            onDismiss = { showImportSheet = false },
            title = "Импорт в тетрадь",
        ) {
            MassListRow(
                title = "Сфотографировать страницу",
                subtitle = "Снимок листа тетради или учебника",
                icon = R.drawable.ic_camera,
                iconTint = mc.accentText,
                iconBg = mc.accentSoft,
                onClick = {
                    showImportSheet = false
                    importers.camera()
                },
            )
            MassListRow(
                title = "Выбрать фото из галереи",
                subtitle = "Можно выбрать сразу несколько страниц",
                icon = R.drawable.ic_image,
                onClick = {
                    showImportSheet = false
                    importers.gallery()
                },
            )
            MassListRow(
                title = "Открыть PDF-документ",
                subtitle = "Каждая страница PDF станет листом тетради",
                icon = R.drawable.ic_pdf,
                onClick = {
                    showImportSheet = false
                    importers.pdf()
                },
            )
        }
    }

    notebookToRename?.let { target ->
        var titleDraft by remember(target.id) { mutableStateOf(target.title) }
        MassDialog(
            onDismiss = { notebookToRename = null },
            title = "Название тетради",
            bodyContent = {
                MassTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    placeholder = "Например: Алгебра · классная работа",
                    onClear = { titleDraft = "" },
                )
            },
            confirmText = "Сохранить",
            onConfirm = {
                val nextTitle = titleDraft.trim().ifEmpty { target.title }
                notebookToRename = null
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { nbs.store.rename(target, nextTitle) } }
                    reload++
                }
            },
        )
    }

    notebookToDelete?.let { target ->
        MassDialog(
            onDismiss = { notebookToDelete = null },
            title = "Удалить тетрадь?",
            body = "Тетрадь «${target.title}» будет удалена со всеми страницами без возможности отмены.",
            confirmText = "Удалить",
            destructive = true,
            onConfirm = {
                val id = target.id
                notebookToDelete = null
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { nbs.store.delete(id) } }
                    reload++
                }
            },
        )
    }
}

@Composable
private fun MassNotebookRowCard(
    meta: NotebookMeta,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val mc = MassColors.current
    var menuOpen by remember { mutableStateOf(false) }
    val matchedSubj = remember(meta.subject) {
        SchoolSubject.entries.firstOrNull {
            it.title.equals(meta.subject.trim(), ignoreCase = true) ||
                it.shortTitle.equals(meta.subject.trim(), ignoreCase = true)
        }
    }
    val dotColor = if (matchedSubj != null) SubjectStyle.color(matchedSubj) else mc.accent
    val pagesCount = meta.pages.size.coerceAtLeast(1)
    val pagesLabel = ruPlural(pagesCount, "страница", "страницы", "страниц")
    val dateText = remember(meta.updatedAt) { dayLabel(meta.updatedAt) }
    val subtitle = buildList {
        if (meta.subject.isNotBlank()) add(meta.subject.trim())
        add("$pagesCount $pagesLabel")
        add(dateText)
    }.joinToString(" · ")

    MassCard(
        onClick = onOpen,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = meta.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = mc.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.inkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box {
                MassIconButton(
                    icon = R.drawable.ic_more,
                    contentDescription = "Действия с тетрадью",
                    bordered = false,
                    onClick = { menuOpen = true },
                )
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Переименовать") },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Удалить", color = mc.danger) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}
