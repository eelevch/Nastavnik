package app.nastavnik.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.ink.InkPage
import app.nastavnik.ink.NotebookMeta
import app.nastavnik.ink.NotebookPdfExporter
import app.nastavnik.notes.NoteApps
import app.nastavnik.study.ruPlural
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Stable
class NotebookPdfExportState internal constructor(
    private val trigger: (suspend () -> Pair<NotebookMeta, List<InkPage>?>?) -> Unit,
) {
    /** Экспортировать закрытую тетрадь из списка (загрузит все страницы с диска). */
    fun exportMeta(meta: NotebookMeta) {
        trigger { meta to null }
    }

    /** Экспортировать уже загруженную тетрадь со списком страниц (например, в просмотре на телефоне). */
    fun exportPages(meta: NotebookMeta, pages: List<InkPage>) {
        val snap = NotebookPdfExporter.snapshotPages(pages)
        trigger { meta to snap }
    }

    /** Экспортировать открытую в редакторе тетрадь, предварительно сбросив несохранённые штрихи на диск. */
    fun exportController(ctl: NotebookController) {
        trigger { ctl.preparePdfExport() }
    }
}

/**
 * Контроллер и диалоги экспорта рукописного конспекта (тетради) в векторный PDF для версии «Сириус».
 * Автоматически сохраняет копию в `Documents/Конспекты/...`, а также позволяет сразу отправить PDF,
 * открыть его для просмотра или выбрать произвольную папку через системный диалог сохранения.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberNotebookPdfExporter(): NotebookPdfExportState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<NotebookPdfExporter.Result?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var actionNotice by remember { mutableStateOf<Pair<String, Tone>?>(null) }

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(NoteApps.MIME_PDF),
    ) { uri ->
        val res = result ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        res.file.inputStream().use { it.copyTo(out) }
                    } ?: error("Не удалось открыть выбранный файл для записи.")
                }
            }
            actionNotice = saved.fold(
                onSuccess = { "PDF сохранён в выбранную папку." to Tone.OK },
                onFailure = { "Не удалось сохранить: ${it.message ?: it.javaClass.simpleName}" to Tone.ERROR },
            )
        }
    }

    val state = remember(context, scope) {
        NotebookPdfExportState { loader ->
            if (busy) return@NotebookPdfExportState
            busy = true
            result = null
            errorMessage = null
            actionNotice = null
            scope.launch {
                try {
                    val loaded = loader() ?: error("Конспект ещё загружается.")
                    val exported = NotebookPdfExporter.export(
                        context = context,
                        notebooks = context.app.notebooks,
                        meta = loaded.first,
                        pagesSnapshot = loaded.second,
                        publishToDocuments = true,
                    )
                    result = exported
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Throwable) {
                    errorMessage = e.message ?: "Не удалось подготовить PDF-файл."
                } finally {
                    busy = false
                }
            }
        }
    }

    if (busy) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Готовлю PDF…") },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = Brand.Accent,
                        strokeWidth = 2.5.dp,
                    )
                    Text(
                        "Сохраняю готовые страницы конспекта в PDF…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {},
        )
    }

    errorMessage?.let { err ->
        AlertDialog(
            onDismissRequest = { errorMessage = null },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Не удалось создать PDF") },
            text = { StatusLine(err, Tone.ERROR) },
            confirmButton = {
                InkButton("Понятно") { errorMessage = null }
            },
        )
    }

    result?.let { res ->
        AlertDialog(
            onDismissRequest = {
                result = null
                actionNotice = null
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Конспект сохранён в PDF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val pagesWord = ruPlural(res.pageCount, "страница", "страницы", "страниц")
                    Text(
                        "«${res.title}» · ${res.pageCount} $pagesWord · ${NotebookPdfExporter.formatSize(res.sizeBytes)}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (res.publicPath != null) {
                        StatusLine("Сохранено в «${res.publicPath}»", Tone.OK)
                    } else if (res.publicError != null) {
                        StatusLine(res.publicError, Tone.INFO)
                    }
                    actionNotice?.let { (msg, tone) ->
                        StatusLine(msg, tone)
                    }
                    InkButton(
                        text = "Поделиться PDF",
                        modifier = Modifier.fillMaxWidth(),
                        icon = R.drawable.ic_share,
                    ) {
                        val outcome = NoteApps.shareFile(context, res.file, NoteApps.MIME_PDF, res.title)
                        if (outcome is NoteApps.Outcome.Failed) {
                            actionNotice = outcome.message to Tone.ERROR
                        }
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SoftButton(
                            text = "Открыть",
                            icon = R.drawable.ic_open,
                        ) {
                            val outcome = NoteApps.viewPdf(context, res.file)
                            if (outcome is NoteApps.Outcome.Failed) {
                                actionNotice = outcome.message to Tone.ERROR
                            }
                        }
                        SoftButton(
                            text = "Сохранить как…",
                            icon = R.drawable.ic_pdf,
                        ) {
                            runCatching { saveAsLauncher.launch(res.file.name) }
                                .onFailure { actionNotice = "На устройстве не найден файловый менеджер." to Tone.ERROR }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                SoftButton("Готово") {
                    result = null
                    actionNotice = null
                }
            },
        )
    }

    return state
}
