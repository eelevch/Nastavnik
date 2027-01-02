package app.nastavnik.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.study.ReferenceBook
import app.nastavnik.study.ReferenceKind
import app.nastavnik.study.ReferenceLibrary
import kotlinx.coroutines.launch

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import app.nastavnik.ink.NotebookPdfExporter
import app.nastavnik.study.Homeworks
import kotlin.math.abs

/** Одна и та же полка в настройках и над тетрадью. В настройках можно сразу читать на весь экран. */
@Composable
internal fun ReferencePicker(
    selectedId: String? = null,
    onSelect: ((ReferenceBook) -> Unit)? = null,
    onRemoved: (ReferenceBook) -> Unit = {},
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val library = context.app.references
    val scope = rememberCoroutineScope()
    val revision by library.version.collectAsState()
    val homeworkRevision by Homeworks.version.collectAsState()
    var books by remember { mutableStateOf<List<ReferenceBook>?>(null) }
    var selected by rememberSaveable { mutableStateOf(selectedId) }
    var reading by rememberSaveable { mutableStateOf<String?>(null) }
    var changing by remember { mutableStateOf<ReferenceBook?>(null) }
    var removing by remember { mutableStateOf<ReferenceBook?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf(false) }
    var pageRefresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(revision, homeworkRevision) {
        if (busy == null) books = library.list()
    }
    fun add(uris: List<Uri>) {
        if (uris.isEmpty() || busy != null) return
        scope.launch {
            var first: ReferenceBook? = null
            val errors = mutableListOf<String>()
            try {
                for ((i, uri) in uris.withIndex()) {
                    busy = if (uris.size == 1) "Добавляю материал…" else "Добавляю ${i + 1} из ${uris.size}…"
                    library.importFile(uri)
                        .onSuccess { if (first == null) first = it.book }
                        .onFailure { errors += it.message ?: "Не удалось открыть файл" }
                }
                books = library.list()
                first?.let { selected = it.id }
                query = ""
                search = false
                problem = when {
                    errors.isEmpty() -> null
                    uris.size == 1 -> errors.first()
                    else -> "Не добавлено файлов — ${errors.size}. ${errors.first()}"
                }
            } finally {
                busy = null
            }
        }
    }

    val importers = rememberImporters(onImages = ::add, onPdf = { add(listOf(it)) })
    val documents = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { add(it) }
    val screen = LocalConfiguration.current
    val coverHeight = (screen.screenHeightDp * .33f).coerceIn(144f, 260f).dp
    val entries = books.orEmpty()
    val open = entries.firstOrNull { it.id == reading }
    if (open != null) {
        FullReferenceReader(open, onClose = { reading = null; pageRefresh++ })
    } else {
        Dialog(
            onDismissRequest = { if (busy == null) onClose() },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            val shape = RoundedCornerShape(30.dp)
            Column(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    .widthIn(max = 610.dp).fillMaxWidth()
                    .clip(shape).background(MaterialTheme.colorScheme.surface)
                    .verticalScroll(rememberScrollState()).padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Учебники", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Brand.Ink)
                        Text(
                            if (entries.isEmpty()) "Личная библиотека" else "В библиотеке · ${entries.size}",
                            color = Brand.InkSoft, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (entries.size > 3 || search) {
                        ReferenceIcon(R.drawable.ic_search, "Найти учебник", active = search) { search = !search; query = "" }
                    }
                    ReferenceIcon(R.drawable.ic_close, "Закрыть библиотеку", enabled = busy == null, onClick = onClose)
                }
                if (search) {
                    AppTextField(query, { query = it.take(100) }, "Название или предмет", Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp))
                }
                val results = remember(entries, query) {
                    entries.filter { it.title.contains(query.trim(), true) || it.subject?.contains(query.trim(), true) == true }
                }
                when {
                    busy != null || books == null -> {
                        Column(Modifier.fillMaxWidth().height(coverHeight), verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = Brand.Accent, modifier = Modifier.size(32.dp))
                            Spacer(Modifier.height(14.dp))
                            Text(busy ?: "Открываю библиотеку…", style = MaterialTheme.typography.bodyMedium, color = Brand.InkSoft)
                        }
                    }
                    entries.isEmpty() -> EmptyShelf(onSelect != null)
                    results.isEmpty() -> Text("Ничего не найдено", Modifier.padding(24.dp), color = Brand.InkSoft)
                    else -> key(results.map { it.id }, pageRefresh) {
                        BookCarousel(library, results, selected, coverHeight,
                            editing = onSelect != null,
                            onFocus = { selected = it.id },
                            onOpen = { book -> if (onSelect != null) onSelect(book) else reading = book.id },
                            onRename = { changing = it },
                            onRemove = { removing = it },
                        )
                    }
                }
                if (busy == null) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        fun pickFiles() {
                            runCatching { documents.launch(arrayOf("application/pdf", "image/*", "text/plain", "text/markdown")) }
                                .onFailure { problem = "На устройстве нет приложения для выбора файлов." }
                        }
                        SourceButton("Файлы", R.drawable.ic_pdf, Modifier.weight(1f), ::pickFiles)
                        SourceButton("Галерея", R.drawable.ic_image, Modifier.weight(1f), importers.gallery)
                        SourceButton("Камера", R.drawable.ic_camera, Modifier.weight(1f), importers.camera)
                    }
                    Text(
                        "PDF, фото, TXT и MD · Только на этом устройстве",
                        Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        color = Brand.InkSoft, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }

    changing?.let { book ->
        var name by rememberSaveable(book.id) { mutableStateOf(book.title) }
        AlertDialog(
            onDismissRequest = { changing = null },
            title = { Text("Название материала") },
            text = { AppTextField(name, { name = it.take(100) }, "Название", Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    changing = null
                    scope.launch {
                        if (!library.rename(book, name)) problem = "Не удалось сохранить название."
                        else query = ""
                    }
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { changing = null }) { Text("Отмена") } },
        )
    }
    removing?.let { book ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Убрать из библиотеки?") },
            text = { Text("Локальная копия «${book.title}» будет удалена. Исходный файл и записи в тетрадях сохранятся.") },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    scope.launch {
                        if (library.remove(book)) onRemoved(book)
                        else problem = "Не удалось удалить материал."
                    }
                }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Отмена") } },
        )
    }
    problem?.let { message ->
        AlertDialog(
            onDismissRequest = { problem = null }, title = { Text("Учебники") }, text = { Text(message) },
            confirmButton = { TextButton(onClick = { problem = null }) { Text("Понятно") } },
        )
    }
}

@Composable
private fun SourceButton(label: String, icon: Int, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Brand.AccentSoft)
            .clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 11.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(painterResource(icon), null, Modifier.size(21.dp), tint = Brand.Accent)
        Text(label, color = Brand.Ink, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EmptyShelf(editing: Boolean) {
    Box(Modifier.fillMaxWidth().height(154.dp), contentAlignment = Alignment.Center) {
        for (i in listOf(-1, 1, 0)) {
            Box(
                Modifier.offset(x = (i * 34).dp, y = (abs(i) * 7).dp)
                    .graphicsLayer { rotationZ = i * 14f }
                    .size(78.dp, 104.dp).shadow(7.dp, RoundedCornerShape(10.dp))
                    .background(if (i == 0) Brand.Accent else Brand.Paper)
                    .border(.75.dp, Brand.Line, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.align(Alignment.CenterStart).padding(start = 7.dp).fillMaxHeight().width(1.dp).background(Brand.Line))
                if (i == 0) Icon(painterResource(R.drawable.ic_book), null, Modifier.size(33.dp), tint = Brand.OnAccent)
            }
        }
    }
    Text("Добавьте первый учебник", color = Brand.Ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Text(
        if (editing) "Листайте страницы рядом с конспектом. Сверните учебник в значок в углу, когда нужен весь лист."
        else "Выберите файл или фотографию. Материал можно открыть рядом с записями в любой тетради.",
        color = Brand.InkSoft, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(max = 400.dp).padding(horizontal = 24.dp, vertical = 10.dp),
    )
}

@Composable
private fun BookCarousel(
    library: ReferenceLibrary,
    books: List<ReferenceBook>,
    selected: String?,
    height: Dp,
    editing: Boolean,
    onFocus: (ReferenceBook) -> Unit,
    onOpen: (ReferenceBook) -> Unit,
    onRename: (ReferenceBook) -> Unit,
    onRemove: (ReferenceBook) -> Unit,
) {
    if (books.isEmpty()) return
    val scope = rememberCoroutineScope()
    // Стартуем в центре повторяющейся последовательности. По краям возвращаемся
    // к той же книге в середине без видимой прокрутки и без копирования обложек.
    val cyclic = books.size >= 3
    val start = if (cyclic) books.size * 5 else 0
    val total = if (cyclic) books.size * 11 else books.size
    val lastPage = (total - 1).coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = (start + books.indexOfFirst { it.id == selected }.coerceAtLeast(0)).coerceIn(0, lastPage)) { total }
    val position = pager.currentPage.coerceIn(0, lastPage)
    val index = position % books.size
    val book = books[index]
    val current = library.currentPage(book)
    LaunchedEffect(pager.settledPage, books.size) {
        if (books.isEmpty()) return@LaunchedEffect
        val settled = pager.settledPage.coerceIn(0, lastPage)
        onFocus(books[settled % books.size])
        if (cyclic && (settled < books.size || settled >= total - books.size)) {
            pager.scrollToPage((start + settled % books.size).coerceIn(0, lastPage))
        }
    }
    fun go(page: Int) {
        scope.launch { pager.animateScrollToPage(page.coerceIn(0, lastPage)) }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = minOf(height * .73f, maxWidth * .54f)
        HorizontalPager(
            state = pager,
            pageSize = PageSize.Fixed(width),
            pageSpacing = 10.dp,
            key = { it },
            contentPadding = PaddingValues(horizontal = (maxWidth - width) / 2),
            modifier = Modifier.fillMaxWidth().height(height + 36.dp),
        ) { i ->
            val item = books[i % books.size]
            val cover by produceState<android.graphics.Bitmap?>(null, item.id) { value = library.cover(item) }
            val shape = RoundedCornerShape(topStart = 5.dp, bottomStart = 5.dp, topEnd = 14.dp, bottomEnd = 14.dp)
            Box(
                Modifier.size(width, height)
                    .graphicsLayer {
                        val delta = (pager.currentPage - i) + pager.currentPageOffsetFraction
                        val amount = abs(delta).coerceIn(0f, 1f)
                        scaleX = 1f - .17f * amount
                        scaleY = scaleX
                        alpha = 1f - .45f * amount
                        rotationY = -delta.coerceIn(-1f, 1f) * 13f
                        cameraDistance = 10f * density
                    }
                    .shadow(if (i == position) 9.dp else 3.dp, shape)
                    .background(Brand.Paper, shape)
                    .border(.75.dp, Brand.Line, shape)
                    .clickable { if (position == i) onOpen(item) else go(i) }
                    .semantics { contentDescription = "Обложка «${item.title}»" },
            ) {
                val bitmap = cover
                if (bitmap == null) {
                    Column(
                        Modifier.fillMaxSize().background(Brand.Accent).padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Icon(painterResource(if (item.kind == ReferenceKind.TEXT) R.drawable.ic_text else R.drawable.ic_book),
                            null, Modifier.size(26.dp), tint = Brand.OnAccent)
                        Text(item.title, maxLines = 4, overflow = TextOverflow.Ellipsis, color = Brand.OnAccent,
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Box(Modifier.fillMaxHeight().width(10.dp).background(androidx.compose.ui.graphics.Brush.horizontalGradient(
                    listOf(Color.Black.copy(.14f), Color.White.copy(.1f), Color.Black.copy(.09f), Color.Transparent))))
                if (item.pages > 1) {
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Brand.Line)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(((library.currentPage(item) + 1f) / item.pages.coerceAtLeast(1)).coerceIn(0f, 1f)).background(Brand.Accent))
                    }
                }
            }
        }
        if (books.size > 1) {
            Row(Modifier.fillMaxWidth().align(Alignment.Center).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween) {
                ReferenceIcon(R.drawable.ic_chevron_left, "Предыдущий учебник", enabled = position > 0) { go(position - 1) }
                ReferenceIcon(R.drawable.ic_chevron, "Следующий учебник", enabled = position + 1 < total) { go(position + 1) }
            }
        }
    }

    if (books.size > 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            val first = (index - 3).coerceIn(0, (books.size - 7).coerceAtLeast(0))
            repeat(minOf(7, books.size)) { dot ->
                val active = dot + first == index
                Box(Modifier.size(if (active) 17.dp else 5.dp, 5.dp).background(if (active) Brand.Accent else Brand.Line, CircleShape))
            }
        }
        Spacer(Modifier.height(9.dp))
    }
    Text(book.title, Modifier.padding(horizontal = 22.dp), style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, color = Brand.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
    val type = when (book.kind) {
        ReferenceKind.PDF -> "PDF"
        ReferenceKind.IMAGE -> "Фото"
        ReferenceKind.TEXT -> "Текст"
    }
    Text(
        buildString {
            append(type)
            if (book.pages > 1) append("  ·  стр. ${current + 1} из ${book.pages}")
            append("  ·  ${NotebookPdfExporter.formatSize(book.bytes)}")
            if (book.fromHomework) append("  ·  ДЗ · ${book.subject}")
        },
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall,
        color = Brand.InkSoft, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
    )
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        InkButton(if (editing) "Открыть рядом" else "Читать", Modifier.weight(1f), icon = R.drawable.ic_book) { onOpen(book) }
        if (!book.fromHomework) {
            ReferenceIcon(R.drawable.ic_pen, "Переименовать материал") { onRename(book) }
            ReferenceIcon(R.drawable.ic_trash, "Удалить материал") { onRemove(book) }
        }
    }
}

@Composable
internal fun ReferenceIcon(
    icon: Int,
    description: String,
    enabled: Boolean = true,
    active: Boolean = false,
    size: Dp = 40.dp,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(size).clip(CircleShape).background(if (active) Brand.Accent else Brand.Glass)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), description, Modifier.size(18.dp),
            tint = if (!enabled) Brand.InkSoft.copy(alpha = .35f) else if (active) Brand.OnAccent else Brand.Ink)
    }
}
