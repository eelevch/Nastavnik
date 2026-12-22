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

import android.graphics.Bitmap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.min

@Stable
internal class Reading(val library: ReferenceLibrary, val book: ReferenceBook) {
    var page by mutableIntStateOf(library.currentPage(book))
        private set

    fun turn(target: Int) {
        page = book.page(target)
        library.rememberPage(book, page)
    }
}

@Composable
internal fun FullReferenceReader(
    book: ReferenceBook,
    shared: Reading? = null,
    onClose: () -> Unit,
) {
    val library = LocalContext.current.app.references
    val reading = shared ?: remember(book.id) { Reading(library, book) }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(Brand.Paper).systemBarsPadding()) {
            ReferenceReader(reading, Modifier.fillMaxSize(), onClose = onClose)
        }
    }
}

@Composable
internal fun ReferenceReader(
    reading: Reading,
    modifier: Modifier,
    onLibrary: (() -> Unit)? = null,
    onMaximize: (() -> Unit)? = null,
    onClose: () -> Unit,
) {
    val book = reading.book
    val page = reading.page
    var jump by rememberSaveable(book.id) { mutableStateOf(false) }
    var retry by remember(book.id) { mutableIntStateOf(0) }
    val shape = RoundedCornerShape(if (onLibrary == null) 0.dp else 22.dp)
    Column(
        modifier.clip(shape).background(MaterialTheme.colorScheme.surface).border(.75.dp, Brand.Line, shape),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                Modifier.weight(1f).clip(CircleShape)
                    .then(if (onLibrary != null) Modifier.clickable(onClick = onLibrary)
                        .semantics { contentDescription = "Сменить учебник" } else Modifier)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(painterResource(R.drawable.ic_book), null, Modifier.size(19.dp), tint = Brand.Accent)
                Text(book.title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall,
                    color = Brand.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                if (onLibrary != null) Icon(painterResource(R.drawable.ic_chevron), null,
                    Modifier.size(13.dp).graphicsLayer { rotationZ = 90f }, tint = Brand.InkSoft)
            }
            if (onMaximize != null) ReferenceIcon(R.drawable.ic_expand, "На весь экран", size = 36.dp, onClick = onMaximize)
            ReferenceIcon(
                if (onLibrary != null) R.drawable.ic_minimize else R.drawable.ic_close,
                if (onLibrary != null) "Свернуть учебник" else "Закрыть просмотр", size = 36.dp,
                onClick = onClose,
            )
        }
        Box(
            Modifier.weight(1f).fillMaxWidth().background(Brand.Desk).clip(RoundedCornerShape(0.dp)),
            contentAlignment = Alignment.Center,
        ) {
            key(book.id, page, retry) {
                if (book.kind == ReferenceKind.TEXT) {
                    var text by remember { mutableStateOf<String?>(null) }
                    var loaded by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) {
                        text = reading.library.text(book, page)
                        loaded = true
                    }
                    val content = text
                    if (content == null) ReaderStatus(loaded) { retry++ }
                    else Text(
                        content, Modifier.fillMaxSize().background(Brand.Paper)
                            .verticalScroll(rememberScrollState()).padding(16.dp),
                        style = MaterialTheme.typography.bodyLarge, color = Brand.Ink,
                    )
                } else {
                    val full = onLibrary == null
                    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
                    var loaded by remember { mutableStateOf(false) }
                    LaunchedEffect(full) {
                        bitmap = reading.library.render(book, page, if (full) 3000 else 2304)
                        loaded = true
                    }
                    val image = bitmap
                    if (image == null) ReaderStatus(loaded) { retry++ }
                    else ZoomablePage(image, "${book.title}, страница ${page + 1}") { step -> reading.turn(page + step) }
                }
            }
        }
        if (book.pages > 1) {
            Box(Modifier.fillMaxWidth().height(2.dp).background(Brand.Line)) {
                Box(Modifier.fillMaxWidth((page + 1f) / book.pages).fillMaxHeight().background(Brand.Accent))
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
            ) {
                ReferenceIcon(R.drawable.ic_chevron_left, "Предыдущая страница учебника", enabled = page > 0, size = 36.dp) {
                    reading.turn(page - 1)
                }
                Text(
                    "${page + 1}  /  ${book.pages}",
                    Modifier.padding(horizontal = 5.dp).clip(CircleShape).background(Brand.AccentSoft)
                        .clickable { jump = true }.semantics { contentDescription = "Перейти к странице учебника" }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    color = Brand.Accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                )
                ReferenceIcon(R.drawable.ic_chevron, "Следующая страница учебника", enabled = page + 1 < book.pages, size = 36.dp) {
                    reading.turn(page + 1)
                }
            }
        }
    }
    if (jump) {
        var number by rememberSaveable { mutableStateOf("") }
        val target = number.toIntOrNull()?.takeIf { it in 1..book.pages }
        fun go() {
            if (target == null) return
            reading.turn(target - 1)
            jump = false
        }
        AlertDialog(
            onDismissRequest = { jump = false },
            title = { Text("Перейти к странице") },
            text = {
                AppTextField(number, { number = it.filter(Char::isDigit).take(7) }, "От 1 до ${book.pages}", Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { go() }))
            },
            confirmButton = { TextButton(enabled = target != null, onClick = ::go) { Text("Перейти") } },
            dismissButton = { TextButton(onClick = { jump = false }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun ReaderStatus(failed: Boolean, onRetry: () -> Unit) {
    if (!failed) CircularProgressIndicator(Modifier.size(28.dp), color = Brand.Accent)
    else Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Страница недоступна", style = MaterialTheme.typography.bodyMedium, color = Brand.Ink)
        TextButton(onClick = onRetry) { Text("Повторить") }
    }
}

private fun Offset.clamped(view: IntSize, bitmap: Bitmap, zoom: Float): Offset {
    val fit = min(view.width.toFloat() / bitmap.width, view.height.toFloat() / bitmap.height)
    val xMax = ((bitmap.width * fit * zoom - view.width) / 2f).coerceAtLeast(0f)
    val yMax = ((bitmap.height * fit * zoom - view.height) / 2f).coerceAtLeast(0f)
    return Offset(x.coerceIn(-xMax, xMax), y.coerceIn(-yMax, yMax))
}

@Composable
private fun ZoomablePage(bitmap: Bitmap, description: String, onSwipe: (Int) -> Unit) {
    var zoom by remember(bitmap) { mutableFloatStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }
    val turn by rememberUpdatedState(onSwipe)
    Image(
        bitmap.asImageBitmap(), description, contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize()
            .pointerInput(bitmap) {
                detectTapGestures(onDoubleTap = { tap ->
                    zoom = if (zoom > 1.01f) 1f else 2.4f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    offset = ((center - tap) * (zoom - 1f)).clamped(size, bitmap, zoom)
                })
            }
            .pointerInput(bitmap) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var swipe = Offset.Zero
                    var canTurn = zoom <= 1.01f
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } > 1) canTurn = false
                        val pan = event.calculatePan()
                        val factor = event.calculateZoom()
                        if (pan != Offset.Zero || factor != 1f) {
                            if (canTurn) swipe += pan
                            else {
                                val next = (zoom * factor).coerceIn(1f, 5f)
                                val focus = event.calculateCentroid(useCurrent = false) - Offset(size.width / 2f, size.height / 2f)
                                offset = ((offset - focus) * (next / zoom) + focus + pan).clamped(size, bitmap, next)
                                zoom = next
                            }
                            if (!canTurn || swipe.getDistance() > viewConfiguration.touchSlop) event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    if (canTurn && abs(swipe.x) > 46.dp.toPx() && abs(swipe.x) > abs(swipe.y) * 1.5f) {
                        turn(if (swipe.x < 0f) 1 else -1)
                    }
                }
            }
            .graphicsLayer {
                val pos = offset.clamped(IntSize(size.width.toInt(), size.height.toInt()), bitmap, zoom)
                scaleX = zoom
                scaleY = zoom
                translationX = pos.x
                translationY = pos.y
            },
    )
}
