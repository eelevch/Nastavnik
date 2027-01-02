package app.nastavnik.ink

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Чем написан штрих: ручка, полупрозрачный маркер или ровная фигура (без сглаживания и нажима). */
enum class Tool { PEN, HIGHLIGHTER, SHAPE }

/** Напечатанный текст на странице: левый верхний угол, ширина строки, размер шрифта — в единицах страницы. */
class TextBox(val x: Float, val y: Float, val width: Float, val text: String, val size: Float, val color: Int) {
    private var defaultBounds: FloatArray? = null

    fun moved(dx: Float, dy: Float) = TextBox(x + dx, y + dy, width, text, size, color)

    /** Тот же текст, смасштабированный относительно точки (cx, cy). */
    fun scaled(sx: Float, sy: Float, cx: Float, cy: Float): TextBox {
        val avg = ((sx + sy) / 2f).coerceAtLeast(0.05f)
        return TextBox(
            x = cx + (x - cx) * sx,
            y = cy + (y - cy) * sy,
            width = (width * sx).coerceAtLeast(10f),
            text = text,
            size = (size * avg).coerceIn(6f, 160f),
            color = color,
        )
    }

    /** Примерная рамка (точная высота известна только после вёрстки на экране). */
    fun bounds(lines: Int = -1): FloatArray {
        if (lines < 0) {
            defaultBounds?.let { return it }
            val b = floatArrayOf(x, y, x + width, y + estimateLines() * size * LINE_K)
            defaultBounds = b
            return b
        }
        return floatArrayOf(x, y, x + width, y + lines * size * LINE_K)
    }

    fun estimateLines(): Int {
        val perLine = (width / (size * 0.52f)).toInt().coerceAtLeast(1)
        return text.split('\n').sumOf { ((it.length + perLine - 1) / perLine).coerceAtLeast(1) }
    }

    companion object {
        const val LINE_K = 1.3f
    }
}

/** Бумага страницы. Клетка — как в обычной студенческой тетради. */
enum class Paper(val label: String) { GRID("Клетка"), LINED("Линейка"), DOTS("Точки"), BLANK("Чистый") }

/**
 * Штрих в координатах страницы (ширина страницы — [PAGE_W] единиц). [points] — тройки x, y, нажим 0…1.
 * [groupId] != 0 связывает составные части одной фигуры (например, 3D-тела или стрелки), чтобы она выделялась и удалялась целиком.
 * [audioId] != 0 и [audioOffsetMs] >= 0 привязывают штрих к моменту аудиозаписи лекции («Аудио-чернила»).
 */
class Stroke(
    val tool: Tool,
    val color: Int,
    val width: Float,
    val points: FloatArray,
    val groupId: Long = 0L,
    val audioId: Long = 0L,
    val audioOffsetMs: Int = -1,
) {
    val size: Int get() = points.size / 3
    private var cachedBounds: FloatArray? = null

    /** Тот же штрих, сдвинутый на (dx, dy). */
    fun moved(dx: Float, dy: Float, newGroupId: Long = groupId) = Stroke(tool, color, width, FloatArray(points.size) { i ->
        when (i % 3) { 0 -> points[i] + dx; 1 -> points[i] + dy; else -> points[i] }
    }, newGroupId, audioId, audioOffsetMs)

    /** Тот же штрих, смасштабированный относительно точки (cx, cy). */
    fun scaled(sx: Float, sy: Float, cx: Float, cy: Float): Stroke {
        val avg = ((sx + sy) / 2f).coerceAtLeast(0.05f)
        val np = FloatArray(points.size) { i ->
            when (i % 3) {
                0 -> cx + (points[i] - cx) * sx
                1 -> cy + (points[i] - cy) * sy
                else -> points[i]
            }
        }
        return Stroke(tool, color, (width * avg).coerceIn(0.5f, 80f), np, groupId, audioId, audioOffsetMs)
    }

    fun recolored(c: Int) = Stroke(tool, c, width, points, groupId, audioId, audioOffsetMs)
    fun withGroup(id: Long) = if (groupId == id) this else Stroke(tool, color, width, points, id, audioId, audioOffsetMs)
    fun withAudio(id: Long, offsetMs: Int) =
        if (audioId == id && audioOffsetMs == offsetMs) this else Stroke(tool, color, width, points, groupId, id, offsetMs)
    fun x(i: Int) = points[i * 3]
    fun y(i: Int) = points[i * 3 + 1]
    fun p(i: Int) = points[i * 3 + 2]

    /** Рамка штриха с запасом на толщину (кэшируется, так как точки штриха неизменны). */
    fun bounds(): FloatArray {
        cachedBounds?.let { return it }
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        var i = 0
        val len = points.size
        while (i + 1 < len) {
            val px = points[i]
            val py = points[i + 1]
            if (px < l) l = px
            if (px > r) r = px
            if (py < t) t = py
            if (py > b) b = py
            i += 3
        }
        val pad = width
        val res = floatArrayOf(l - pad, t - pad, r + pad, b + pad)
        cachedBounds = res
        return res
    }
}

/** Закладка на бесконечном полотне (или обычном листе): точка в координатах страницы и масштаб. */
data class CanvasBookmark(
    val id: Long,
    val title: String,
    val x: Float,
    val y: Float,
    val zoom: Float = 1f,
)

/**
 * Вырезка из учебника на листе тетради с живой обратной ссылкой на книгу и страницу (0-based).
 * Рисуется под штрихами — поверх неё можно писать, подчёркивать и делать пометки стилусом.
 */
data class PageSnippet(
    val id: Long,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val fileName: String,
    val bookId: String = "",
    val bookTitle: String = "",
    val bookPage: Int = 0,
) {
    fun moved(dx: Float, dy: Float): PageSnippet = copy(x = x + dx, y = y + dy)

    fun scaled(sx: Float, sy: Float, cx: Float, cy: Float): PageSnippet = copy(
        x = cx + (x - cx) * sx,
        y = cy + (y - cy) * sy,
        width = (width * sx).coerceIn(MIN_W, MAX_W),
        height = (height * sy).coerceIn(MIN_H, MAX_H),
    )

    /** Рамка самой картинки вырезки (l, t, r, b). */
    fun bounds(): FloatArray = floatArrayOf(x, y, x + width, y + height)

    /** Короткая подпись источника под вырезкой, например «Фихтенгольц, с. 142». */
    fun badgeLabel(): String {
        val cleanTitle = bookTitle.trim().let { if (it.length > 26) it.take(25).trimEnd() + "…" else it }
        val pageNum = (bookPage + 1).coerceAtLeast(1)
        return when {
            cleanTitle.isNotBlank() && bookId.isNotBlank() -> "$cleanTitle, с. $pageNum"
            cleanTitle.isNotBlank() -> cleanTitle
            bookId.isNotBlank() -> "Учебник, с. $pageNum"
            else -> ""
        }
    }

    /** Геометрия кликабельного бейджа-ссылки под вырезкой (l, t, r, b) или null, если подписи нет. */
    fun badgeBounds(): FloatArray? {
        val label = badgeLabel()
        if (label.isEmpty()) return null
        val estW = (label.length * 7.8f + 34f).coerceIn(96f, maxOf(width, 280f))
        val top = y + height + BADGE_GAP
        return floatArrayOf(x, top, x + estW, top + BADGE_H)
    }

    /** Полная рамка вырезки вместе с её бейджем источника. */
    fun totalBounds(): FloatArray {
        val bb = badgeBounds()
        return if (bb == null) bounds() else floatArrayOf(x, y, maxOf(x + width, bb[2]), bb[3])
    }

    companion object {
        const val MIN_W = 48f
        const val MIN_H = 32f
        const val MAX_W = PAGE_W * 4f
        const val MAX_H = PAGE_W * 6f
        const val BADGE_GAP = 5f
        const val BADGE_H = 26f
    }
}

/**
 * Страница тетради: бумага, необязательная картинка-подложка (фото тетради или страница PDF), вырезки из учебников и штрихи.
 * Высота в единицах страницы: у бумаги — как у листа A4, у картинки — по её пропорциям.
 * При [infinite] == true страница работает как бесконечное полотно без границ A4.
 */
class InkPage(
    val id: Long,
    var paper: Paper,
    /** Имя файла подложки в папке тетради или null. */
    val background: String? = null,
    val height: Float = A4_H,
    val strokes: MutableList<Stroke> = mutableListOf(),
    val texts: MutableList<TextBox> = mutableListOf(),
    var infinite: Boolean = false,
    val bookmarks: MutableList<CanvasBookmark> = mutableListOf(),
    val snippets: MutableList<PageSnippet> = mutableListOf(),
) {
    /** Растёт при каждом изменении — по нему перерисовываются превью и снимки для наставника. */
    var version: Long = 0
        private set

    fun touch() {
        version++
    }

    fun set(newStrokes: List<Stroke>, newTexts: List<TextBox>) {
        strokes.clear(); strokes.addAll(newStrokes)
        texts.clear(); texts.addAll(newTexts)
    }

    fun set(newStrokes: List<Stroke>, newTexts: List<TextBox>, newSnippets: List<PageSnippet>) {
        set(newStrokes, newTexts)
        snippets.clear(); snippets.addAll(newSnippets)
    }

    /** Границы всего содержимого страницы (l, t, r, b) или null, если страница пуста. */
    fun contentBounds(): FloatArray? {
        var l = Float.MAX_VALUE
        var t = Float.MAX_VALUE
        var r = -Float.MAX_VALUE
        var b = -Float.MAX_VALUE
        for (s in strokes) {
            val sb = s.bounds()
            if (sb[0] < l) l = sb[0]
            if (sb[1] < t) t = sb[1]
            if (sb[2] > r) r = sb[2]
            if (sb[3] > b) b = sb[3]
        }
        for (tx in texts) {
            val tb = tx.bounds()
            if (tb[0] < l) l = tb[0]
            if (tb[1] < t) t = tb[1]
            if (tb[2] > r) r = tb[2]
            if (tb[3] > b) b = tb[3]
        }
        for (sn in snippets) {
            val snb = sn.totalBounds()
            if (snb[0] < l) l = snb[0]
            if (snb[1] < t) t = snb[1]
            if (snb[2] > r) r = snb[2]
            if (snb[3] > b) b = snb[3]
        }
        return if (l <= r && t <= b) floatArrayOf(l, t, r, b) else null
    }

    /** Расширяет набор выбранных штрихов до цельных фигур: если задет хоть один штрих группы, берутся все её штрихи. */
    fun expandGroups(picked: Collection<Stroke>): List<Stroke> {
        if (picked.isEmpty()) return emptyList()
        val gids = HashSet<Long>()
        for (s in picked) if (s.groupId != 0L) gids += s.groupId
        if (gids.isEmpty()) return if (picked is List<Stroke>) picked else picked.toList()
        val seen = HashSet<Stroke>(picked)
        val out = ArrayList<Stroke>(picked.size + 8)
        for (s in strokes) {
            if (s in seen || (s.groupId != 0L && s.groupId in gids)) out += s
        }
        return out
    }

    /** Потокобезопасная копия страницы (для сохранения на IO и фонового рендера без ConcurrentModificationException). */
    fun snapshot(): InkPage = InkPage(
        id = id,
        paper = paper,
        background = background,
        height = height,
        strokes = ArrayList(strokes),
        texts = ArrayList(texts),
        infinite = infinite,
        bookmarks = ArrayList(bookmarks),
        snippets = ArrayList(snippets),
    ).also { copy ->
        copy.version = version
    }
}

const val PAGE_W = 1000f
const val A4_H = 1414f

/** Сглаживание и контур штриха переменной толщины — чтобы линия была как от настоящей ручки. */
object StrokeGeometry {
    /**
     * Сглаживает точки (скользящее среднее по соседям) — убирает дрожание руки, не съедая углы букв.
     */
    fun smooth(points: FloatArray, passes: Int = 1): FloatArray {
        var src = points
        repeat(passes) {
            val n = src.size / 3
            if (n < 3) return src
            val out = src.copyOf()
            for (i in 1 until n - 1) {
                out[i * 3] = (src[(i - 1) * 3] + 2 * src[i * 3] + src[(i + 1) * 3]) / 4f
                out[i * 3 + 1] = (src[(i - 1) * 3 + 1] + 2 * src[i * 3 + 1] + src[(i + 1) * 3 + 1]) / 4f
            }
            src = out
        }
        return src
    }

    /** Толщина в точке: от нажима, но не тоньше трети и не толще полутора базовых. */
    fun widthAt(base: Float, pressure: Float, tool: Tool): Float =
        if (tool != Tool.PEN) base else base * (0.35f + 1.15f * pressure.coerceIn(0f, 1f)).coerceIn(0.35f, 1.5f)

    /**
     * Контур штриха: левый край вперёд, правый назад — замкнутый многоугольник x0,y0,x1,y1…
     * Концы скругляются полукругами. Одна точка — кружок.
     */
    fun outline(s: Stroke): FloatArray {
        val pts = if (s.tool == Tool.PEN) smooth(s.points) else s.points
        val n = pts.size / 3
        if (n == 0) return FloatArray(0)
        if (n == 1) return circle(pts[0], pts[1], widthAt(s.width, pts[2], s.tool) / 2)
        val left = ArrayList<Float>(n * 2 + 32)
        val right = ArrayList<Float>(n * 2 + 32)
        var lastAngle = 0f
        for (i in 0 until n) {
            val x = pts[i * 3]
            val y = pts[i * 3 + 1]
            val (dx, dy) = if (i == 0) {
                pts[3] - x to pts[4] - y
            } else if (i == n - 1) {
                x - pts[(i - 1) * 3] to y - pts[(i - 1) * 3 + 1]
            } else {
                pts[(i + 1) * 3] - pts[(i - 1) * 3] to pts[(i + 1) * 3 + 1] - pts[(i - 1) * 3 + 1]
            }
            val angle = if (abs(dx) + abs(dy) < 1e-4f) lastAngle else atan2(dy, dx)
            lastAngle = angle
            val hw = widthAt(s.width, pts[i * 3 + 2], s.tool) / 2
            val nx = -sin(angle) * hw
            val ny = cos(angle) * hw
            left += x + nx; left += y + ny
            right += x - nx; right += y - ny
        }
        val out = ArrayList<Float>(left.size + right.size + 64)
        out.addAll(left)
        // Скругление конца: полукруг от левого края к правому.
        cap(out, pts[(n - 1) * 3], pts[(n - 1) * 3 + 1], widthAt(s.width, pts[(n - 1) * 3 + 2], s.tool) / 2, lastAngleOf(pts, n - 1), true)
        for (i in right.size / 2 - 1 downTo 0) {
            out += right[i * 2]; out += right[i * 2 + 1]
        }
        cap(out, pts[0], pts[1], widthAt(s.width, pts[2], s.tool) / 2, lastAngleOf(pts, 0), false)
        return out.toFloatArray()
    }

    private fun lastAngleOf(pts: FloatArray, i: Int): Float {
        val n = pts.size / 3
        val a = if (i == 0) 0 else i - 1
        val b = if (i == 0) 1 else i
        if (n < 2) return 0f
        return atan2(pts[b * 3 + 1] - pts[a * 3 + 1], pts[b * 3] - pts[a * 3])
    }

    private fun cap(out: ArrayList<Float>, cx: Float, cy: Float, r: Float, angle: Float, end: Boolean) {
        // На конце обходим от левой нормали через «вперёд» к правой; на начале — через «назад».
        val start = angle + (Math.PI / 2).toFloat() * if (end) 1 else -1
        val steps = 8
        for (k in 1 until steps) {
            val a = start - (Math.PI.toFloat() * k / steps) * if (end) 1 else -1
            out += cx + cos(a) * r; out += cy + sin(a) * r
        }
    }

    private fun circle(cx: Float, cy: Float, r: Float): FloatArray {
        val steps = 12
        return FloatArray(steps * 2) { i ->
            val a = (2 * Math.PI * (i / 2) / steps).toFloat()
            if (i % 2 == 0) cx + cos(a) * r else cy + sin(a) * r
        }
    }

    /** Штрихи, которые задевает ластик в точке (x, y) радиусом [r]. */
    fun hit(strokes: List<Stroke>, x: Float, y: Float, r: Float): List<Stroke> = strokes.filter { s ->
        val b = s.bounds()
        if (x < b[0] - r || x > b[2] + r || y < b[1] - r || y > b[3] + r) return@filter false
        val reach = r + s.width / 2
        if (s.size == 1) return@filter hypot(s.x(0) - x, s.y(0) - y) <= reach
        (0 until s.size - 1).any { i -> segmentDistance(x, y, s.x(i), s.y(i), s.x(i + 1), s.y(i + 1)) <= reach }
    }

    fun segmentDistance(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    /** Прореживает точки: соседние ближе [minDist] единиц не нужны — штрих легче и плавнее. */
    fun thin(points: FloatArray, minDist: Float): FloatArray {
        val n = points.size / 3
        if (n <= 2) return points
        val out = FloatArray(points.size)
        out[0] = points[0]; out[1] = points[1]; out[2] = points[2]
        var count = 3
        var lx = points[0]
        var ly = points[1]
        for (i in 1 until n - 1) {
            val x = points[i * 3]
            val y = points[i * 3 + 1]
            if (hypot(x - lx, y - ly) >= minDist) {
                out[count++] = x
                out[count++] = y
                out[count++] = points[i * 3 + 2]
                lx = x; ly = y
            }
        }
        val last = (n - 1) * 3
        out[count++] = points[last]
        out[count++] = points[last + 1]
        out[count++] = points[last + 2]
        return if (count == out.size) out else out.copyOf(count)
    }
}

/**
 * Штрих, готовый к рисованию: отрезки, сгруппированные по толщине. Каждый отрезок рисуется линией
 * со скруглёнными концами — соседние отрезки перекрываются, поэтому линия сплошная при любых разворотах
 * пера (у контура-многоугольника на развороте «перекручивается» заливка, и часть буквы пропадает).
 */
class StrokeLines(
    /** Толщина каждой группы. */
    val widths: FloatArray,
    /** Отрезки группы: x0,y0,x1,y1 подряд — прямо для Canvas.drawLines. */
    val lines: Array<FloatArray>,
    /** Штрих-точка (одно касание): x, y, радиус; иначе пусто. */
    val dot: FloatArray,
)

object InkCurve {
    private const val MAX_BUCKET = 64

    /**
     * Плавная кривая через точки пера: между серединами соседних отрезков — квадратичная кривая
     * с вершиной в точке пера. Концы штриха не сдвигаются; нажим сглаживается по соседям.
     */
    fun curve(points: FloatArray, step: Float = 1.6f): FloatArray {
        val n = points.size / 3
        if (n < 3) return points
        val p = FloatArray(n) { i ->
            val a = points[(maxOf(i - 1, 0)) * 3 + 2]
            val b = points[i * 3 + 2]
            val c = points[(minOf(i + 1, n - 1)) * 3 + 2]
            (a + 2 * b + c) / 4f
        }
        var out = FloatArray(maxOf(points.size * 3, 24))
        var outSize = 0
        fun add(x: Float, y: Float, pr: Float) {
            if (outSize + 3 > out.size) out = out.copyOf(out.size * 2)
            out[outSize++] = x
            out[outSize++] = y
            out[outSize++] = pr
        }
        add(points[0], points[1], p[0])
        var sx = points[0]
        var sy = points[1]
        var sp = p[0]
        for (i in 1 until n - 1) {
            val cx = points[i * 3]
            val cy = points[i * 3 + 1]
            val ex = (cx + points[(i + 1) * 3]) / 2
            val ey = (cy + points[(i + 1) * 3 + 1]) / 2
            val ep = (p[i] + p[i + 1]) / 2
            val len = hypot(cx - sx, cy - sy) + hypot(ex - cx, ey - cy)
            val k = (len / step).toInt().coerceIn(1, 12)
            for (j in 1..k) {
                val t = j / k.toFloat()
                val u = 1 - t
                add(
                    u * u * sx + 2 * u * t * cx + t * t * ex,
                    u * u * sy + 2 * u * t * cy + t * t * ey,
                    u * sp + t * ep,
                )
            }
            sx = ex; sy = ey; sp = ep
        }
        add(points[(n - 1) * 3], points[(n - 1) * 3 + 1], p[n - 1])
        return if (outSize == out.size) out else out.copyOf(outSize)
    }

    /** Отрезки штриха ручки, сгруппированные по толщине (шаг — 4 % базовой) без аллокации боксированных Float. */
    fun lines(s: Stroke): StrokeLines {
        val n0 = s.size
        if (n0 == 0) return StrokeLines(FloatArray(0), emptyArray(), FloatArray(0))
        // Фигуры — без сглаживания: углы прямоугольника должны остаться острыми.
        val pts = if (s.tool == Tool.SHAPE) s.points else curve(s.points)
        val n = pts.size / 3
        val tiny = s.width * 0.02f
        // Одно касание или все точки в одном месте — точка.
        var moved = false
        for (i in 1 until n) if (hypot(pts[i * 3] - pts[0], pts[i * 3 + 1] - pts[1]) > tiny) { moved = true; break }
        if (!moved) {
            val r = StrokeGeometry.widthAt(s.width, pts[2], s.tool) / 2
            return StrokeLines(FloatArray(0), emptyArray(), floatArrayOf(pts[0], pts[1], r))
        }
        val quantum = maxOf(s.width * 0.04f, 0.04f)
        val buckets = arrayOfNulls<FloatArray>(MAX_BUCKET)
        val sizes = IntArray(MAX_BUCKET)
        var activeBuckets = 0
        for (i in 0 until n - 1) {
            val x0 = pts[i * 3]; val y0 = pts[i * 3 + 1]
            val x1 = pts[(i + 1) * 3]; val y1 = pts[(i + 1) * 3 + 1]
            if (x0 == x1 && y0 == y1) continue
            val w = StrokeGeometry.widthAt(s.width, (pts[i * 3 + 2] + pts[(i + 1) * 3 + 2]) / 2, s.tool)
            val key = Math.round(w / quantum).coerceIn(0, MAX_BUCKET - 1)
            var b = buckets[key]
            val sz = sizes[key]
            if (b == null) {
                b = FloatArray(64)
                buckets[key] = b
                activeBuckets++
            } else if (sz + 4 > b.size) {
                b = b.copyOf(b.size * 2)
                buckets[key] = b
            }
            b[sz] = x0; b[sz + 1] = y0; b[sz + 2] = x1; b[sz + 3] = y1
            sizes[key] = sz + 4
        }
        val widths = FloatArray(activeBuckets)
        val lineArrays = Array(activeBuckets) { FloatArray(0) }
        var idx = 0
        for (key in 0 until MAX_BUCKET) {
            val b = buckets[key] ?: continue
            val sz = sizes[key]
            widths[idx] = key * quantum
            lineArrays[idx] = if (sz == b.size) b else b.copyOf(sz)
            idx++
        }
        return StrokeLines(widths, lineArrays, FloatArray(0))
    }
}

/** Отмена и повтор: что сделали со штрихами страницы. */
sealed interface InkEdit {
    data class Added(val stroke: Stroke) : InkEdit
    data class Erased(val strokes: List<Pair<Int, Stroke>>) : InkEdit
    data class Cleared(val strokes: List<Stroke>) : InkEdit

    /** Любая сложная правка (лассо, частичный ластик, текст, цвет, вырезки): страница «до» и «после». */
    data class Replace(
        val beforeStrokes: List<Stroke>,
        val beforeTexts: List<TextBox>,
        val afterStrokes: List<Stroke>,
        val afterTexts: List<TextBox>,
        val beforeSnippets: List<PageSnippet>? = null,
        val afterSnippets: List<PageSnippet>? = null,
    ) : InkEdit
}

class UndoStack {
    private val done = ArrayDeque<InkEdit>()
    private val undone = ArrayDeque<InkEdit>()

    val canUndo: Boolean get() = done.isNotEmpty()
    val canRedo: Boolean get() = undone.isNotEmpty()

    fun push(e: InkEdit) {
        done.addLast(e)
        if (done.size > LIMIT) done.removeFirst()
        undone.clear()
    }

    fun undo(page: InkPage): Boolean {
        val e = done.removeLastOrNull() ?: return false
        when (e) {
            is InkEdit.Added -> page.strokes.remove(e.stroke)
            is InkEdit.Erased -> e.strokes.sortedBy { it.first }.forEach { (i, s) -> page.strokes.add(i.coerceAtMost(page.strokes.size), s) }
            is InkEdit.Cleared -> page.strokes.addAll(e.strokes)
            is InkEdit.Replace -> if (e.beforeSnippets != null) {
                page.set(e.beforeStrokes, e.beforeTexts, e.beforeSnippets)
            } else {
                page.set(e.beforeStrokes, e.beforeTexts)
            }
        }
        undone.addLast(e)
        page.touch()
        return true
    }

    fun redo(page: InkPage): Boolean {
        val e = undone.removeLastOrNull() ?: return false
        when (e) {
            is InkEdit.Added -> page.strokes.add(e.stroke)
            is InkEdit.Erased -> page.strokes.removeAll(e.strokes.map { it.second }.toSet())
            is InkEdit.Cleared -> page.strokes.clear()
            is InkEdit.Replace -> if (e.afterSnippets != null) {
                page.set(e.afterStrokes, e.afterTexts, e.afterSnippets)
            } else {
                page.set(e.afterStrokes, e.afterTexts)
            }
        }
        done.addLast(e)
        page.touch()
        return true
    }

    fun clear() {
        done.clear()
        undone.clear()
    }

    companion object {
        private const val LIMIT = 200
    }
}

/** Двоичный формат страницы: компактно и быстро даже для тысяч штрихов. */
object InkFormat {
    private const val MAGIC = 0x4E4B4931 // «NKI1» — старые страницы, без текста
    private const val MAGIC2 = 0x4E4B4932 // «NKI2» — с напечатанным текстом
    private const val MAGIC3 = 0x4E4B4933 // «NKI3» — с бесконечным полотном, закладками, аудио-чернилами и вырезками
    private const val AUDIO_TAG = 0x41554431 // «AUD1» — опциональный хвост таймкодов аудио-чернил
    private const val SNIP_TAG = 0x534E4950 // «SNIP» — опциональный хвост вырезок из учебников

    fun write(page: InkPage, out: OutputStream) {
        val o = DataOutputStream(out.buffered(16384))
        val validStrokes = page.strokes.filter { it.size > 0 && it.points.all(Float::isFinite) }
        val validSnippets = page.snippets.filter {
            it.fileName.isNotBlank() && '/' !in it.fileName && '\\' !in it.fileName &&
                it.x.isFinite() && it.y.isFinite() && it.width.isFinite() && it.height.isFinite() &&
                it.width > 1f && it.height > 1f
        }
        val hasGroups = validStrokes.any { it.groupId != 0L }
        val hasAudio = validStrokes.any { it.audioId != 0L && it.audioOffsetMs >= 0 }
        val hasSnippets = validSnippets.isNotEmpty()
        val extended = page.infinite || page.bookmarks.isNotEmpty() || hasGroups || hasAudio || hasSnippets
        o.writeInt(if (extended) MAGIC3 else MAGIC2)
        o.writeLong(page.id)
        o.writeUTF(page.paper.name)
        o.writeUTF(page.background.orEmpty().take(512))
        o.writeFloat(page.height)
        o.writeInt(validStrokes.size)
        val byteBuf = ByteArray(8192)
        val floatBuf = java.nio.ByteBuffer.wrap(byteBuf).asFloatBuffer()
        val chunkFloats = byteBuf.size / 4
        for (s in validStrokes) {
            o.writeByte(s.tool.ordinal)
            o.writeInt(s.color)
            o.writeFloat(s.width)
            o.writeInt(s.size)
            val pts = s.points
            var off = 0
            while (off < pts.size) {
                val count = minOf(chunkFloats, pts.size - off)
                floatBuf.clear()
                floatBuf.put(pts, off, count)
                o.write(byteBuf, 0, count * 4)
                off += count
            }
        }
        o.writeInt(page.texts.size)
        for (t in page.texts) {
            o.writeFloat(t.x); o.writeFloat(t.y); o.writeFloat(t.width); o.writeFloat(t.size)
            o.writeInt(t.color)
            o.writeUTF(t.text.take(20_000))
        }
        if (extended) {
            o.writeBoolean(page.infinite)
            o.writeInt(page.bookmarks.size)
            for (bm in page.bookmarks) {
                o.writeLong(bm.id)
                o.writeUTF(bm.title.take(64))
                o.writeFloat(bm.x)
                o.writeFloat(bm.y)
                o.writeFloat(bm.zoom)
            }
            val grouped = validStrokes.mapIndexedNotNull { idx, s -> if (s.groupId != 0L) idx to s.groupId else null }
            o.writeInt(grouped.size)
            for ((idx, gid) in grouped) {
                o.writeInt(idx)
                o.writeLong(gid)
            }
            if (hasAudio) {
                val tagged = validStrokes.mapIndexedNotNull { idx, s ->
                    if (s.audioId != 0L && s.audioOffsetMs >= 0) Triple(idx, s.audioId, s.audioOffsetMs) else null
                }
                o.writeInt(AUDIO_TAG)
                o.writeInt(tagged.size)
                for ((idx, aid, off) in tagged) {
                    o.writeInt(idx)
                    o.writeLong(aid)
                    o.writeInt(off)
                }
            }
            if (hasSnippets) {
                o.writeInt(SNIP_TAG)
                o.writeInt(validSnippets.size)
                for (sn in validSnippets) {
                    o.writeLong(sn.id)
                    o.writeFloat(sn.x)
                    o.writeFloat(sn.y)
                    o.writeFloat(sn.width)
                    o.writeFloat(sn.height)
                    o.writeUTF(sn.fileName.take(256))
                    o.writeUTF(sn.bookId.take(128))
                    o.writeUTF(sn.bookTitle.take(160))
                    o.writeInt(sn.bookPage.coerceAtLeast(0))
                }
            }
        }
        o.flush()
    }

    fun read(input: InputStream): InkPage {
        val i = DataInputStream(input.buffered(16384))
        val magic = i.readInt()
        require(magic == MAGIC || magic == MAGIC2 || magic == MAGIC3) { "не страница тетради" }
        val id = i.readLong()
        val paper = runCatching { Paper.valueOf(i.readUTF()) }.getOrDefault(Paper.GRID)
        val bg = i.readUTF().takeIf { it.isNotBlank() && it != "." && it != ".." && '/' !in it && '\\' !in it }
        val rawHeight = i.readFloat()
        val height = if (rawHeight.isFinite() && rawHeight in 100f..100_000f) rawHeight else A4_H
        val count = i.readInt()
        require(count in 0..50_000) { "некорректное число штрихов: $count" }
        val strokes = ArrayList<Stroke>(count.coerceAtMost(4096))
        val byteBuf = ByteArray(8192)
        val floatBuf = java.nio.ByteBuffer.wrap(byteBuf).asFloatBuffer()
        val chunkFloats = byteBuf.size / 4
        repeat(count) {
            val tool = Tool.entries.getOrElse(i.readUnsignedByte()) { Tool.PEN }
            val color = i.readInt()
            val rawWidth = i.readFloat()
            val width = if (rawWidth.isFinite() && rawWidth in 0.2f..200f) rawWidth else 3.2f
            val n = i.readInt()
            require(n in 0..200_000) { "некорректное число точек: $n" }
            val totalFloats = n * 3
            val pts = FloatArray(totalFloats)
            var off = 0
            while (off < totalFloats) {
                val chunk = minOf(chunkFloats, totalFloats - off)
                i.readFully(byteBuf, 0, chunk * 4)
                floatBuf.position(0)
                floatBuf.get(pts, off, chunk)
                off += chunk
            }
            if (n > 0 && pts.all { it.isFinite() }) strokes += Stroke(tool, color, width, pts)
        }
        val texts = ArrayList<TextBox>()
        if (magic == MAGIC2 || magic == MAGIC3) {
            val tCount = i.readInt()
            require(tCount in 0..5_000) { "некорректное число текстов: $tCount" }
            repeat(tCount) {
                val x = i.readFloat().let { if (it.isFinite()) it else 0f }
                val y = i.readFloat().let { if (it.isFinite()) it else 0f }
                val w = i.readFloat().let { if (it.isFinite() && it > 10f) it else 200f }
                val size = i.readFloat().let { if (it.isFinite() && it > 2f) it else 22f }
                val color = i.readInt()
                texts += TextBox(x, y, w, i.readUTF(), size, color)
            }
        }
        var infinite = false
        val bookmarks = ArrayList<CanvasBookmark>()
        val snippets = ArrayList<PageSnippet>()
        if (magic == MAGIC3) {
            infinite = i.readBoolean()
            val bmCount = i.readInt()
            require(bmCount in 0..500) { "некорректное число закладок: $bmCount" }
            repeat(bmCount) {
                val bmId = i.readLong()
                val title = i.readUTF().take(64)
                val bx = i.readFloat().let { if (it.isFinite()) it else 0f }
                val by = i.readFloat().let { if (it.isFinite()) it else 0f }
                val bz = i.readFloat().let { if (it.isFinite() && it in 0.1f..10f) it else 1f }
                bookmarks += CanvasBookmark(bmId, title, bx, by, bz)
            }
            val gCount = runCatching { i.readInt() }.getOrDefault(0)
            if (gCount in 1..50_000) {
                repeat(gCount) {
                    val idx = i.readInt()
                    val gid = i.readLong()
                    if (idx in strokes.indices && gid != 0L) {
                        strokes[idx] = strokes[idx].withGroup(gid)
                    }
                }
            }
            while (true) {
                val nextTag = runCatching { i.readInt() }.getOrNull() ?: break
                when (nextTag) {
                    AUDIO_TAG -> {
                        val aCount = runCatching { i.readInt() }.getOrDefault(0)
                        if (aCount in 1..50_000) {
                            repeat(aCount) {
                                val idx = i.readInt()
                                val aid = i.readLong()
                                val off = i.readInt()
                                if (idx in strokes.indices && aid != 0L && off >= 0) {
                                    strokes[idx] = strokes[idx].withAudio(aid, off)
                                }
                            }
                        } else if (aCount < 0) {
                            break
                        }
                    }
                    SNIP_TAG -> {
                        val sCount = runCatching { i.readInt() }.getOrDefault(0)
                        if (sCount in 1..500) {
                            repeat(sCount) {
                                val sid = i.readLong()
                                val sx = i.readFloat().let { if (it.isFinite()) it else 0f }
                                val sy = i.readFloat().let { if (it.isFinite()) it else 0f }
                                val sw = i.readFloat().let { if (it.isFinite() && it >= PageSnippet.MIN_W) it.coerceAtMost(PageSnippet.MAX_W) else 320f }
                                val sh = i.readFloat().let { if (it.isFinite() && it >= PageSnippet.MIN_H) it.coerceAtMost(PageSnippet.MAX_H) else 220f }
                                val fname = i.readUTF().takeIf { it.isNotBlank() && it != "." && it != ".." && '/' !in it && '\\' !in it }
                                val bookId = i.readUTF().take(128)
                                val bookTitle = i.readUTF().take(160)
                                val bookPage = i.readInt().coerceAtLeast(0)
                                if (fname != null) {
                                    snippets += PageSnippet(sid, sx, sy, sw, sh, fname, bookId, bookTitle, bookPage)
                                }
                            }
                        } else if (sCount < 0) {
                            break
                        }
                    }
                    else -> break
                }
            }
        }
        return InkPage(id, paper, bg, height, strokes, texts, infinite, bookmarks, snippets)
    }
}
