package app.nastavnik.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.study.Homeworks
import app.nastavnik.study.ReferenceBook
import app.nastavnik.study.ReferenceLibrary

@Stable
internal class ReferenceDock(val notebookId: Long, val library: ReferenceLibrary) {
    var reading by mutableStateOf<Reading?>(null)
        private set
    var expanded by mutableStateOf(false)
        private set
    var choosing by mutableStateOf(false)

    fun show(book: ReferenceBook?, open: Boolean) {
        reading = book?.let {
            if (it == reading?.book) reading else Reading(library, it)
        }
        expanded = open && book != null
        library.pin(notebookId, book?.id, expanded)
    }

    /** Открыть конкретный учебник ровно на указанной странице (0-based) — для гиперссылки из вырезки на листе. */
    fun openAt(book: ReferenceBook, pageIndex: Int) {
        val r = if (book == reading?.book) reading!! else Reading(library, book)
        r.turn(pageIndex)
        reading = r
        expanded = true
        library.pin(notebookId, book.id, true)
    }

    fun collapse() = show(reading?.book, false)
    fun closeCompletely() = show(null, false)
}

@Composable
internal fun rememberReferenceDock(notebookId: Long, onExpand: () -> Unit): ReferenceDock {
    val library = LocalContext.current.app.references
    val dock = remember(notebookId) { ReferenceDock(notebookId, library) }
    val version by library.version.collectAsState()
    val homeworkVersion by Homeworks.version.collectAsState()
    LaunchedEffect(dock, version, homeworkVersion) {
        val pinned = library.pinned(notebookId)
        if (pinned != null) {
            val book = library.find(pinned)
            if (library.pinned(notebookId) == pinned) dock.show(book, library.expanded(notebookId))
        } else if (dock.reading != null) dock.show(null, false)
    }
    if (dock.choosing) {
        ReferencePicker(
            selectedId = dock.reading?.book?.id,
            onSelect = { book ->
                dock.choosing = false
                onExpand()
                dock.show(book, true)
            },
            onRemoved = { if (it.id == dock.reading?.book?.id) dock.show(null, false) },
        ) { dock.choosing = false }
    }
    return dock
}

/** Структура контейнера листа постоянна, AndroidView и история отмены не пересоздаются при сворачивании. */
@Composable
internal fun ReferenceWorkspace(
    dock: ReferenceDock,
    modifier: Modifier,
    obstructed: Boolean = false,
    lassoFromEditor: Boolean = false,
    onExpand: () -> Unit = {},
    onExplainSnippet: ((Bitmap, String, Int) -> Unit)? = null,
    onPasteSnippet: ((Bitmap, String, String, Int) -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val reading = dock.reading
    val opened = reading != null && dock.expanded && !obstructed
    var full by rememberSaveable(dock.notebookId) { mutableStateOf(false) }
    var horizontalFraction by rememberSaveable(dock.notebookId) { mutableFloatStateOf(.39f) }
    var verticalFraction by rememberSaveable(dock.notebookId) { mutableFloatStateOf(.42f) }
    val rawProgress by animateFloatAsState(
        targetValue = if (opened) 1f else 0f,
        animationSpec = if (opened) {
            spring(dampingRatio = 0.90f, stiffness = 420f)
        } else {
            spring(dampingRatio = 1.0f, stiffness = 500f)
        },
        label = "referenceSplit",
    )
    val progress = rawProgress.coerceIn(0f, 1f)
    BackHandler(enabled = opened && !full) { dock.collapse() }
    if (reading != null && full) {
        FullReferenceReader(
            book = reading.book,
            shared = reading,
            lassoFromEditor = lassoFromEditor,
            onExplainSnippet = onExplainSnippet?.let { cb ->
                { crop, title, pageNum ->
                    full = false
                    cb(crop, title, pageNum)
                }
            },
            onPasteSnippet = onPasteSnippet?.let { cb ->
                { crop, bookId, title, pageIdx ->
                    full = false
                    cb(crop, bookId, title, pageIdx)
                }
            },
            onClose = { full = false },
        )
    }
    BoxWithConstraints(modifier.clipToBounds()) {
        val side = maxWidth >= 700.dp || (maxWidth >= 540.dp && maxHeight < 380.dp)
        val fraction = if (side) horizontalFraction else verticalFraction
        val extent = if (side) maxWidth else maxHeight
        val extentPx = with(LocalDensity.current) { extent.toPx().coerceAtLeast(1f) }
        val span = (extent * fraction).coerceAtLeast(0.dp)
        val shown = (span * progress).coerceAtLeast(0.dp)
        val paneWidth = (if (side) shown else 0.dp).coerceAtLeast(0.dp)
        val paneHeight = (if (side) 0.dp else shown).coerceAtLeast(0.dp)
        Box(
            Modifier.fillMaxSize().padding(start = paneWidth, top = paneHeight),
            content = content,
        )
        if (reading != null && progress > 0.005f && !full) {
            val size = if (side) Modifier.width(span).fillMaxHeight() else Modifier.fillMaxWidth().height(span)
            ReferenceReader(
                reading = reading,
                modifier = size.padding(
                    start = 10.dp, top = 2.dp, end = if (side) 4.dp else 10.dp, bottom = if (side) 12.dp else 7.dp,
                ).graphicsLayer {
                    alpha = progress.coerceIn(0f, 1f)
                    translationX = if (side) -this.size.width * (1f - progress) else 0f
                    translationY = if (side) 0f else -this.size.height * (1f - progress)
                },
                lassoFromEditor = lassoFromEditor,
                onLibrary = { dock.choosing = true },
                onMaximize = { full = true },
                onMinimize = dock::collapse,
                onClose = dock::closeCompletely,
                onExplainSnippet = onExplainSnippet,
                onPasteSnippet = onPasteSnippet,
            )
            val divider = if (side) {
                Modifier.align(Alignment.CenterStart).offset { IntOffset((shown - 10.dp).roundToPx(), 0) }.size(28.dp, 88.dp)
            } else {
                Modifier.align(Alignment.TopCenter).offset { IntOffset(0, (shown - 15.dp).roundToPx()) }.size(88.dp, 24.dp)
            }
            Box(
                divider.draggable(
                    orientation = if (side) Orientation.Horizontal else Orientation.Vertical,
                    state = rememberDraggableState { delta ->
                        if (side) horizontalFraction = (horizontalFraction + delta / extentPx).coerceIn(.32f, .60f)
                        else verticalFraction = (verticalFraction + delta / extentPx).coerceIn(.32f, .63f)
                    },
                ).semantics { contentDescription = "Изменить размер учебника" },
                contentAlignment = Alignment.Center,
            ) {
                val handle = if (side) Modifier.size(4.dp, 42.dp) else Modifier.size(42.dp, 4.dp)
                Box(handle.background(Brand.InkSoft.copy(alpha = .46f), CircleShape))
            }
        }
        // Свёрнутый учебник: аккуратный небольшой кружок в верхнем левом углу — тап снова раскрывает учебник.
        AnimatedVisibility(
            visible = reading != null && !dock.expanded && !obstructed,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 18.dp, top = 12.dp),
            enter = fadeIn(tween(180)) + scaleIn(spring(dampingRatio = 0.78f, stiffness = 520f), initialScale = .72f),
            exit = fadeOut(tween(120)) + scaleOut(tween(140), targetScale = .78f),
        ) {
            if (reading != null) {
                val src = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .size(40.dp)
                        .pressable(src)
                        .shadow(6.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Brand.Glass.copy(alpha = 0.94f))
                        .border(0.9.dp, Brand.Accent.copy(alpha = 0.35f), CircleShape)
                        .clickable(src, indication = null) {
                            onExpand()
                            dock.show(reading.book, true)
                        }
                        .semantics { contentDescription = "Развернуть учебник" },
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        progress = { ((reading.page + 1f) / reading.book.pages.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxSize().padding(3.dp),
                        strokeWidth = 2.dp,
                        color = Brand.Accent,
                        trackColor = Brand.Accent.copy(alpha = 0.14f),
                    )
                    Icon(
                        painterResource(R.drawable.ic_book),
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = Brand.Accent,
                    )
                }
            }
        }
    }
}
