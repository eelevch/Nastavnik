package app.nastavnik.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.study.Homeworks
import app.nastavnik.study.ReferenceBook
import app.nastavnik.study.ReferenceLibrary
import kotlin.math.roundToInt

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

    fun collapse() = show(reading?.book, false)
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
    onExpand: () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val reading = dock.reading
    val opened = reading != null && dock.expanded && !obstructed
    var full by rememberSaveable(dock.notebookId) { mutableStateOf(false) }
    var horizontalFraction by rememberSaveable(dock.notebookId) { mutableFloatStateOf(.39f) }
    var verticalFraction by rememberSaveable(dock.notebookId) { mutableFloatStateOf(.42f) }
    val progress by animateFloatAsState(if (opened) 1f else 0f, tween(225), label = "referenceSplit")
    BackHandler(enabled = opened && !full) { dock.collapse() }
    if (reading != null && full) FullReferenceReader(reading.book, reading) { full = false }
    BoxWithConstraints(modifier.clipToBounds()) {
        val side = maxWidth >= 700.dp || (maxWidth >= 540.dp && maxHeight < 380.dp)
        val fraction = if (side) horizontalFraction else verticalFraction
        val extent = if (side) maxWidth else maxHeight
        val extentPx = with(LocalDensity.current) { extent.toPx().coerceAtLeast(1f) }
        val span = extent * fraction
        val shown = span * progress
        val paneWidth = if (side) shown else 0.dp
        val paneHeight = if (side) 0.dp else shown
        Box(
            Modifier.fillMaxSize().padding(start = paneWidth, top = paneHeight),
            content = content,
        )
        if (reading != null && progress > 0f) {
            val size = if (side) Modifier.width(span).fillMaxHeight() else Modifier.fillMaxWidth().height(span)
            ReferenceReader(
                reading,
                modifier = size.padding(
                    start = 10.dp, top = 2.dp, end = if (side) 4.dp else 10.dp, bottom = if (side) 12.dp else 7.dp,
                ).graphicsLayer {
                    alpha = progress
                    translationX = if (side) -this.size.width * (1f - progress) else 0f
                    translationY = if (side) 0f else -this.size.height * (1f - progress)
                },
                onLibrary = { dock.choosing = true },
                onMaximize = { full = true },
                onClose = dock::collapse,
            )
            val divider = if (side) {
                Modifier.align(Alignment.CenterStart).offset(x = shown - 10.dp).size(28.dp, 88.dp)
            } else {
                Modifier.align(Alignment.TopCenter).offset(y = shown - 15.dp).size(88.dp, 24.dp)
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
        var position by rememberSaveable(dock.notebookId) { mutableFloatStateOf(.5f) }
        val travel = with(LocalDensity.current) { (maxWidth - 250.dp).toPx().coerceAtLeast(0f) }
        AnimatedVisibility(
            visible = reading != null && !dock.expanded && !obstructed,
            modifier = Modifier.align(Alignment.TopCenter)
                .offset { IntOffset(((position - .5f) * travel).roundToInt(), 0) }.padding(top = 8.dp),
            enter = fadeIn(tween(190)) + scaleIn(tween(235), initialScale = .82f),
            exit = fadeOut(tween(130)) + scaleOut(tween(150), targetScale = .86f),
        ) {
            if (reading != null) {
                Row(
                    Modifier.widthIn(max = 234.dp).shadow(8.dp, CircleShape)
                        .background(Brand.Ink).draggable(rememberDraggableState {
                            if (travel > 0) position = (position + it / travel).coerceIn(0f, 1f)
                        }, Orientation.Horizontal),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier.weight(1f, fill = false).clickable { onExpand(); dock.show(reading.book, true) }
                            .semantics { contentDescription = "Развернуть учебник" }
                            .padding(start = 9.dp, end = 5.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                progress = { (reading.page + 1f) / reading.book.pages },
                                modifier = Modifier.fillMaxSize(), strokeWidth = 2.dp,
                                color = Brand.Paper, trackColor = Brand.Paper.copy(alpha = .23f),
                            )
                            Icon(painterResource(R.drawable.ic_book), null, Modifier.size(14.dp), tint = Brand.Paper)
                        }
                        Text(reading.book.title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold, color = Brand.Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (reading.book.pages > 1) Text("${reading.page + 1}", style = MaterialTheme.typography.labelMedium,
                            color = Brand.Paper.copy(alpha = .8f))
                    }
                    Box(Modifier.size(38.dp).clip(CircleShape).clickable { dock.show(null, false) }, contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_close), "Открепить учебник", Modifier.size(15.dp), tint = Brand.Paper)
                    }
                }
            }
        }
    }
}
