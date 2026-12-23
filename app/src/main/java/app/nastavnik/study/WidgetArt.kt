package app.nastavnik.study

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import app.nastavnik.ink.PageDrawer
import java.io.File

/**
 * Компактная генерация чётких скруглённых Bitmap-элементов для RemoteViews
 * (прогресс-бары и скруглённые миниатюры страниц конспектов с поддержкой тёмной темы).
 */
object WidgetArt {

    /** Горизонтальная скруглённая полоса прогресса пары с точным цветом типа занятия. */
    fun progressBarBitmap(widthPx: Int, heightPx: Int, progress: Float, colorArgb: Int): Bitmap {
        val w = widthPx.coerceIn(64, 960)
        val h = heightPx.coerceIn(4, 24)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = h * 0.5f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.argb(46, Color.red(colorArgb), Color.green(colorArgb), Color.blue(colorArgb))
        c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), r, r, p)

        val fillW = (w * progress.coerceIn(0.05f, 1f)).coerceAtLeast(h.toFloat())
        p.color = colorArgb
        c.drawRoundRect(0f, 0f, fillW, h.toFloat(), r, r, p)
        return bmp
    }

    /** Белая скруглённая полоса прогресса поверх фирменной синей карточки. */
    fun progressBarOnBlueBitmap(widthPx: Int, heightPx: Int, progress: Float): Bitmap {
        val w = widthPx.coerceIn(64, 960)
        val h = heightPx.coerceIn(4, 24)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = h * 0.5f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0x4DFFFFFF
        c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), r, r, p)

        val fillW = (w * progress.coerceIn(0.06f, 1f)).coerceAtLeast(h.toFloat())
        p.color = Color.WHITE
        c.drawRoundRect(0f, 0f, fillW, h.toFloat(), r, r, p)
        return bmp
    }

    /**
     * Скруглённое превью страницы конспекта для виджета «Тетради».
     * Если `thumb.jpg` существует — аккуратно кропает верх листа (в тёмной теме мягко приглушает бумагу);
     * иначе рисует опрятный лист в клетку в цветах текущей темы.
     */
    fun notebookThumbBitmap(
        file: File?,
        widthPx: Int,
        heightPx: Int,
        radiusPx: Float,
        hasAudio: Boolean,
        isNight: Boolean = false,
    ): Bitmap {
        val w = widthPx.coerceIn(72, 360)
        val h = heightPx.coerceIn(80, 440)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())
        val clip = Path().apply { addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW) }

        c.save()
        c.clipPath(clip)
        c.drawColor(if (isNight) 0xFF242834.toInt() else PageDrawer.PAPER)

        val decoded = file?.takeIf { it.exists() && it.length() > 0L }?.let { decodeSampled(it, w, h) }
        if (decoded != null) {
            try {
                val srcRatio = decoded.width.toFloat() / decoded.height.coerceAtLeast(1)
                val dstRatio = w.toFloat() / h.coerceAtLeast(1)
                val srcRect = if (srcRatio < dstRatio) {
                    val cropH = (decoded.width / dstRatio).toInt().coerceIn(1, decoded.height)
                    Rect(0, 0, decoded.width, cropH)
                } else {
                    val cropW = (decoded.height * dstRatio).toInt().coerceIn(1, decoded.width)
                    val left = (decoded.width - cropW) / 2
                    Rect(left, 0, left + cropW, decoded.height)
                }
                val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                if (isNight) {
                    // Мягко снижаем слепящую яркость белой бумаги на тёмном виджете, сохраняя читаемость чернил
                    val cm = ColorMatrix().apply {
                        setScale(0.90f, 0.91f, 0.94f, 1f)
                    }
                    bp.colorFilter = ColorMatrixColorFilter(cm)
                }
                c.drawBitmap(decoded, srcRect, rect, bp)
            } finally {
                decoded.recycle()
            }
        } else {
            val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isNight) 0xFF303647.toInt() else PageDrawer.RULE
                strokeWidth = 1.2f
            }
            val step = (w / 7.5f).coerceAtLeast(12f)
            var x = step
            while (x < w) {
                c.drawLine(x, 0f, x, h.toFloat(), gridPaint)
                x += step
            }
            var y = step
            while (y < h) {
                c.drawLine(0f, y, w.toFloat(), y, gridPaint)
                y += step
            }
            val marginPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isNight) 0x45F07878 else PageDrawer.MARGIN
                strokeWidth = 1.5f
            }
            c.drawLine(w - step * 1.25f, 0f, w - step * 1.25f, h.toFloat(), marginPaint)

            // Деликатные декоративные «строки заголовка», чтобы чистый лист выглядел эстетично
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isNight) 0x40CBD5E8 else 0x2614151A
                strokeWidth = (h * 0.022f).coerceIn(2.5f, 4.5f)
                strokeCap = Paint.Cap.ROUND
            }
            c.drawLine(w * 0.14f, h * 0.18f, w * 0.54f, h * 0.18f, linePaint)
            linePaint.color = if (isNight) 0x26CBD5E8 else 0x1614151A
            linePaint.strokeWidth = (h * 0.015f).coerceIn(2f, 3f)
            c.drawLine(w * 0.14f, h * 0.28f, w * 0.68f, h * 0.28f, linePaint)
            c.drawLine(w * 0.14f, h * 0.36f, w * 0.46f, h * 0.36f, linePaint)
        }

        if (hasAudio) {
            val badgeR = (w * 0.10f).coerceIn(10f, 17f)
            val cx = w - badgeR - 9f
            val cy = badgeR + 9f
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF02563EB.toInt() }
            val fg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                strokeWidth = (badgeR * 0.24f).coerceAtLeast(1.8f)
                strokeCap = Paint.Cap.ROUND
            }
            c.drawCircle(cx, cy, badgeR, bg)
            val s = badgeR * 0.42f
            c.drawLine(cx - s, cy - s * 0.45f, cx - s, cy + s * 0.45f, fg)
            c.drawLine(cx, cy - s * 0.88f, cx, cy + s * 0.88f, fg)
            c.drawLine(cx + s, cy - s * 0.45f, cx + s, cy + s * 0.45f, fg)
        }
        c.restore()

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = if (isNight) 0x24FFFFFF else 0x1A14151A
            strokeWidth = 1.5f
        }
        c.drawRoundRect(RectF(0.75f, 0.75f, w - 0.75f, h - 0.75f), radiusPx, radiusPx, borderPaint)
        return bmp
    }

    private fun decodeSampled(file: File, reqW: Int, reqH: Int): Bitmap? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, opts)
        var sample = 1
        while (opts.outWidth / (sample * 2) >= reqW && opts.outHeight / (sample * 2) >= reqH) {
            sample *= 2
        }
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
}
