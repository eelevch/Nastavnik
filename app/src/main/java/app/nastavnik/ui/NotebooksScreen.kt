package app.nastavnik.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.ink.NotebookMeta
import app.nastavnik.ink.PageDrawer
import app.nastavnik.ink.Paper
import app.nastavnik.study.ruPlural
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Все тетради: новая (с выбором бумаги), из фото, из PDF, и сетка тетрадей с превью первой страницы. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotebooksScreen(
    resumeTick: Int,
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
    readOnly: Boolean = false,
    showBack: Boolean = true,
    onSearch: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val nbs = context.app.notebooks
    val scope = rememberCoroutineScope()
    val compactDesign = Brand.compact
    var reload by remember { mutableIntStateOf(0) }
    var list by remember { mutableStateOf<List<NotebookMeta>?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var filterSubject by remember { mutableStateOf("Все") }
    var newNotebookSubject by remember { mutableStateOf("") }
    var showPaperPicker by remember { mutableStateOf(false) }
    var photoMenu by remember { mutableStateOf(false) }
    var infiniteDefault by remember { mutableStateOf(context.app.settings.defaultInfiniteCanvas()) }
    LaunchedEffect(reload, resumeTick) { list = withContext(nbs.disk) { nbs.store.list() } }

    val importers = rememberImporters(
        onImages = { uris ->
            scope.launch {
                busy = "Готовлю страницы из фото…"
                val m = nbs.importImages(uris)
                busy = null
                if (m != null) onOpen(m.id) else problem = "Не получилось открыть фото."
            }
        },
        onPdf = { uri ->
            scope.launch {
                busy = "Открываю PDF…"
                val m = nbs.importPdf(uri)
                busy = null
                if (m != null) onOpen(m.id) else problem = "Для записи поверх PDF выберите документ до ${app.nastavnik.ink.Notebooks.MAX_PDF_PAGES} страниц без пароля. Для чтения откройте «Учебники»."
            }
        },
    )

    val pdfExporter = rememberNotebookPdfExporter()
    ScreenScaffold(
        title = if (compactDesign) "" else if (readOnly) "Конспекты" else "Тетради",
        onBack = if (!compactDesign && showBack) onBack else null,
        maxWidth = if (compactDesign) 1040.dp else 760.dp,
    ) {
        val items = list
        if (compactDesign) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (showBack) RoundIconButton(R.drawable.ic_arrow_back, "Назад", onBack)
                Column(Modifier.weight(1f)) {
                    Text(if (readOnly) "Конспекты" else "Тетради", style = MaterialTheme.typography.headlineMedium)
                    if (items != null && items.isNotEmpty()) {
                        Text(
                            "${items.size} ${ruPlural(items.size, "тетрадь", "тетради", "тетрадей")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Brand.InkSoft,
                        )
                    }
                }
                if (onSearch != null) {
                    RoundIconButton(R.drawable.ic_search, "Поиск", onSearch)
                }
            }
        }

        if (items == null) return@ScreenScaffold
        val uniqueSubjects = remember(items) {
            items.map { it.subject.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        }

        if (readOnly) {
            // Телефон: тетради приходят с планшета — смотреть можно, писать стилусом — там.
            if (!compactDesign) {
                Text(
                    "Тетради с планшета — для просмотра в дороге. Пишут в них на планшете, сюда они приходят через синхронизацию.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (items.isEmpty()) {
                Text("Пока пусто. Подключи облако в настройках на обоих устройствах.", style = MaterialTheme.typography.titleSmall)
                return@ScreenScaffold
            }
            if (uniqueSubjects.isNotEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChipButton("Все · ${items.size}", selected = filterSubject == "Все") { filterSubject = "Все" }
                    uniqueSubjects.forEach { subj ->
                        val count = items.count { it.subject.trim() == subj }
                        ChipButton("$subj · $count", selected = filterSubject == subj) { filterSubject = subj }
                    }
                    val noSubjCount = items.count { it.subject.isBlank() }
                    if (noSubjCount > 0) {
                        ChipButton("Без предмета · $noSubjCount", selected = filterSubject == "Без предмета") {
                            filterSubject = "Без предмета"
                        }
                    }
                }
            }
            val filtered = remember(items, filterSubject) {
                when (filterSubject) {
                    "Все" -> items
                    "Без предмета" -> items.filter { it.subject.isBlank() }
                    else -> items.filter { it.subject.trim() == filterSubject }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                filtered.forEach { m ->
                    NotebookCard(
                        m = m,
                        onOpen = { onOpen(m.id) },
                        onChanged = { reload++ },
                        readOnly = true,
                        onExportPdf = { pdfExporter.exportMeta(m) },
                    )
                }
            }
            return@ScreenScaffold
        }

        if (compactDesign) {
            val expandCreation = showPaperPicker || items.isEmpty()
            Column(
                Modifier
                    .fillMaxWidth()
                    .glass()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    InkButton(
                        text = if (newNotebookSubject.isNotBlank()) "Новая · $newNotebookSubject" else "Новая тетрадь",
                        icon = R.drawable.ic_plus,
                    ) {
                        scope.launch {
                            val subj = newNotebookSubject.trim()
                            val (m, _) = withContext(Dispatchers.IO) {
                                nbs.store.create(nbs.defaultTitle(), Paper.GRID, subject = subj, infinite = infiniteDefault)
                            }
                            onOpen(m.id)
                        }
                    }
                    Box {
                        SoftButton("Фото", icon = R.drawable.ic_camera) { photoMenu = true }
                        DropdownMenu(
                            expanded = photoMenu,
                            onDismissRequest = { photoMenu = false },
                            containerColor = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                        ) {
                            DropdownMenuItem(
                                text = { Text("Сфотографировать") },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_camera), null, Modifier.size(18.dp), tint = Brand.Ink) },
                                onClick = { photoMenu = false; importers.camera() },
                            )
                            DropdownMenuItem(
                                text = { Text("Фото из галереи") },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_image), null, Modifier.size(18.dp), tint = Brand.Ink) },
                                onClick = { photoMenu = false; importers.gallery() },
                            )
                        }
                    }
                    SoftButton("PDF", icon = R.drawable.ic_pdf) { importers.pdf() }
                    if (items.isNotEmpty()) {
                        SoftButton(
                            text = if (showPaperPicker) "Скрыть бумагу" else "Бумага и холст",
                            icon = R.drawable.ic_notebook,
                        ) { showPaperPicker = !showPaperPicker }
                    }
                }
                AnimatedVisibility(
                    visible = expandCreation,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (items.isEmpty()) {
                            Text(
                                "Пиши стилусом на бумаге или поверх фото и PDF — наставник видит всю тетрадь и помогает по ходу решения.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Segmented(
                            options = listOf(false to "Лист A4", true to "Бесконечное полотно"),
                            selected = infiniteDefault,
                            onSelect = {
                                infiniteDefault = it
                                context.app.settings.setDefaultInfiniteCanvas(it)
                            },
                        )
                        if (uniqueSubjects.isNotEmpty()) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Предмет:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                ChipButton("Без предмета", selected = newNotebookSubject.isBlank()) { newNotebookSubject = "" }
                                uniqueSubjects.forEach { s ->
                                    ChipButton(s, selected = newNotebookSubject == s) { newNotebookSubject = s }
                                }
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Paper.entries.forEach { p ->
                                PaperChoice(p) {
                                    scope.launch {
                                        val subj = newNotebookSubject.trim()
                                        val (m, _) = withContext(Dispatchers.IO) {
                                            nbs.store.create(nbs.defaultTitle(), p, subject = subj, infinite = infiniteDefault)
                                        }
                                        onOpen(m.id)
                                    }
                                }
                            }
                        }
                    }
                }
                busy?.let { StatusLine(it, Tone.INFO) }
                problem?.let { StatusLine(it, Tone.ERROR) }
            }
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .glass()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("Новая тетрадь", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Пиши стилусом прямо здесь — наставник рядом и видит всю тетрадь. Или сфотографируй тетрадь с бумаги, " +
                        "или открой PDF: писать можно и поверх них.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (uniqueSubjects.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Группа:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ChipButton("Без группы", selected = newNotebookSubject.isBlank()) { newNotebookSubject = "" }
                        uniqueSubjects.forEach { s ->
                            ChipButton(s, selected = newNotebookSubject == s) { newNotebookSubject = s }
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Paper.entries.forEach { p ->
                        PaperChoice(p) {
                            scope.launch {
                                val subj = newNotebookSubject.trim()
                                val inf = context.app.settings.defaultInfiniteCanvas()
                                val (m, _) = withContext(Dispatchers.IO) { nbs.store.create(nbs.defaultTitle(), p, subject = subj, infinite = inf) }
                                onOpen(m.id)
                            }
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftButton("Сфотографировать", icon = R.drawable.ic_camera) { importers.camera() }
                    SoftButton("Фото из галереи", icon = R.drawable.ic_image) { importers.gallery() }
                    SoftButton("Открыть PDF", icon = R.drawable.ic_pdf) { importers.pdf() }
                }
                busy?.let { StatusLine(it, Tone.INFO) }
                problem?.let { StatusLine(it, Tone.ERROR) }
            }
        }

        if (items.isEmpty()) return@ScreenScaffold
        SectionLabel("Мои тетради")

        // Заметные интерактивные группы по предметам: чипы фильтрации с подсчётом конспектов
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = if (compactDesign) 2.dp else 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChipButton(if (compactDesign) "Все · ${items.size}" else "Все тетради · ${items.size}", selected = filterSubject == "Все") {
                filterSubject = "Все"
                newNotebookSubject = ""
            }
            uniqueSubjects.forEach { subj ->
                val count = items.count { it.subject.trim() == subj }
                ChipButton("$subj · $count", selected = filterSubject == subj) {
                    filterSubject = subj
                    newNotebookSubject = subj
                }
            }
            val noSubjCount = items.count { it.subject.isBlank() }
            if (uniqueSubjects.isNotEmpty() && noSubjCount > 0) {
                ChipButton("Без предмета · $noSubjCount", selected = filterSubject == "Без предмета") {
                    filterSubject = "Без предмета"
                    newNotebookSubject = ""
                }
            }
        }

        val filtered = remember(items, filterSubject) {
            when (filterSubject) {
                "Все" -> items
                "Без предмета" -> items.filter { it.subject.isBlank() }
                else -> items.filter { it.subject.trim() == filterSubject }
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            filtered.forEach { m ->
                NotebookCard(
                    m = m,
                    onOpen = { onOpen(m.id) },
                    onChanged = { reload++ },
                    existingSubjects = uniqueSubjects,
                    onExportPdf = { pdfExporter.exportMeta(m) },
                )
            }
        }
    }
}

/** Выбор бумаги: маленький листок с настоящей разлиновкой. */
@Composable
private fun PaperChoice(p: Paper, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    Column(
        Modifier
            .width(112.dp)
            .pressable(src)
            .clip(RoundedCornerShape(16.dp))
            .clickable(interactionSource = src, indication = ripple(), onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f / 1.414f)
                .glass(RoundedCornerShape(12.dp), 4.dp, strong = true)
                .border(0.8.dp, Brand.Line, RoundedCornerShape(12.dp)),
        ) { PaperPreview(p) }
        Text(p.label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun PaperPreview(p: Paper) {
    val line = Color(PageDrawer.RULE)
    val margin = Color(PageDrawer.MARGIN)
    Canvas(Modifier.fillMaxSize().padding(6.dp)) {
        if (size.width <= 1f || size.height <= 1f) return@Canvas
        val cell = (size.width / 10f).coerceAtLeast(2f)
        when (p) {
            Paper.GRID -> {
                var y = cell
                while (y < size.height) { drawLine(line, Offset(0f, y), Offset(size.width, y), 1f); y += cell }
                var x = cell
                while (x < size.width) { drawLine(line, Offset(x, 0f), Offset(x, size.height), 1f); x += cell }
                drawLine(margin, Offset(size.width - cell * 1.5f, 0f), Offset(size.width - cell * 1.5f, size.height), 1.5f)
            }
            Paper.LINED -> {
                var y = cell * 2
                while (y < size.height) { drawLine(line, Offset(0f, y), Offset(size.width, y), 1f); y += cell * 1.4f }
                drawLine(margin, Offset(cell * 1.6f, 0f), Offset(cell * 1.6f, size.height), 1.5f)
            }
            Paper.DOTS -> {
                var y = cell
                while (y < size.height) {
                    var x = cell
                    while (x < size.width) { drawCircle(Color(PageDrawer.DOT), 1.4f, Offset(x, y)); x += cell }
                    y += cell
                }
            }
            Paper.BLANK -> Unit
        }
    }
}

private val dateFmt: SimpleDateFormat
    get() = SimpleDateFormat("d MMM, HH:mm", Locale.forLanguageTag("ru"))

@Composable
private fun NotebookCard(
    m: NotebookMeta,
    onOpen: () -> Unit,
    onChanged: () -> Unit,
    readOnly: Boolean = false,
    existingSubjects: List<String> = emptyList(),
    onExportPdf: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val nbs = context.app.notebooks
    val scope = rememberCoroutineScope()
    val src = remember { MutableInteractionSource() }
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var choosingSubject by remember { mutableStateOf(false) }
    val thumb by produceState<ImageBitmap?>(null, m.id, m.updatedAt) {
        value = withContext(Dispatchers.IO) {
            val f = nbs.store.thumb(m.id)
            if (!f.exists()) runCatching { nbs.store.loadPages(m).firstOrNull()?.let { nbs.saveThumb(m, it) } }
            f.takeIf { it.exists() }?.let { runCatching { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }.getOrNull() }
        }
    }
    Column(
        Modifier
            .width(if (readOnly) 158.dp else 210.dp)
            .enter()
            .pressable(src)
            .glass(RoundedCornerShape(22.dp), 8.dp)
            .clickable(interactionSource = src, indication = ripple(), onClick = onOpen)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f / 1.2f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(PageDrawer.PAPER))
                .border(0.8.dp, Brand.Ink.copy(alpha = 0.1f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val t = thumb
            if (t != null) {
                Image(t, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
            } else {
                Icon(painterResource(R.drawable.ic_notebook), contentDescription = null, tint = Brand.Ink.copy(alpha = 0.3f), modifier = Modifier.size(36.dp))
            }
            if (m.audioTracks.isNotEmpty()) {
                Row(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .clip(CircleShape)
                        .background(Color(0xD90D1321))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_mic), contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
                    Text("${m.audioTracks.size}", style = MaterialTheme.typography.labelSmall, color = Color.White)
                }
            }
        }
        if (m.subject.isNotBlank()) {
            Text(
                m.subject,
                style = MaterialTheme.typography.labelSmall,
                color = Brand.Accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Brand.Accent.copy(alpha = 0.12f))
                    .then(if (!readOnly) Modifier.clickable { choosingSubject = true } else Modifier)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(m.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (Brand.compact) "${m.pages.size} стр. · ${dateFmt.format(Date(m.updatedAt))}"
                    else "${m.pages.size} ${ruPlural(m.pages.size, "страница", "страницы", "страниц")} · ${dateFmt.format(Date(m.updatedAt))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (!readOnly) Box {
                Box(Modifier.size(36.dp).clip(CircleShape).clickable { menu = true }, contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_more), contentDescription = "Действия с тетрадью", tint = Brand.Ink, modifier = Modifier.size(20.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(18.dp)) {
                    if (onExportPdf != null) {
                        DropdownMenuItem(text = { Text("Экспорт в PDF") }, onClick = { menu = false; onExportPdf() })
                    }
                    DropdownMenuItem(text = { Text(if (m.subject.isNotBlank()) "Группа: ${m.subject}" else "Добавить в группу…") }, onClick = { menu = false; choosingSubject = true })
                    DropdownMenuItem(text = { Text("Переименовать") }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text("Удалить") }, onClick = { menu = false; confirm = true })
                }
            } else if (onExportPdf != null) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable { onExportPdf() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_pdf),
                        contentDescription = "Экспорт в PDF",
                        tint = Brand.Ink,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
    if (choosingSubject) {
        var subjectText by remember { mutableStateOf(m.subject) }
        AlertDialog(
            onDismissRequest = { choosingSubject = false },
            title = { Text("Группа конспекта") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Выберите существующую группу или введите новую:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (existingSubjects.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ChipButton("Без группы", selected = subjectText.isBlank()) {
                                subjectText = ""
                            }
                            existingSubjects.forEach { s ->
                                ChipButton(s, selected = subjectText.trim() == s) {
                                    subjectText = s
                                }
                            }
                        }
                    }
                    AppTextField(subjectText, { subjectText = it }, "Название группы", placeholder = "Например: Физика, Матанализ")
                }
            },
            confirmButton = {
                InkButton("Сохранить") {
                    scope.launch {
                        withContext(Dispatchers.IO) { nbs.store.setSubject(m, subjectText) }
                        onChanged()
                    }
                    choosingSubject = false
                }
            },
            dismissButton = { SoftButton("Отмена") { choosingSubject = false } },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(28.dp),
        )
    }
    if (renaming) {
        var text by remember { mutableStateOf(m.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Название тетради") },
            text = { AppTextField(text, { text = it }, "Название") },
            confirmButton = {
                InkButton("Сохранить") {
                    scope.launch { withContext(Dispatchers.IO) { nbs.store.rename(m, text) }; onChanged() }
                    renaming = false
                }
            },
            dismissButton = { SoftButton("Отмена") { renaming = false } },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(28.dp),
        )
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Удалить тетрадь?") },
            text = { Text("«${m.title}» и все её страницы удалятся без возможности вернуть.", color = MaterialTheme.colorScheme.onSurfaceVariant) },
            confirmButton = {
                InkButton("Удалить", danger = true) {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            nbs.store.delete(m.id)
                            nbs.forget(m.id)
                            context.app.notebookIndex.deleteNotebook(m.id)
                        }
                        context.app.sync.soon()
                        onChanged()
                    }
                    confirm = false
                }
            },
            dismissButton = { SoftButton("Отмена") { confirm = false } },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(28.dp),
        )
    }
}
