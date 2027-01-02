package app.nastavnik.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import java.util.Collections
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow

/** Чистая математика тайлов и уровней детализации (LOD) для бесконечного полотна. */
object InfiniteTileMath {
    const val TILE_PX = 512
    const val MIN_LOD = -2
    const val MAX_LOD = 3
    private val LN2 = ln(2.0)

    /** Уровень детализации (степень двойки), при котором тайл не размывается при увеличении. */
    fun lodForScale(scale: Float): Int {
        val safe = if (scale.isFinite() && scale > 0f) scale.coerceIn(0.125f, 8f) else 1f
        val raw = ceil(ln(safe.toDouble()) / LN2 - 0.15).toInt()
        return raw.coerceIn(MIN_LOD, MAX_LOD)
    }

    /** Пикселей тайла на одну мировую единицу полотна. */
    fun tileScaleForLod(lod: Int): Float = 2.0.pow(lod.coerceIn(MIN_LOD, MAX_LOD).toDouble()).toFloat()

    /** Размер одного тайла в мировых координатах страницы. */
    fun worldTileSize(lod: Int): Float = TILE_PX / tileScaleForLod(lod)

    /** Индекс тайла (корректно работает и для отрицательных координат: -1f -> -1). */
    fun tileIndex(worldCoord: Float, worldTileSize: Float): Int {
        if (!worldCoord.isFinite() || !worldTileSize.isFinite() || worldTileSize <= 0f) return 0
        return floor((worldCoord / worldTileSize).toDouble()).toInt()
    }
}

/**
 * Пространственный индекс штрихов по регулярной сетке (512 мировых единиц).
 * Ускоряет рендер тайла до O(число штрихов в тайле), сохраняя исходный порядок слоёв (z-order).
 */
class SpatialStrokeIndex(private val cellSize: Float = 512f) {
    private data class Entry(val z: Int, val stroke: Stroke)

    private val cells = HashMap<Long, ArrayList<Entry>>()
    private var nextZ = 0

    val size: Int get() = nextZ

    fun clear() {
        cells.clear()
        nextZ = 0
    }

    fun rebuild(strokes: List<Stroke>) {
        cells.clear()
        nextZ = 0
        for (s in strokes) add(s)
    }

    fun add(stroke: Stroke) {
        val entry = Entry(nextZ++, stroke)
        val b = stroke.bounds()
        val pad = stroke.width * 0.5f + 2f
        val x0 = InfiniteTileMath.tileIndex(b[0] - pad, cellSize)
        val x1 = InfiniteTileMath.tileIndex(b[2] + pad, cellSize)
        val y0 = InfiniteTileMath.tileIndex(b[1] - pad, cellSize)
        val y1 = InfiniteTileMath.tileIndex(b[3] + pad, cellSize)
        // Защита от аномально гигантского штриха
        val clampedX1 = minOf(x1, x0 + 64)
        val clampedY1 = minOf(y1, y0 + 64)
        for (cy in y0..clampedY1) {
            for (cx in x0..clampedX1) {
                val list = cells.getOrPut(pack(cx, cy)) { ArrayList(4) }
                list.add(entry)
            }
        }
    }

    fun query(left: Float, top: Float, right: Float, bottom: Float): List<Stroke> {
        if (nextZ == 0 || left > right || top > bottom) return emptyList()
        val x0 = InfiniteTileMath.tileIndex(left, cellSize)
        val x1 = InfiniteTileMath.tileIndex(right, cellSize)
        val y0 = InfiniteTileMath.tileIndex(top, cellSize)
        val y1 = InfiniteTileMath.tileIndex(bottom, cellSize)
        val seen = HashSet<Int>()
        val found = ArrayList<Entry>()
        for (cy in y0..y1) {
            for (cx in x0..x1) {
                val list = cells[pack(cx, cy)] ?: continue
                for (e in list) {
                    if (seen.add(e.z)) {
                        val b = e.stroke.bounds()
                        val pad = e.stroke.width * 0.5f + 2f
                        if (b[2] + pad >= left && b[0] - pad <= right && b[3] + pad >= top && b[1] - pad <= bottom) {
                            found.add(e)
                        }
                    }
                }
            }
        }
        if (found.size > 1) found.sortBy { it.z }
        return found.map { it.stroke }
    }

    private fun pack(cx: Int, cy: Int): Long = (cx.toLong() shl 32) xor (cy.toLong() and 0xFFFF_FFFFL)
}

/**
 * Тайл-кэш 512×512 с LRU и степенью-двойки LOD для бесконечного полотна.
 *
 * Особенности:
 * - Ограничен по памяти: 48 тайлов ARGB_8888 (или 24 RGB_565 на слабых устройствах).
 * - Переиспользование вытесненных Bitmap откладывается через [postOnAnimation], исключая гонку с HWUI RenderThread.
 * - При промахе кэша сначала рисуется родительский LOD (`lod - 1`), а при его отсутствии — прямой фолбэк бумаги и штрихов,
 *   поэтому белых вспышек при панорамировании и зуме не бывает.
 */
class InfiniteTileCache(
    private val isWeakDevice: Boolean,
    private val isEmulator: Boolean,
    private val postOnAnimation: (Runnable) -> Unit,
    private val postUi: (Runnable) -> Unit,
    private val onTileReady: () -> Unit,
) {
    data class TileKey(val lod: Int, val tx: Int, val ty: Int, val gen: Long)

    private val maxTiles = if (isWeakDevice) 24 else 48
    private val bitmapConfig = if (isWeakDevice && !isEmulator) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
    private val poolLock = Any()
    private val bitmapPool = ArrayDeque<Bitmap>()
    private val maxPoolSize = 12

    private val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val fullTileSrc = Rect(0, 0, InfiniteTileMath.TILE_PX, InfiniteTileMath.TILE_PX)
    private val parentSrc = Rect()
    private val dstWorld = RectF()
    private val tileClip = RectF()

    private val bgDrawer = PageDrawer()
    private val bgDrawerLock = Any()
    private val indexLock = Any()
    private val spatialIndex = SpatialStrokeIndex(512f)

    @Volatile private var detached = false
    @Volatile private var currentGen = 1L
    private var boundPage: InkPage? = null
    private var boundPaper: Paper? = null
    private var boundDark: Boolean = false
    private var boundExcludeCount: Int = 0
    private var boundTexts: List<TextBox> = emptyList()
    private var boundSnippets: List<PageSnippet> = emptyList()
    private var boundSnippetBitmaps: Map<String, Bitmap> = emptyMap()
    private var boundExclude: Set<Any> = emptySet()

    private val inFlight = Collections.synchronizedSet(HashSet<TileKey>())
    private var executor: ExecutorService = newExecutor()

    private val lru = object : LruCache<TileKey, Bitmap>(maxTiles) {
        override fun entryRemoved(evicted: Boolean, key: TileKey, oldValue: Bitmap, newValue: Bitmap?) {
            if (oldValue === newValue || oldValue.isRecycled) return
            returnToPoolLater(oldValue)
        }
    }

    private fun newExecutor(): ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "InkInfiniteTiles").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY
        }
    }

    private fun returnToPoolLater(bmp: Bitmap) {
        if (detached || bmp.isRecycled) return
        postOnAnimation(Runnable {
            if (detached || bmp.isRecycled) return@Runnable
            synchronized(poolLock) {
                if (bitmapPool.size < maxPoolSize && bmp.config == bitmapConfig &&
                    bmp.width == InfiniteTileMath.TILE_PX && bmp.height == InfiniteTileMath.TILE_PX
                ) {
                    bitmapPool.addLast(bmp)
                }
            }
        })
    }

    private fun obtainBitmap(): Bitmap? {
        synchronized(poolLock) {
            while (bitmapPool.isNotEmpty()) {
                val b = bitmapPool.removeLast()
                if (!b.isRecycled && b.config == bitmapConfig &&
                    b.width == InfiniteTileMath.TILE_PX && b.height == InfiniteTileMath.TILE_PX
                ) {
                    return b
                }
            }
        }
        return try {
            Bitmap.createBitmap(InfiniteTileMath.TILE_PX, InfiniteTileMath.TILE_PX, bitmapConfig)
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    fun attach() {
        detached = false
        if (executor.isShutdown) executor = newExecutor()
    }

    fun shutdown() {
        detached = true
        currentGen++
        inFlight.clear()
        lru.evictAll()
        synchronized(poolLock) { bitmapPool.clear() }
        synchronized(indexLock) { spatialIndex.clear() }
        boundPage = null
        executor.shutdownNow()
    }

    fun invalidateAll(page: InkPage? = null) {
        currentGen++
        inFlight.clear()
        lru.evictAll()
        if (page != null && page.infinite) {
            synchronized(indexLock) { spatialIndex.rebuild(page.strokes) }
            boundPage = page
            boundPaper = page.paper
            boundTexts = page.texts.toList()
            boundSnippets = page.snippets.toList()
        } else {
            boundPage = null
        }
    }

    private fun ensureBound(page: InkPage, dark: Boolean, exclude: Set<Any>, snippetBitmaps: Map<String, Bitmap>) {
        val excludeChanged = exclude.size != boundExcludeCount ||
            (exclude.isNotEmpty() && exclude != boundExclude)
        val snippetsChanged = page.snippets != boundSnippets || snippetBitmaps.size != boundSnippetBitmaps.size
        if (boundPage !== page || boundPaper != page.paper || boundDark != dark || excludeChanged || snippetsChanged) {
            currentGen++
            inFlight.clear()
            lru.evictAll()
            boundPage = page
            boundPaper = page.paper
            boundDark = dark
            boundExcludeCount = exclude.size
            boundExclude = if (exclude.isEmpty()) emptySet() else exclude.toSet()
            boundTexts = page.texts.toList()
            boundSnippets = page.snippets.toList()
            boundSnippetBitmaps = snippetBitmaps
            synchronized(indexLock) { spatialIndex.rebuild(page.strokes) }
        }
    }

    /** Дорисовать один новый штрих напрямую во все уже закэшированные тайлы, которых он касается. */
    fun drawStrokeIntoCachedTiles(page: InkPage, stroke: Stroke, drawer: PageDrawer) {
        if (!page.infinite) return
        if (boundPage !== page) {
            invalidateAll(page)
            return
        }
        synchronized(indexLock) { spatialIndex.add(stroke) }
        val gen = currentGen
        val b = stroke.bounds()
        val pad = stroke.width * 0.5f + 4f
        val sl = b[0] - pad
        val st = b[1] - pad
        val sr = b[2] + pad
        val sb = b[3] + pad

        val snapshot = lru.snapshot()
        for ((key, bmp) in snapshot) {
            if (key.gen != gen || bmp.isRecycled) continue
            val wSize = InfiniteTileMath.worldTileSize(key.lod)
            val wl = key.tx * wSize
            val wt = key.ty * wSize
            val wr = wl + wSize
            val wb = wt + wSize
            if (sr < wl || sl > wr || sb < wt || st > wb) continue

            val tScale = InfiniteTileMath.tileScaleForLod(key.lod)
            val c = Canvas(bmp)
            c.save()
            c.clipRect(0, 0, InfiniteTileMath.TILE_PX, InfiniteTileMath.TILE_PX)
            c.scale(tScale, tScale)
            c.translate(-wl, -wt)
            drawer.drawStroke(c, stroke)
            c.restore()
        }
    }

    /** Отрисовка видимой области бесконечного полотна через 512×512 LRU тайлы. */
    fun draw(
        canvas: Canvas,
        page: InkPage,
        drawer: PageDrawer,
        visibleWorld: RectF,
        scale: Float,
        exclude: Set<Any>,
        snippetBitmaps: Map<String, Bitmap> = emptyMap(),
    ) {
        ensureBound(page, drawer.dark, exclude, snippetBitmaps)
        val gen = currentGen
        val lod = InfiniteTileMath.lodForScale(scale)
        val wSize = InfiniteTileMath.worldTileSize(lod)

        var tx0 = InfiniteTileMath.tileIndex(visibleWorld.left, wSize)
        var tx1 = InfiniteTileMath.tileIndex(visibleWorld.right, wSize)
        var ty0 = InfiniteTileMath.tileIndex(visibleWorld.top, wSize)
        var ty1 = InfiniteTileMath.tileIndex(visibleWorld.bottom, wSize)

        // Защита от экстремального числа тайлов в кадре
        if (tx1 - tx0 > MAX_AXIS_TILES) {
            val mid = (tx0 + tx1) / 2
            tx0 = mid - MAX_AXIS_TILES / 2
            tx1 = mid + MAX_AXIS_TILES / 2
        }
        if (ty1 - ty0 > MAX_AXIS_TILES) {
            val mid = (ty0 + ty1) / 2
            ty0 = mid - MAX_AXIS_TILES / 2
            ty1 = mid + MAX_AXIS_TILES / 2
        }

        val toRender = ArrayList<TileKey>()
        val parentLod = (lod - 1).coerceAtLeast(InfiniteTileMath.MIN_LOD)

        for (ty in ty0..ty1) {
            for (tx in tx0..tx1) {
                val wl = tx * wSize
                val wt = ty * wSize
                dstWorld.set(wl, wt, wl + wSize, wt + wSize)
                val key = TileKey(lod, tx, ty, gen)
                val bmp = lru.get(key)
                if (bmp != null && !bmp.isRecycled) {
                    canvas.drawBitmap(bmp, fullTileSrc, dstWorld, tilePaint)
                } else {
                    var drewParent = false
                    if (parentLod < lod) {
                        val ptx = Math.floorDiv(tx, 2)
                        val pty = Math.floorDiv(ty, 2)
                        val pBmp = lru.get(TileKey(parentLod, ptx, pty, gen))
                        if (pBmp != null && !pBmp.isRecycled) {
                            val half = InfiniteTileMath.TILE_PX / 2
                            val qx = (tx - ptx * 2) * half
                            val qy = (ty - pty * 2) * half
                            parentSrc.set(qx, qy, qx + half, qy + half)
                            canvas.drawBitmap(pBmp, parentSrc, dstWorld, tilePaint)
                            drewParent = true
                        }
                    }
                    if (!drewParent) {
                        drawDirectFallback(canvas, page, drawer, wl, wt, wl + wSize, wt + wSize, exclude, snippetBitmaps)
                    }
                    toRender.add(key)
                }
            }
        }

        // 1-тайловое кольцо предзагрузки вокруг видимой области для плавного панорамирования
        var prefetchCount = 0
        for (ty in (ty0 - 1)..(ty1 + 1)) {
            for (tx in (tx0 - 1)..(tx1 + 1)) {
                if (tx in tx0..tx1 && ty in ty0..ty1) continue
                if (prefetchCount >= MAX_PREFETCH_TILES) break
                val key = TileKey(lod, tx, ty, gen)
                if (lru.get(key) == null && key !in inFlight) {
                    toRender.add(key)
                    prefetchCount++
                }
            }
        }

        if (toRender.isNotEmpty() && !detached) {
            scheduleTiles(toRender, page.paper, drawer.dark, boundTexts, boundSnippets, boundSnippetBitmaps, boundExclude)
        }
    }

    private fun drawDirectFallback(
        canvas: Canvas,
        page: InkPage,
        drawer: PageDrawer,
        wl: Float,
        wt: Float,
        wr: Float,
        wb: Float,
        exclude: Set<Any>,
        snippetBitmaps: Map<String, Bitmap>,
    ) {
        canvas.save()
        canvas.clipRect(wl, wt, wr, wb)
        drawer.drawInfinitePaperBg(canvas, page.paper, wl, wt, wr, wb)
        val strokes = synchronized(indexLock) { spatialIndex.query(wl, wt, wr, wb) }
        val hasExclude = exclude.isNotEmpty()
        for (sn in page.snippets) {
            if (hasExclude && sn in exclude) continue
            val sb = sn.totalBounds()
            if (sb[2] >= wl && sb[0] <= wr && sb[3] >= wt && sb[1] <= wb) {
                drawer.drawSnippet(canvas, sn, snippetBitmaps[sn.fileName])
            }
        }
        for (s in strokes) if (s.tool == Tool.HIGHLIGHTER && (!hasExclude || s !in exclude)) drawer.drawStroke(canvas, s)
        for (t in page.texts) {
            if (hasExclude && t in exclude) continue
            val tb = t.bounds()
            if (tb[2] >= wl && tb[0] <= wr && tb[3] >= wt && tb[1] <= wb) drawer.drawText(canvas, t)
        }
        for (s in strokes) if (s.tool != Tool.HIGHLIGHTER && (!hasExclude || s !in exclude)) drawer.drawStroke(canvas, s)
        canvas.restore()
    }

    private fun scheduleTiles(
        keys: List<TileKey>,
        paper: Paper,
        dark: Boolean,
        textsSnap: List<TextBox>,
        snippetsSnap: List<PageSnippet>,
        snippetBitmapsSnap: Map<String, Bitmap>,
        excludeSnap: Set<Any>,
    ) {
        if (detached) return
        if (executor.isShutdown) executor = newExecutor()
        for (key in keys) {
            if (key.gen != currentGen) continue
            if (!inFlight.add(key)) continue
            try {
                executor.execute {
                    try {
                        if (detached || key.gen != currentGen) return@execute
                        val wSize = InfiniteTileMath.worldTileSize(key.lod)
                        val tScale = InfiniteTileMath.tileScaleForLod(key.lod)
                        val wl = key.tx * wSize
                        val wt = key.ty * wSize
                        val wr = wl + wSize
                        val wb = wt + wSize
                        val strokes = synchronized(indexLock) { spatialIndex.query(wl, wt, wr, wb) }
                        val bmp = obtainBitmap() ?: return@execute
                        synchronized(bgDrawerLock) {
                            if (detached || key.gen != currentGen) {
                                returnToPoolLater(bmp)
                                return@execute
                            }
                            bgDrawer.dark = dark
                            val c = Canvas(bmp)
                            c.save()
                            c.clipRect(0, 0, InfiniteTileMath.TILE_PX, InfiniteTileMath.TILE_PX)
                            c.scale(tScale, tScale)
                            c.translate(-wl, -wt)
                            tileClip.set(wl, wt, wr, wb)
                            bgDrawer.drawInfinitePaperBg(c, paper, wl, wt, wr, wb)
                            val hasExclude = excludeSnap.isNotEmpty()
                            for (sn in snippetsSnap) {
                                if (hasExclude && sn in excludeSnap) continue
                                val sb = sn.totalBounds()
                                if (sb[2] >= wl && sb[0] <= wr && sb[3] >= wt && sb[1] <= wb) {
                                    bgDrawer.drawSnippet(c, sn, snippetBitmapsSnap[sn.fileName])
                                }
                            }
                            for (s in strokes) if (s.tool == Tool.HIGHLIGHTER && (!hasExclude || s !in excludeSnap)) bgDrawer.drawStroke(c, s)
                            for (t in textsSnap) {
                                if (hasExclude && t in excludeSnap) continue
                                val tb = t.bounds()
                                if (tb[2] >= wl && tb[0] <= wr && tb[3] >= wt && tb[1] <= wb) bgDrawer.drawText(c, t)
                            }
                            for (s in strokes) if (s.tool != Tool.HIGHLIGHTER && (!hasExclude || s !in excludeSnap)) bgDrawer.drawStroke(c, s)
                            c.restore()
                        }
                        postUi(Runnable {
                            inFlight.remove(key)
                            if (detached || key.gen != currentGen) {
                                returnToPoolLater(bmp)
                                return@Runnable
                            }
                            lru.put(key, bmp)
                            onTileReady()
                        })
                    } finally {
                        if (detached || key.gen != currentGen) inFlight.remove(key)
                    }
                }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                inFlight.remove(key)
                break
            }
        }
    }

    companion object {
        private const val MAX_AXIS_TILES = 12
        private const val MAX_PREFETCH_TILES = 16
    }
}
