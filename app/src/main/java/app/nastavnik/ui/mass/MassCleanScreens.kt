package app.nastavnik.ui.mass

import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.data.CleanNoteEntity
import app.nastavnik.notes.CheatSheet
import app.nastavnik.notes.CleanNoteParser
import app.nastavnik.notes.CleanView
import app.nastavnik.notes.NoteApps
import app.nastavnik.notes.NoteStorage
import app.nastavnik.notes.PdfExporter
import app.nastavnik.session.CleanState
import app.nastavnik.study.ruPlural
import app.nastavnik.ui.ExportFormat
import app.nastavnik.ui.dayLabel
import app.nastavnik.ui.exportNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Экран «Чистовики (PDF)» массовой версии (Linear / Notion дизайн-система):
 * список всех оформленных PDF-конспектов из рукописных тетрадей, сборка единой шпаргалки к контрольной/экзамену,
 * экспорт в PDF / Markdown / LaTeX / Word и просмотр встроенного примера без нейросети.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MassCleanHistoryScreen(
    onBack: () -> Unit,
    onCleanReady: () -> Unit,
    onOpenExample: () -> Unit,
    onOpenNotebooks: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val db = host.db
    val scope = rememberCoroutineScope()
    val mc = MassColors.current

    val items by remember { db.cleanNotes().observeAll() }.collectAsStateWithLifecycle(initialValue = null)
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var toDelete by remember { mutableStateOf<CleanNoteEntity?>(null) }
    var toExport by remember { mutableStateOf<CleanNoteEntity?>(null) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.forLanguageTag("ru")) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(mc.bg)
            .statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            MassTopBar(
                title = "Чистовики",
                subtitle = "Оформленные PDF-конспекты из твоих тетрадей",
                onBack = onBack,
                actions = {
                    MassButton(
                        text = "Пример",
                        onClick = onOpenExample,
                        kind = MassButtonKind.Outline,
                        size = MassButtonSize.Medium,
                    )
                },
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 720.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            errorMsg?.let { err ->
                item("error") {
                    MassErrorBox(message = err)
                }
            }

            val list = items
            when {
                list == null -> {
                    items(3) {
                        MassSkeleton(height = 84.dp, cornerRadius = 12.dp)
                    }
                }
                list.isEmpty() -> {
                    item("empty") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            MassEmptyState(
                                icon = R.drawable.ic_note,
                                title = "Чистовиков пока нет",
                                body = "Открой любую тетрадь, разбери записи и нажми «Сделать чистовик» — рукописные страницы превратятся в аккуратный PDF с формулами, графиками и карточками повторения.",
                                actionText = "Открыть тетради",
                                onAction = onOpenNotebooks,
                            )
                            MassButton(
                                text = "Посмотреть пример чистовика",
                                onClick = onOpenExample,
                                modifier = Modifier.fillMaxWidth(),
                                kind = MassButtonKind.Outline,
                                icon = R.drawable.ic_open,
                            )
                        }
                    }
                }
                else -> {
                    item("cheatsheet") {
                        MassCheatSheetCard(notes = list, onReady = onCleanReady)
                    }
                    items(list, key = { it.id }) { note ->
                        val pdf = remember(note.pdfPath) { note.pdfPath?.let(::File)?.takeIf(File::exists) }
                        val pngs = remember(note.pngPaths) {
                            note.pngPaths.orEmpty().split("\n").filter { it.isNotBlank() }.map(::File).filter(File::exists)
                        }
                        val cardCount by remember(note.id) { db.cards().observeForNote(note.id) }.collectAsStateWithLifecycle(initialValue = 0)
                        val metaLine = buildList {
                            if (note.subject.isNotBlank()) add(note.subject)
                            add("${dayLabel(note.createdAt)}, ${timeFmt.format(Date(note.createdAt))}")
                            if (cardCount > 0) add("$cardCount ${ruPlural(cardCount, "карточка", "карточки", "карточек")}")
                        }.joinToString(" · ")

                        MassCard(contentPadding = PaddingValues(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(mc.surfaceAlt)
                                        .border(1.dp, mc.line, RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_note),
                                        contentDescription = null,
                                        tint = mc.inkSoft,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = note.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = mc.ink,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = metaLine,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = mc.inkSoft,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (pdf != null) {
                                    MassButton(
                                        text = "Открыть PDF",
                                        kind = MassButtonKind.Primary,
                                        size = MassButtonSize.Medium,
                                        onClick = {
                                            val r = NoteApps.viewPdf(context, pdf)
                                            errorMsg = (r as? NoteApps.Outcome.Failed)?.message
                                        },
                                    )
                                    MassButton(
                                        text = "Поделиться",
                                        kind = MassButtonKind.Outline,
                                        size = MassButtonSize.Medium,
                                        onClick = {
                                            val r = NoteApps.shareFile(context, pdf, "application/pdf", note.title)
                                            errorMsg = (r as? NoteApps.Outcome.Failed)?.message
                                        },
                                    )
                                }
                                if (pngs.isNotEmpty()) {
                                    MassButton(
                                        text = "Картинками",
                                        kind = MassButtonKind.Outline,
                                        size = MassButtonSize.Medium,
                                        onClick = {
                                            val r = NoteApps.sendImages(context, pngs, note.title)
                                            errorMsg = (r as? NoteApps.Outcome.Failed)?.message
                                        },
                                    )
                                }
                                MassButton(
                                    text = "Экспорт…",
                                    kind = MassButtonKind.Outline,
                                    size = MassButtonSize.Medium,
                                    onClick = { toExport = note },
                                )
                                MassButton(
                                    text = "Удалить",
                                    kind = MassButtonKind.Text,
                                    size = MassButtonSize.Medium,
                                    onClick = { toDelete = note },
                                )
                            }

                            if (pdf == null) {
                                Text(
                                    text = "Локальная копия очищена — экспортированный файл остаётся в «Документы/Конспекты».",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = mc.inkMuted,
                                )
                            }
                        }
                    }
                }
            }

            item("bottom_pad") {
                Spacer(Modifier.navigationBarsPadding().height(16.dp))
            }
        }
    }

    toExport?.let { note ->
        MassSheet(
            onDismiss = { toExport = null },
            title = "Экспорт конспекта",
        ) {
            MassGroupCard {
                ExportFormat.entries.forEachIndexed { idx, fmt ->
                    MassGroupRow(
                        title = fmt.label,
                        subtitle = fmt.hint,
                        showDivider = idx < ExportFormat.entries.lastIndex,
                        onClick = {
                            toExport = null
                            scope.launch {
                                val outcome = runCatching { exportNote(context, note, fmt) }
                                    .fold(
                                        onSuccess = { NoteApps.shareFile(context, it, fmt.mime, note.title) },
                                        onFailure = { NoteApps.Outcome.Failed("Не удалось экспортировать: ${it.message}") },
                                    )
                                errorMsg = (outcome as? NoteApps.Outcome.Failed)?.message
                            }
                        },
                    )
                }
            }
        }
    }

    toDelete?.let { note ->
        val cardCount by remember(note.id) { db.cards().observeForNote(note.id) }.collectAsStateWithLifecycle(initialValue = 0)
        val cardsNotice = if (cardCount > 0) {
            " Связанные карточки повторения ($cardCount) также будут удалены."
        } else {
            ""
        }
        MassDialog(
            onDismiss = { toDelete = null },
            title = "Удалить чистовик?",
            body = "«${note.title}» будет удалён из приложения.$cardsNotice Копия в папке «Документы/Конспекты» останется.",
            confirmText = "Удалить",
            destructive = true,
            onConfirm = {
                toDelete = null
                host.appScope.launch(Dispatchers.IO) {
                    db.cleanNotes().delete(note.id)
                    db.cards().deleteForNote(note.id)
                    note.pdfPath?.let(::File)?.parentFile?.deleteRecursively()
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MassCheatSheetCard(
    notes: List<CleanNoteEntity>,
    onReady: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mc = MassColors.current
    val subjects = remember(notes) { notes.map { it.subject.trim() }.filter { it.isNotEmpty() }.distinct() }
    var selectedSubject by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }

    MassCard(contentPadding = PaddingValues(16.dp)) {
        Text(
            text = "Шпаргалка к контрольной или экзамену",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = mc.ink,
        )
        Text(
            text = "Собирает все определения, теоремы и формулы из твоих чистовиков в один компактный PDF без запроса к ИИ.",
            style = MaterialTheme.typography.bodySmall,
            color = mc.inkSoft,
        )
        if (subjects.size > 1) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MassChip(
                    text = "Все предметы",
                    selected = selectedSubject == null,
                    onClick = { selectedSubject = null },
                )
                subjects.forEach { s ->
                    MassChip(
                        text = s.take(26),
                        selected = selectedSubject == s,
                        onClick = { selectedSubject = s },
                    )
                }
            }
        }
        problem?.let { err ->
            Text(text = err, style = MaterialTheme.typography.bodySmall, color = mc.warning)
        }
        MassButton(
            text = "Собрать шпаргалку",
            kind = MassButtonKind.Secondary,
            size = MassButtonSize.Medium,
            icon = R.drawable.ic_layers,
            onClick = {
                scope.launch {
                    val sheet = withContext(Dispatchers.Default) {
                        val parsed = notes.mapNotNull { runCatching { CleanNoteParser.fromStoredJson(it.json) }.getOrNull() }
                        val date = SimpleDateFormat("d MMMM yyyy", Locale.forLanguageTag("ru")).format(Date())
                        CheatSheet.build(parsed, date, selectedSubject)
                    }
                    if (sheet == null) {
                        problem = "В сохранённых чистовиках пока нет определений или формул для сборки шпаргалки."
                    } else {
                        problem = null
                        context.app.clean.preview(sheet)
                        onReady()
                    }
                }
            },
        )
    }
}

/**
 * Предпросмотр и сохранение чистовика в стиле массовой версии (без стеклянных карточек и без автоперехода в сторонние заметки).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MassCleanScreen(
    onClose: () -> Unit,
    onSettings: () -> Unit,
    onExample: () -> Unit,
) {
    val context = LocalContext.current
    val clean = context.app.clean
    val mc = MassColors.current
    val state by clean.state.collectAsStateWithLifecycle()
    var hostFrame by remember { mutableStateOf<FrameLayout?>(null) }
    var view by remember { mutableStateOf<CleanView?>(null) }
    var shownJson by remember { mutableStateOf<String?>(null) }
    val conversationId = remember { context.app.settings.load().activeConversationId }

    val s = state
    val json = when (s) {
        is CleanState.Preview -> s.json
        is CleanState.Saving -> s.json
        is CleanState.Saved -> s.json
        is CleanState.Failed -> s.json
        else -> null
    }
    val title = when (s) {
        is CleanState.Preview -> NoteStorage.plainTitle(s.note.title).ifBlank { "Чистовик" }
        is CleanState.Saving -> NoteStorage.plainTitle(s.note.title).ifBlank { "Чистовик" }
        is CleanState.Saved -> NoteStorage.plainTitle(s.note.title).ifBlank { "Чистовик" }
        is CleanState.Failed -> "Ошибка чистовика"
        is CleanState.Generating -> "Собираю чистовик…"
        else -> "Чистовик"
    }

    MassScaffold(
        scrollable = json == null,
        topBar = {
            MassTopBar(
                title = title,
                onBack = onClose,
            )
        },
    ) {
        if (s == CleanState.Idle) {
            MassCard(contentPadding = PaddingValues(18.dp)) {
                Text(
                    text = "Аккуратный конспект из твоих записей",
                    style = MaterialTheme.typography.titleLarge,
                    color = mc.ink,
                )
                Text(
                    text = "Наставник перепишет рукописные страницы начисто: заголовки, определения, формулы, шаги решения и графики, а ключевые определения сохранит в карточки повторения.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = mc.inkSoft,
                )
                HorizontalDivider(thickness = 1.dp, color = mc.line)
                listOf(
                    "1. Открой нужную тетрадь в разделе «Тетради» и нажми «Сделать чистовик».",
                    "2. Проверь предпросмотр оформленного конспекта с формулами и графиками.",
                    "3. Нажми «Сохранить» — готовый PDF появится в «Документы/Конспекты» и в разделе «Чистовики».",
                ).forEach { stepText ->
                    Text(
                        text = stepText,
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.ink,
                    )
                }
                MassButton(
                    text = "Посмотреть пример чистовика",
                    onClick = onExample,
                    modifier = Modifier.fillMaxWidth(),
                    kind = MassButtonKind.Primary,
                    icon = R.drawable.ic_open,
                )
            }
            return@MassScaffold
        }

        val message = when (s) {
            CleanState.Idle -> ""
            is CleanState.Collecting -> "Снимков: ${s.shots.size} из ${CleanState.MAX_SHOTS}. Нажми «Собрать чистовик» для оформления конспекта."
            is CleanState.Generating -> "Оформляю конспект по страницам (${s.shots.size}). Обычно это занимает до минуты." +
                if (s.retry) "\nПовторяю разбор структуры…" else ""
            is CleanState.Preview -> "Проверь вёрстку. «Сохранить» запишет PDF и изображения в «Документы/Конспекты» и добавит карточки в «Повторение»."
            is CleanState.Saving -> "Сохраняю PDF и изображения…"
            is CleanState.Saved -> s.sendMessage
            is CleanState.Failed -> s.message
        }

        MassCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (s is CleanState.Generating || s is CleanState.Saving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                        color = mc.accent,
                        trackColor = mc.line,
                    )
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (s is CleanState.Failed) mc.danger else mc.ink,
                    modifier = Modifier.weight(1f),
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (s) {
                    is CleanState.Collecting -> {
                        MassButton(
                            text = "Собрать чистовик",
                            enabled = s.shots.isNotEmpty() && !s.capturing,
                            kind = MassButtonKind.Primary,
                            size = MassButtonSize.Medium,
                            onClick = { clean.build() },
                        )
                        MassButton(
                            text = "Отмена",
                            kind = MassButtonKind.Outline,
                            size = MassButtonSize.Medium,
                            onClick = { clean.cancel(); onClose() },
                        )
                    }
                    is CleanState.Generating -> {
                        MassButton(
                            text = "Отмена",
                            kind = MassButtonKind.Outline,
                            size = MassButtonSize.Medium,
                            onClick = { clean.cancel(); onClose() },
                        )
                    }
                    is CleanState.Preview -> {
                        MassButton(
                            text = "Сохранить PDF",
                            enabled = hostFrame != null,
                            kind = MassButtonKind.Primary,
                            size = MassButtonSize.Medium,
                            onClick = { hostFrame?.let { clean.save(it, conversationId) } },
                        )
                        if (s.shots.isNotEmpty()) {
                            MassButton(
                                text = "Пересобрать",
                                kind = MassButtonKind.Outline,
                                size = MassButtonSize.Medium,
                                onClick = { clean.build() },
                            )
                        }
                        MassButton(
                            text = "Отмена",
                            kind = MassButtonKind.Text,
                            size = MassButtonSize.Medium,
                            onClick = { clean.cancel(); onClose() },
                        )
                    }
                    is CleanState.Saving -> {
                        MassButton(
                            text = "Сохраняю…",
                            enabled = false,
                            kind = MassButtonKind.Primary,
                            size = MassButtonSize.Medium,
                            onClick = {},
                        )
                    }
                    is CleanState.Saved -> {
                        MassButton(
                            text = "Открыть PDF",
                            kind = MassButtonKind.Primary,
                            size = MassButtonSize.Medium,
                            onClick = { NoteApps.viewPdf(context, s.pdf) },
                        )
                        MassButton(
                            text = "Поделиться PDF",
                            kind = MassButtonKind.Outline,
                            size = MassButtonSize.Medium,
                            onClick = { NoteApps.shareFile(context, s.pdf, "application/pdf", NoteStorage.plainTitle(s.note.title)) },
                        )
                        if (s.pngs.isNotEmpty()) {
                            MassButton(
                                text = "Картинками",
                                kind = MassButtonKind.Outline,
                                size = MassButtonSize.Medium,
                                onClick = { clean.sendPngs() },
                            )
                        }
                        MassButton(
                            text = "Готово",
                            kind = MassButtonKind.Text,
                            size = MassButtonSize.Medium,
                            onClick = { clean.cancel(); onClose() },
                        )
                    }
                    is CleanState.Failed -> {
                        if (s.shots.isNotEmpty()) {
                            MassButton(
                                text = "Пересобрать",
                                kind = MassButtonKind.Primary,
                                size = MassButtonSize.Medium,
                                onClick = { clean.build() },
                            )
                        }
                        if (s.note != null) {
                            MassButton(
                                text = "К предпросмотру",
                                kind = MassButtonKind.Outline,
                                size = MassButtonSize.Medium,
                                onClick = { clean.backToPreview() },
                            )
                        }
                        if (s.needsSettings) {
                            MassButton(
                                text = "Настройки ИИ",
                                kind = MassButtonKind.Outline,
                                size = MassButtonSize.Medium,
                                onClick = onSettings,
                            )
                        }
                        MassButton(
                            text = "Закрыть",
                            kind = MassButtonKind.Text,
                            size = MassButtonSize.Medium,
                            onClick = { clean.cancel(); onClose() },
                        )
                    }
                    CleanState.Idle -> Unit
                }
            }
        }

        if (json != null) {
            val previewShape = RoundedCornerShape(12.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(previewShape)
                    .background(mc.surface)
                    .border(1.dp, mc.line, previewShape)
                    .clipToBounds(),
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        FrameLayout(ctx).also { frame ->
                            runCatching {
                                val web = WebView(ctx)
                                frame.addView(
                                    web,
                                    FrameLayout.LayoutParams(
                                        FrameLayout.LayoutParams.MATCH_PARENT,
                                        FrameLayout.LayoutParams.MATCH_PARENT,
                                    ),
                                )
                                view = CleanView(web, "preview")
                                frame.tag = web
                            }
                            hostFrame = frame
                        }
                    },
                    onRelease = { frame ->
                        (frame.tag as? WebView)?.let { runCatching { it.destroy() } }
                        frame.tag = null
                    },
                    update = {
                        if (shownJson != json) {
                            shownJson = json
                            view?.show(json)
                        }
                    },
                )
            }
        }
    }
}

/**
 * Встроенный пример чистовика (формулы, таблицы, график функции + проверка экспорта в PDF) в дизайне массовой версии.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MassCleanTestScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mc = MassColors.current
    val json = remember {
        val raw = context.assets.open("sample_note.json").bufferedReader().use { it.readText() }
        CleanNoteParser.toJson(CleanNoteParser.parse(raw))
    }
    var status by remember { mutableStateOf("Так выглядит чистовик: формулы, определения и график строятся локально без запроса к ИИ.") }
    var isError by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var lastPdf by remember { mutableStateOf<File?>(null) }
    var hostFrame by remember { mutableStateOf<FrameLayout?>(null) }

    MassScaffold(
        scrollable = false,
        topBar = {
            MassTopBar(
                title = "Пример чистовика",
                onBack = onBack,
            )
        },
    ) {
        MassCard(contentPadding = PaddingValues(14.dp)) {
            Text(
                text = status,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) mc.danger else mc.inkSoft,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MassButton(
                    text = if (busy) "Создаю PDF…" else "Сохранить в PDF",
                    enabled = !busy && hostFrame != null,
                    kind = MassButtonKind.Primary,
                    size = MassButtonSize.Medium,
                    onClick = {
                        val h = hostFrame ?: return@MassButton
                        busy = true
                        isError = false
                        status = "Создаю PDF-документ…"
                        scope.launch {
                            try {
                                val storage = NoteStorage(context)
                                val result = PdfExporter(context).export(h, json, storage.newWorkDir())
                                lastPdf = result.pdf
                                val note = CleanNoteParser.fromStoredJson(json)
                                val published = withContext(Dispatchers.IO) {
                                    storage.publish(result.pdf, result.pngs, "Пример", NoteStorage.plainTitle(note.title))
                                }
                                status = "Готово: страниц ${result.pageCount}, размер ${result.pdf.length() / 1024} КБ. " +
                                    (published.publicPath ?: published.error ?: "")
                                isError = false
                            } catch (e: Throwable) {
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                status = "Не удалось создать PDF: ${e.message ?: e.javaClass.simpleName}"
                                isError = true
                            }
                            busy = false
                        }
                    },
                )
                if (lastPdf != null) {
                    MassButton(
                        text = "Открыть PDF",
                        kind = MassButtonKind.Outline,
                        size = MassButtonSize.Medium,
                        onClick = { lastPdf?.let { NoteApps.viewPdf(context, it) } },
                    )
                    MassButton(
                        text = "Поделиться",
                        kind = MassButtonKind.Outline,
                        size = MassButtonSize.Medium,
                        onClick = {
                            lastPdf?.let { pdf ->
                                val r = NoteApps.shareFile(context, pdf, "application/pdf", "Пример чистовика")
                                if (r is NoteApps.Outcome.Failed) {
                                    status = r.message
                                    isError = true
                                }
                            }
                        },
                    )
                }
            }
        }

        val previewShape = RoundedCornerShape(12.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(previewShape)
                .background(mc.surface)
                .border(1.dp, mc.line, previewShape)
                .clipToBounds(),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    FrameLayout(ctx).also { frame ->
                        runCatching {
                            val web = WebView(ctx)
                            frame.addView(
                                web,
                                FrameLayout.LayoutParams(
                                    FrameLayout.LayoutParams.MATCH_PARENT,
                                    FrameLayout.LayoutParams.MATCH_PARENT,
                                ),
                            )
                            val view = CleanView(web, "preview")
                            view.onError = {
                                status = "Ошибка вёрстки: $it"
                                isError = true
                            }
                            view.show(json)
                            frame.tag = web
                        }.onFailure {
                            status = "Системный WebView недоступен на устройстве."
                            isError = true
                        }
                        hostFrame = frame
                    }
                },
                onRelease = { frame ->
                    (frame.tag as? WebView)?.let { runCatching { it.destroy() } }
                    frame.tag = null
                },
            )
        }
    }
}
