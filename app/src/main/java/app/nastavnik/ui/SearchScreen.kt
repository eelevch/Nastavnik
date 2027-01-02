package app.nastavnik.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nastavnik.BuildConfig
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.notes.CleanNoteParser
import app.nastavnik.notes.NoteApps
import app.nastavnik.notes.NoteExport
import app.nastavnik.notes.NoteStorage
import app.nastavnik.notes.NotebookIndexRepo
import app.nastavnik.notes.Search
import app.nastavnik.study.NoteText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Найденное: откуда, заголовок, кусочек текста вокруг совпадения и что по нему сделать. */
private sealed interface Hit {
    val title: String
    val snippet: String
    val score: Int
    val full: String? get() = null

    data class Note(
        val id: Long,
        val pdfPath: String?,
        override val title: String,
        override val snippet: String,
        override val score: Int,
        override val full: String,
    ) : Hit
    data class Task(
        val conversationId: Long,
        override val title: String,
        override val snippet: String,
        override val score: Int,
        override val full: String,
    ) : Hit
    data class NotebookPage(
        val notebookId: Long,
        val pageId: Long,
        val pageNumber: Int,
        val subject: String,
        val hasAiSummary: Boolean,
        override val title: String,
        override val snippet: String,
        override val score: Int,
    ) : Hit
    data class Notebook(val id: Long, override val title: String, override val snippet: String, override val score: Int) : Hit
}

private enum class SearchScope(val label: String) {
    ALL("Все"),
    PAGES("Страницы"),
    NOTES("Чистовики"),
    TASKS("Задачи"),
    NOTEBOOKS("Тетради"),
}

/** Поиск по конспектам, разговорам с наставником, страницам рукописей и тетрадям. */
@Composable
fun SearchScreen(onBack: () -> Unit, onOpenNotebook: (Long) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<Hit>?>(null) }
    var activeScope by remember(query) { mutableStateOf(SearchScope.ALL) }
    var problem by remember(query) { mutableStateOf<String?>(null) }
    var opened by remember(query) { mutableStateOf<Hit?>(null) }
    var indexStats by remember { mutableStateOf<NotebookIndexRepo.IndexStats?>(null) }
    var indexingProgress by remember { mutableStateOf<String?>(null) }
    var indexingNote by remember { mutableStateOf<String?>(null) }
    var indexJob by remember { mutableStateOf<Job?>(null) }
    var refreshTick by remember { mutableStateOf(0) }

    LaunchedEffect(refreshTick) {
        if (!BuildConfig.MASS) {
            indexStats = runCatching { context.app.notebookIndex.stats() }.getOrNull()
        }
    }

    LaunchedEffect(query, refreshTick) {
        val words = Search.words(query)
        if (words.isEmpty()) {
            hits = null
            return@LaunchedEffect
        }
        delay(250) // печатают — не ищем на каждую букву
        hits = withContext(Dispatchers.IO) { find(context, words) }
    }

    ScreenScaffold(title = "Поиск", onBack = onBack) {
        AppTextField(
            query, { query = it }, "Что найти",
            placeholder = "Например: теорема Коши или производная",
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            trailingIcon = if (query.isNotEmpty()) {
                {
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable { query = "" }
                            .semantics { contentDescription = "Очистить поиск" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_close),
                            contentDescription = null,
                            tint = Brand.InkSoft,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            } else null,
        )
        if (!BuildConfig.MASS) {
            val st = indexStats
            val busy = indexJob?.isActive == true
            if (st != null && st.handwrittenPages > 0) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .glass(RoundedCornerShape(18.dp), 4.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "Смысловой индекс рукописи",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            indexingProgress
                                ?: indexingNote
                                ?: if (st.pendingAiPages == 0) {
                                    "Проиндексированы все ${st.aiIndexedPages} рукописных стр."
                                } else {
                                    "Готово ${st.aiIndexedPages} из ${st.handwrittenPages} стр. · ждёт ${st.pendingAiPages}"
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Brand.Accent)
                        Text(
                            "Стоп",
                            style = MaterialTheme.typography.labelMedium,
                            color = Brand.Error,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Brand.Error.copy(alpha = 0.1f))
                                .clickable {
                                    indexJob?.cancel()
                                    indexJob = null
                                    indexingProgress = null
                                    indexingNote = "Индексация остановлена"
                                    refreshTick++
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    } else if (st.pendingAiPages > 0) {
                        Text(
                            "Индексировать",
                            style = MaterialTheme.typography.labelMedium,
                            color = Brand.OnAccent,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Brand.Accent)
                                .clickable {
                                    indexingNote = null
                                    indexingProgress = "Подготовка…"
                                    indexJob = scope.launch {
                                        try {
                                            val res = context.app.notebookIndex.indexHandwritingWithAi { done, total, label ->
                                                indexingProgress = "$done / $total · $label"
                                            }
                                            indexingNote = when {
                                                res.error != null -> res.error
                                                res.indexedNow > 0 -> "Готово: добавлено ${res.indexedNow} стр."
                                                res.failed > 0 -> "Не удалось проиндексировать (${res.failed})"
                                                else -> "Все страницы уже в индексе"
                                            }
                                        } finally {
                                            indexingProgress = null
                                            indexJob = null
                                            refreshTick++
                                        }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
        problem?.let { StatusLine(it, Tone.ERROR) }
        val list = hits
        when {
            list == null -> Column(
                Modifier
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(22.dp), 6.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Сквозной поиск", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (BuildConfig.MASS) "Ищу по чистовикам, ответам наставника и тетрадям."
                    else "Ищу по чистовикам, ответам наставника, страницам конспектов (текст, закладки, вырезки, ИИ-индекс рукописи) и тетрадям.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            list.isEmpty() -> Column(
                Modifier
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(22.dp), 6.dp)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Ничего не нашлось", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Попробуй другое слово, часть формулы или проиндексируй рукопись в карточке выше.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> {
                val notes = list.filterIsInstance<Hit.Note>()
                val tasks = list.filterIsInstance<Hit.Task>()
                val nbPages = list.filterIsInstance<Hit.NotebookPage>()
                val notebooks = list.filterIsInstance<Hit.Notebook>()
                val groups = listOf(
                    Triple(SearchScope.NOTES, "Чистовики", notes),
                    Triple(SearchScope.TASKS, "Задачи с наставником", tasks),
                    Triple(SearchScope.PAGES, "Страницы конспектов", nbPages),
                    Triple(SearchScope.NOTEBOOKS, "Тетради", notebooks),
                ).filter { it.third.isNotEmpty() }

                if (!BuildConfig.MASS && groups.size > 1) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ChipButton("Все · ${list.size}", selected = activeScope == SearchScope.ALL) {
                            activeScope = SearchScope.ALL
                        }
                        groups.forEach { (sc, _, items) ->
                            ChipButton("${sc.label} · ${items.size}", selected = activeScope == sc) {
                                activeScope = sc
                            }
                        }
                    }
                }

                groups.filter { activeScope == SearchScope.ALL || it.first == activeScope }.forEach { (_, label, items) ->
                    SectionLabel("$label · ${items.size}")
                    items.forEach { h ->
                        val expanded = opened == h
                        HitRow(h, expanded = expanded) {
                            problem = null
                            if (h is Hit.NotebookPage) {
                                NotebookStart.set(h.notebookId, h.pageId)
                                onOpenNotebook(h.notebookId)
                                return@HitRow
                            }
                            if (h is Hit.Notebook) {
                                onOpenNotebook(h.id)
                                return@HitRow
                            }
                            if (h is Hit.Note && !expanded) {
                                val pdf = h.pdfPath?.let(::File)?.takeIf { it.isFile && it.length() > 0 }
                                if (pdf != null) {
                                    val result = NoteApps.viewPdf(context, pdf)
                                    if (result !is NoteApps.Outcome.Failed) return@HitRow
                                    problem = result.message
                                }
                            }
                            // Если PDF остался на другом устройстве, читаем сохранённый текст на месте.
                            opened = if (expanded) null else h
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HitRow(h: Hit, expanded: Boolean, onClick: () -> Unit) {
    val icon = when (h) {
        is Hit.Note -> R.drawable.ic_note
        is Hit.Task -> R.drawable.ic_history
        is Hit.NotebookPage -> if (h.hasAiSummary) R.drawable.ic_sparkle else R.drawable.ic_pages
        is Hit.Notebook -> R.drawable.ic_notebook
    }
    Row(
        Modifier
            .fillMaxWidth()
            .enter().glass(RoundedCornerShape(20.dp), 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IconBadge(icon, 38)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(h.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val full = h.full
            if (expanded && full != null) {
                MathText(full, 15)
            } else if (h.snippet.isNotBlank()) {
                Text(clean(h.snippet), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Выдержка без разметки: жирный, `$…$` и команды LaTeX — понятными символами. */
private fun clean(s: String): String = NoteExport.prettyTex(s.replace("**", "").replace("__", ""))
    .replace("$", "")
    .replace(Regex("\\\\([a-zA-Z]+)"), "$1")

/** Служебная разметка ответа наставника (@@ …, [[ГОТОВО]]) в поиске не нужна. */
private fun readable(text: String): String = text.lines()
    .filterNot { it.trimStart().startsWith("@@") }
    .joinToString("\n")
    .replace(Regex("\\[\\[[^\\]]*]]"), "")
    .trim()

private suspend fun find(context: Context, words: List<String>): List<Hit> {
    val app = context.app
    val out = ArrayList<Hit>()

    app.db.cleanNotes().observeAll().first().forEach { e ->
        val note = runCatching { CleanNoteParser.fromStoredJson(e.json) }.getOrNull() ?: return@forEach
        val title = NoteStorage.plainTitle(note.title).ifBlank { e.title }
        val text = NoteText.plain(note)
        val body = text + "\n" + note.subject
        if (Search.matches("$title\n$body", words)) {
            val content = text.removePrefix(note.title.trim()).trim().ifBlank { note.subject }
            out += Hit.Note(
                id = e.id,
                pdfPath = e.pdfPath,
                title = title,
                snippet = Search.snippet(content, words),
                score = Search.score(title, body, words) + 3,
                full = content.ifBlank { title },
            )
        }
    }

    val conversations = app.db.conversations().all().associateBy { it.id }
    app.db.messages().recent(MESSAGE_LIMIT)
        .groupBy { it.conversationId }
        .forEach { (cid, msgs) ->
            val c = conversations[cid] ?: return@forEach
            val text = msgs.sortedBy { it.id }.joinToString("\n\n") { readable(it.text) }
            if (Search.matches(c.title + "\n" + text, words)) {
                val hit = msgs.firstOrNull { Search.matches(readable(it.text), words) }?.let { readable(it.text) } ?: text
                out += Hit.Task(cid, c.title, Search.snippet(hit, words), Search.score(c.title, text, words), hit)
            }
        }

    if (!BuildConfig.MASS) {
        runCatching { app.notebookIndex.search(words) }.getOrDefault(emptyList()).forEach { ph ->
            val subjPrefix = if (ph.subject.isNotBlank()) "${ph.subject} · " else ""
            out += Hit.NotebookPage(
                notebookId = ph.notebookId,
                pageId = ph.pageId,
                pageNumber = ph.pageNumber,
                subject = ph.subject,
                hasAiSummary = ph.hasAiSummary,
                title = "${ph.notebookTitle} · стр. ${ph.pageNumber}",
                snippet = subjPrefix + ph.snippet,
                score = ph.score + 2,
            )
        }
    }

    app.notebooks.store.list().forEach { m ->
        if (Search.matches(m.title + "\n" + m.subject + "\n" + m.tasks.joinToString("\n") { it.task }, words)) {
            val tasks = m.tasks.joinToString(" · ") { it.task }
            out += Hit.Notebook(m.id, m.title, if (tasks.isBlank()) "${m.pages.size} стр." else Search.snippet(tasks, words), Search.score(m.title, tasks, words))
        }
    }

    return out.sortedByDescending { it.score }.take(MAX_HITS)
}

private const val MESSAGE_LIMIT = 4000
private const val MAX_HITS = 60
