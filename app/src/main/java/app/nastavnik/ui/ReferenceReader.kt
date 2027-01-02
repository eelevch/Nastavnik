package app.nastavnik.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.study.ReferenceBook
import app.nastavnik.study.ReferenceKind
import app.nastavnik.study.ReferenceLibrary
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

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
    lassoFromEditor: Boolean = false,
    onExplainSnippet: ((Bitmap, String, Int) -> Unit)? = null,
    onPasteSnippet: ((Bitmap, String, String, Int) -> Unit)? = null,
    onClose: () -> Unit,
) {
    val library = LocalContext.current.app.references
    val reading = shared ?: remember(book.id) { Reading(library, book) }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(Brand.Paper).systemBarsPadding()) {
            ReferenceReader(
                reading = reading,
                modifier = Modifier.fillMaxSize(),
                lassoFromEditor = lassoFromEditor,
                onClose = onClose,
                onExplainSnippet = onExplainSnippet,
                onPasteSnippet = onPasteSnippet,
            )
        }
    }
}

@Composable
internal fun ReferenceReader(
    reading: Reading,
    modifier: Modifier,
    lassoFromEditor: Boolean = false,
    onLibrary: (() -> Unit)? = null,
    onMaximize: (() -> Unit)? = null,
    onMinimize: (() -> Unit)? = null,
    onClose: () -> Unit,
    onExplainSnippet: ((Bitmap, String, Int) -> Unit)? = null,
    onPasteSnippet: ((Bitmap, String, String, Int) -> Unit)? = null,
) {
    val book = reading.book
    val page = reading.page
    var jump by rememberSaveable(book.id) { mutableStateOf(false) }
    var retry by remember(book.id) { mutableIntStateOf(0) }
    var manualLasso by remember(book.id) { mutableStateOf(false) }
    val supportsLasso = (onExplainSnippet != null || onPasteSnippet != null) && book.kind != ReferenceKind.TEXT
    val lassoActive = supportsLasso && (manualLasso || lassoFromEditor)
    val shape = RoundedCornerShape(if (onLibrary == null) 0.dp else 20.dp)
    Column(
        modifier.clip(shape).background(MaterialTheme.colorScheme.surface).border(.75.dp, Brand.Line, shape),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                Modifier.weight(1f).clip(CircleShape)
                    .then(if (onLibrary != null) Modifier.clickable(onClick = onLibrary)
                        .semantics { contentDescription = "Сменить учебник" } else Modifier)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(painterResource(R.drawable.ic_book), null, Modifier.size(18.dp), tint = Brand.Accent)
                Text(book.title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall,
                    color = Brand.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                if (onLibrary != null) Icon(painterResource(R.drawable.ic_chevron), null,
                    Modifier.size(13.dp).graphicsLayer { rotationZ = 90f }, tint = Brand.InkSoft)
            }
            if (supportsLasso) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (lassoActive) Brand.Accent else Color.Transparent)
                        .clickable { manualLasso = !manualLasso }
                        .semantics { contentDescription = "Выделить лассо фрагмент учебника" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_lasso),
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = if (lassoActive) Brand.OnAccent else Brand.Ink,
                    )
                }
            }
            if (onMaximize != null) ReferenceIcon(R.drawable.ic_expand, "На весь экран", size = 34.dp, onClick = onMaximize)
            if (onMinimize != null) ReferenceIcon(R.drawable.ic_minimize, "Свернуть учебник", size = 34.dp, onClick = onMinimize)
            ReferenceIcon(R.drawable.ic_close, "Закрыть учебник", size = 34.dp, onClick = onClose)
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
                    else ZoomablePage(
                        bitmap = image,
                        description = "${book.title}, страница ${page + 1}",
                        lassoMode = lassoActive,
                        onSwipe = { step -> reading.turn(page + step) },
                        onExplainCrop = onExplainSnippet?.let { cb ->
                            { crop ->
                                manualLasso = false
                                cb(crop, book.title, page + 1)
                            }
                        },
                        onPasteCrop = onPasteSnippet?.let { cb ->
                            { crop ->
                                manualLasso = false
                                cb(crop, book.id, book.title, page)
                            }
                        },
                    )
                }
            }
        }
        if (book.pages > 1) {
            Box(Modifier.fillMaxWidth().height(2.dp).background(Brand.Line)) {
                Box(Modifier.fillMaxWidth(((page + 1f) / book.pages.coerceAtLeast(1)).coerceIn(0f, 1f)).fillMaxHeight().background(Brand.Accent))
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
    if (view.width <= 0 || view.height <= 0 || bitmap.width <= 0 || bitmap.height <= 0) return Offset.Zero
    val fit = min(view.width.toFloat() / bitmap.width, view.height.toFloat() / bitmap.height)
    val xMax = ((bitmap.width * fit * zoom - view.width) / 2f).coerceAtLeast(0f)
    val yMax = ((bitmap.height * fit * zoom - view.height) / 2f).coerceAtLeast(0f)
    return Offset(x.coerceIn(-xMax, xMax), y.coerceIn(-yMax, yMax))
}

/** Вырезает выделенный лассо прямоугольник в координатах View из исходного Bitmap страницы учебника. */
private fun cropFromViewRect(
    bitmap: Bitmap,
    viewSize: IntSize,
    zoom: Float,
    offset: Offset,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
): Bitmap? {
    if (bitmap.isRecycled || viewSize.width <= 0 || viewSize.height <= 0) return null
    val fit = min(viewSize.width.toFloat() / bitmap.width, viewSize.height.toFloat() / bitmap.height)
    if (fit <= 0f) return null
    val cx = viewSize.width / 2f
    val cy = viewSize.height / 2f
    val pos = offset.clamped(viewSize, bitmap, zoom)
    val imgLeft = (viewSize.width - bitmap.width * fit) / 2f
    val imgTop = (viewSize.height - bitmap.height * fit) / 2f
    fun toBmpX(sx: Float) = (((sx - cx - pos.x) / zoom + cx) - imgLeft) / fit
    fun toBmpY(sy: Float) = (((sy - cy - pos.y) / zoom + cy) - imgTop) / fit
    val pad = 12
    val l = (minOf(toBmpX(left), toBmpX(right)).roundToInt() - pad).coerceIn(0, bitmap.width - 1)
    val t = (minOf(toBmpY(top), toBmpY(bottom)).roundToInt() - pad).coerceIn(0, bitmap.height - 1)
    val r = (maxOf(toBmpX(left), toBmpX(right)).roundToInt() + pad).coerceIn(l + 1, bitmap.width)
    val b = (maxOf(toBmpY(top), toBmpY(bottom)).roundToInt() + pad).coerceIn(t + 1, bitmap.height)
    val cw = r - l
    val ch = b - t
    if (cw < 20 || ch < 20) return null
    return runCatching {
        val sub = Bitmap.createBitmap(bitmap, l, t, cw, ch)
        // Если прямоугольник совпал со всей страницей, Android вернёт тот же экземпляр из кэша — копируем,
        // чтобы recycle() при кодировании JPEG не уничтожил живой Bitmap страницы на экране.
        if (sub === bitmap) bitmap.copy(Bitmap.Config.ARGB_8888, false) else sub
    }.getOrNull()
}

@Composable
private fun ZoomablePage(
    bitmap: Bitmap,
    description: String,
    lassoMode: Boolean,
    onSwipe: (Int) -> Unit,
    onExplainCrop: ((Bitmap) -> Unit)? = null,
    onPasteCrop: ((Bitmap) -> Unit)? = null,
) {
    var zoom by remember(bitmap) { mutableFloatStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val lassoPoints = remember(bitmap) { mutableStateListOf<Offset>() }
    var selectedRect by remember(bitmap) { mutableStateOf<android.graphics.RectF?>(null) }
    val turn by rememberUpdatedState(onSwipe)
    val explain by rememberUpdatedState(onExplainCrop)
    val paste by rememberUpdatedState(onPasteCrop)
    LaunchedEffect(lassoMode) {
        if (!lassoMode) {
            lassoPoints.clear()
            selectedRect = null
        }
    }

    val imgBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { newSize ->
                if (viewSize != IntSize.Zero && viewSize != newSize) {
                    lassoPoints.clear()
                    selectedRect = null
                }
                viewSize = newSize
            },
    ) {
        Image(
            imgBitmap, description, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
                .then(
                    if (!lassoMode) {
                        Modifier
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
                    } else {
                        Modifier.pointerInput(bitmap, zoom, offset) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    selectedRect = null
                                    lassoPoints.clear()
                                    lassoPoints += start
                                },
                                onDragEnd = {
                                    if (lassoPoints.size >= 3) {
                                        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE
                                        var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
                                        for (pt in lassoPoints) {
                                            if (pt.x < l) l = pt.x; if (pt.y < t) t = pt.y
                                            if (pt.x > r) r = pt.x; if (pt.y > b) b = pt.y
                                        }
                                        if (r - l > 18f && b - t > 18f) {
                                            selectedRect = android.graphics.RectF(l, t, r, b)
                                        }
                                    }
                                    lassoPoints.clear()
                                },
                                onDragCancel = { lassoPoints.clear() },
                            ) { change, _ ->
                                change.consume()
                                lassoPoints += change.position
                            }
                        }
                    },
                )
                .graphicsLayer {
                    val pos = offset.clamped(IntSize(size.width.toInt(), size.height.toInt()), bitmap, zoom)
                    scaleX = zoom
                    scaleY = zoom
                    translationX = pos.x
                    translationY = pos.y
                },
        )
        // Контур лассо и рамка выделенного фрагмента учебника
        if (lassoPoints.size >= 2 || selectedRect != null) {
            val accent = Brand.Accent
            val dash = remember { PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f) }
            Canvas(Modifier.fillMaxSize()) {
                if (lassoPoints.size >= 2) {
                    val p = Path().apply {
                        moveTo(lassoPoints[0].x, lassoPoints[0].y)
                        for (i in 1 until lassoPoints.size) lineTo(lassoPoints[i].x, lassoPoints[i].y)
                    }
                    drawPath(p, accent.copy(alpha = 0.12f))
                    drawPath(p, accent, style = Stroke(width = 2.2.dp.toPx(), pathEffect = dash))
                }
                selectedRect?.let { r ->
                    drawRoundRect(
                        color = accent.copy(alpha = 0.14f),
                        topLeft = Offset(r.left, r.top),
                        size = Size(r.width(), r.height()),
                        cornerRadius = CornerRadius(10.dp.toPx()),
                    )
                    drawRoundRect(
                        color = accent,
                        topLeft = Offset(r.left, r.top),
                        size = Size(r.width(), r.height()),
                        cornerRadius = CornerRadius(10.dp.toPx()),
                        style = Stroke(width = 2.dp.toPx(), pathEffect = dash),
                    )
                }
            }
        }
        // Подсказка в режиме лассо
        AnimatedVisibility(
            visible = lassoMode && selectedRect == null && lassoPoints.isEmpty(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            val hint = if (paste != null && explain != null) {
                "Обведи фрагмент → «На лист» или «Объяснить»"
            } else {
                "Обведи нужный фрагмент учебника"
            }
            Text(
                hint,
                style = MaterialTheme.typography.labelMedium,
                color = Brand.OnAccent,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Brand.Accent.copy(alpha = 0.9f))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
        // Быстрый сброс масштаба учебника в 1 нажатие
        AnimatedVisibility(
            visible = !lassoMode && zoom > 1.06f,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Text(
                "${(zoom * 100).roundToInt()}% · сброс",
                style = MaterialTheme.typography.labelSmall,
                color = Brand.Ink,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .glass(CircleShape, 6.dp, strong = true)
                    .border(0.7.dp, Brand.Line, CircleShape)
                    .clickable {
                        zoom = 1f
                        offset = Offset.Zero
                    }
                    .semantics { contentDescription = "Сбросить масштаб учебника" }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
        // Плавающие кнопки «На лист» и «Объяснить» для выделенного фрагмента учебника
        AnimatedVisibility(
            visible = selectedRect != null && (explain != null || paste != null),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.88f),
        ) {
            Row(
                Modifier
                    .shadow(8.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Brand.Glass)
                    .border(0.8.dp, Brand.Line, CircleShape)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (paste != null) {
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(Brand.AccentSoft)
                            .border(0.8.dp, Brand.Accent.copy(alpha = 0.35f), CircleShape)
                            .clickable {
                                val r = selectedRect ?: return@clickable
                                val crop = cropFromViewRect(bitmap, viewSize, zoom, offset, r.left, r.top, r.right, r.bottom)
                                selectedRect = null
                                if (crop != null) paste?.invoke(crop)
                            }
                            .padding(horizontal = 13.dp, vertical = 8.dp)
                            .semantics { contentDescription = "Вставить вырезку на лист" },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_paste), null, Modifier.size(16.dp), tint = Brand.Accent)
                        Text("На лист", style = MaterialTheme.typography.labelLarge, color = Brand.Accent, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (explain != null) {
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(Brand.Accent)
                            .clickable {
                                val r = selectedRect ?: return@clickable
                                val crop = cropFromViewRect(bitmap, viewSize, zoom, offset, r.left, r.top, r.right, r.bottom)
                                selectedRect = null
                                if (crop != null) explain?.invoke(crop)
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_sparkle), null, Modifier.size(16.dp), tint = Brand.OnAccent)
                        Text("Объяснить", style = MaterialTheme.typography.labelLarge, color = Brand.OnAccent)
                    }
                }
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable { selectedRect = null }
                        .semantics { contentDescription = "Сбросить выделение" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_close), null, Modifier.size(16.dp), tint = Brand.InkSoft)
                }
            }
        }
    }
}
