package app.nastavnik.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.font.FontWeight
import app.nastavnik.ink.LectureAudioController
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.ink.InkPage
import app.nastavnik.ink.NotebookMeta
import app.nastavnik.ink.PAGE_W
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Просмотр тетради на телефоне: страницы одна под другой, двумя пальцами — приблизить,
 * двойное касание — вернуть. Писать нельзя — для этого планшет со стилусом.
 */
@Composable
fun NotebookViewer(notebookId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val nbs = context.app.notebooks
    var failed by remember(notebookId) { mutableStateOf(false) }
    val data by produceState<Pair<NotebookMeta, List<InkPage>>?>(null, notebookId) {
        value = withContext(nbs.disk) { nbs.store.meta(notebookId)?.let { it to nbs.store.loadPages(it) } }
        failed = value?.second.isNullOrEmpty()
    }
    var scale by remember(notebookId) { mutableFloatStateOf(1f) }
    var offset by remember(notebookId) { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 4f)
        offset = if (scale <= 1.01f) Offset.Zero else offset + pan
    }
    val shownScale by animateFloatAsState(scale, spring(dampingRatio = 0.85f, stiffness = 600f), label = "zoom")

    val pdfExporter = rememberNotebookPdfExporter()
    val dock = rememberReferenceDock(notebookId) {}
    val scope = rememberCoroutineScope()
    val audio = remember(notebookId) { LectureAudioController(context.app, scope) }
    DisposableEffect(audio) { onDispose { audio.release() } }

    Column(Modifier.fillMaxSize().paperBackdrop()) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RoundIconButton(R.drawable.ic_arrow_back, "Назад", onBack)
            Column(Modifier.weight(1f)) {
                Text(data?.first?.title.orEmpty(), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                Text("только просмотр · пишут на планшете", style = MaterialTheme.typography.bodySmall, color = Brand.InkSoft)
            }
            RoundIconButton(R.drawable.ic_book, "Учебники") { dock.choosing = true }
            val loaded = data
            if (loaded != null) {
                RoundIconButton(R.drawable.ic_pdf, "Экспорт в PDF") {
                    pdfExporter.exportPages(loaded.first, loaded.second)
                }
            }
        }
        val d = data
        if (failed) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Тетрадь недоступна на этом устройстве", color = Brand.InkSoft)
            }
            return@Column
        }
        if (d == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Brand.Accent) }
            return@Column
        }
        val tracks = d.first.audioTracks
        if (tracks.isNotEmpty()) {
            var activeTrackId by remember(notebookId, tracks.size) { mutableLongStateOf(tracks.last().id) }
            val currentTrack = tracks.firstOrNull { it.id == activeTrackId } ?: tracks.last()
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .glass(RoundedCornerShape(18.dp), 8.dp, strong = true)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (tracks.size > 1) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        tracks.forEach { t ->
                            val sel = t.id == currentTrack.id
                            Box(
                                Modifier
                                    .clip(CircleShape)
                                    .background(if (sel) Brand.Accent else Brand.Ink.copy(alpha = 0.06f))
                                    .clickable {
                                        activeTrackId = t.id
                                        audio.playTrack(t.id, nbs.store.audioFile(notebookId, t.id), 0)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    "${t.title} · ${LectureAudioController.formatTime(t.durationMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (sel) Brand.OnAccent else Brand.Ink,
                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
                TrackPlayerRow(
                    track = currentTrack,
                    audio = audio,
                    onTogglePlay = { audio.togglePlayPause(currentTrack.id, nbs.store.audioFile(notebookId, currentTrack.id)) },
                    onSeek = { audio.seekTo(it) },
                    onCycleSpeed = { audio.cycleSpeed() },
                )
            }
        }
        val listState = rememberLazyListState()
        LaunchedEffect(notebookId, d.second.size) {
            val targetId = NotebookStart.take(notebookId)
            if (targetId != null) {
                val idx = d.second.indexOfFirst { it.id == targetId }
                if (idx >= 0) listState.scrollToItem(idx)
            }
        }
        ReferenceWorkspace(dock, Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .transformable(state, canPan = { scale > 1.01f }, lockRotationOnZoomPan = true)
                    .pointerInput(notebookId) { detectTapGestures(onDoubleTap = { scale = if (scale > 1.2f) 1f else 2.2f; if (scale == 1f) offset = Offset.Zero }) }
                    .graphicsLayer {
                        scaleX = shownScale
                        scaleY = shownScale
                        val maxDx = ((size.width * (shownScale - 1f)) * 0.5f).coerceAtLeast(0f)
                        val maxDy = ((size.height * (shownScale - 1f)) * 0.5f).coerceAtLeast(0f)
                        translationX = offset.x.coerceIn(-maxDx, maxDx)
                        translationY = offset.y.coerceIn(-maxDy, maxDy)
                    },
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                itemsIndexed(d.second, key = { _, p -> p.id }) { i, page ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PageImage(notebookId, page, i + 1)
                        val linked = page.snippets.filter { it.bookId.isNotBlank() }
                        if (linked.isNotEmpty()) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                linked.forEach { sn ->
                                    val label = sn.badgeLabel()
                                    if (label.isNotBlank()) {
                                        Text(
                                            "↗ $label",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Brand.Accent,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(Brand.AccentSoft)
                                                .clickable {
                                                    scope.launch {
                                                        context.app.references.find(sn.bookId)?.let { book ->
                                                            dock.openAt(book, sn.bookPage)
                                                        }
                                                    }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageImage(notebookId: Long, page: InkPage, number: Int) {
    val context = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, page.id) {
        value = runCatching { context.app.notebooks.render(notebookId, page, 1_800_000).asImageBitmap() }.getOrNull()
    }
    val safeH = page.height.takeIf { it.isFinite() && it > 1f } ?: 1414f
    val ratio = (PAGE_W / safeH).let { if (it.isFinite() && it > 0.05f) it else 0.707f }
    Box(
        Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(12.dp)).background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        val b = bmp
        if (b != null) Image(b, contentDescription = "Страница $number", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        else CircularProgressIndicator(color = Brand.Accent, strokeWidth = 2.dp)
        Text("$number", style = MaterialTheme.typography.labelSmall, color = Brand.InkSoft, modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp))
    }
}
