package app.nastavnik.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.ink.NotebookMeta
import app.nastavnik.ink.Paper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MassHomeScreen(resumeTick: Int, go: (String) -> Unit, openNotebook: (Long) -> Unit) {
    val context = LocalContext.current
    val books = context.app.notebooks
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var mentorExpanded by remember { mutableStateOf(false) }
    var mentorTick by remember { mutableIntStateOf(0) }
    val recent by produceState<List<NotebookMeta>?>(null, resumeTick) {
        value = withContext(Dispatchers.IO) { books.store.list().take(5) }
    }
    fun openNew(create: suspend () -> NotebookMeta?) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val book = create()
                if (book != null) openNotebook(book.id) else error = "Не удалось открыть файл"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Не удалось создать тетрадь. Проверьте файл и свободное место."
            } finally {
                busy = false
            }
        }
    }
    val imports = rememberImporters(
        onImages = { uris -> openNew { books.importImages(uris) } },
        onPdf = { uri -> openNew { books.importPdf(uri) } },
    )
    ScreenScaffold(title = "", onBack = null) {
        Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 720.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Мои тетради", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                RoundIconButton(R.drawable.ic_search, "Поиск") { go(MainActivity.SCREEN_SEARCH) }
                RoundIconButton(R.drawable.ic_tune, "Настройки") { go(MainActivity.SCREEN_SETTINGS) }
            }
            InkButton("Новая тетрадь", Modifier.fillMaxWidth(), enabled = !busy, icon = R.drawable.ic_plus) {
                openNew { withContext(Dispatchers.IO) { books.store.create(books.defaultTitle(), Paper.GRID).first } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton("PDF", Modifier.weight(1f), icon = R.drawable.ic_pdf, onClick = imports.pdf)
                SoftButton("Фото", Modifier.weight(1f), icon = R.drawable.ic_image, onClick = imports.gallery)
                RoundIconButton(R.drawable.ic_camera, "Снять страницу", imports.camera)
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Недавние", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                LinkText("Все тетради") { go(MainActivity.SCREEN_NOTEBOOKS) }
            }
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.fillMaxWidth()) {
                    if (recent?.isEmpty() == true) Text("Здесь появятся ваши записи", Modifier.padding(20.dp))
                    recent.orEmpty().forEachIndexed { index, book ->
                        if (index > 0) HorizontalDivider()
                        Row(Modifier.fillMaxWidth().clickable { openNotebook(book.id) }.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            IconBadge(R.drawable.ic_notebook)
                            Text(book.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${book.pages.size} стр.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            SoftButton("История и чистовики", Modifier.fillMaxWidth(), icon = R.drawable.ic_history) { go(MainActivity.SCREEN_HISTORY) }
            LinkText(if (mentorExpanded) "Свернуть настройки наставника" else "Наставник поверх приложений") { mentorExpanded = !mentorExpanded }
            if (mentorExpanded) MentorStrip(resumeTick, mentorTick, Permissions.overlay(context)) { mentorTick++ }
        }
    }
}
