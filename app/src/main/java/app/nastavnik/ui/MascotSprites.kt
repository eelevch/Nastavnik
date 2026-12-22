package app.nastavnik.ui

import android.content.Context
import android.graphics.*
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Эмоции маскота-наставника. Пользователь может загрузить собственный спрайт (PNG с прозрачностью или фото)
 * отдельно для каждой эмоции или только для базовой «Спокойный» — остальные автоматически подхватят её.
 */
enum class MascotEmotion(
    val id: String,
    val title: String,
    val shortTitle: String,
    val hint: String,
) {
    IDLE("idle", "Спокойный", "Обычный", "Основной вид — используется по умолчанию, если другие эмоции не заданы"),
    WRITING("writing", "Наблюдает", "Письмо", "Когда ты пишешь в тетради или решаешь задачу"),
    THINKING("thinking", "Думает", "Думает", "Пока наставник проверяет страницу и готовит ответ"),
    LISTENING("listening", "Слушает", "Слушает", "Во время голосового вопроса"),
    SPEAKING("speaking", "Отвечает", "Говорит", "Когда наставник объясняет или озвучивает подсказку"),
    SUCCESS("success", "Радуется", "Успех", "Когда решение верное или шаг пройден"),
    ALERT("alert", "Подсказывает", "Ошибка", "Когда найдена ошибка или важное замечание"),
    ;

    companion object {
        fun byId(id: String?): MascotEmotion = entries.firstOrNull { it.id == id } ?: IDLE

        fun resolveState(
            thinking: Boolean = false,
            listening: Boolean = false,
            speaking: Boolean = false,
            writing: Boolean = false,
            happy: Boolean = false,
            alert: Boolean = false,
        ): MascotEmotion = when {
            listening -> LISTENING
            thinking -> THINKING
            speaking -> SPEAKING
            alert -> ALERT
            happy -> SUCCESS
            writing -> WRITING
            else -> IDLE
        }

        /** Выбирает подходящий спрайт из набора загруженных: точное совпадение -> IDLE -> первый доступный. */
        fun resolveFallback(requested: MascotEmotion, available: Set<MascotEmotion>): MascotEmotion? = when {
            requested in available -> requested
            IDLE in available -> IDLE
            else -> entries.firstOrNull { it in available }
        }
    }
}

/**
 * Хранилище пользовательских спрайтов наставника (PNG с сохранением прозрачности, до 512×512).
 * Работает и для Compose-экранов (обе редакции), и для плавающей кнопки поверх других приложений.
 */
object CustomMascotSprites {
    private const val MAX_SIDE = 512

    /** Растёт после каждого сохранения/удаления — Compose-экраны сразу подхватывают новые спрайты. */
    var version by mutableIntStateOf(0)
        private set

    fun refresh() {
        cache.clear()
        version++
    }

    private data class CachedEntry(val file: File, val stamp: Long, val bitmap: Bitmap, val imageBitmap: ImageBitmap)
    private val cache = ConcurrentHashMap<MascotEmotion, CachedEntry>()

    private fun dir(context: Context): File = MascotLibrary(context).directory.apply { mkdirs() }

    fun fileFor(context: Context, emotion: MascotEmotion): File = File(dir(context), "sprite_${emotion.id}.png")

    fun hasExact(context: Context, emotion: MascotEmotion): Boolean {
        val f = fileFor(context, emotion)
        return f.exists() && f.length() > 0L
    }

    fun availableEmotions(context: Context): Set<MascotEmotion> =
        MascotEmotion.entries.filterTo(LinkedHashSet()) { hasExact(context, it) }

    fun hasAny(context: Context): Boolean = MascotEmotion.entries.any { hasExact(context, it) }

    fun configuredCount(context: Context): Int = MascotEmotion.entries.count { hasExact(context, it) }

    fun resolveEffectiveEmotion(context: Context, requested: MascotEmotion): MascotEmotion? =
        MascotEmotion.resolveFallback(requested, availableEmotions(context))

    /** Сохраняет выбранное изображение как PNG с сохранением альфа-канала (прозрачности). */
    suspend fun save(context: Context, emotion: MascotEmotion, uri: Uri): Boolean {
        val dst = fileFor(context, emotion)
        return writeSprite(context, emotion, uri, dst)
    }

    private suspend fun writeSprite(context: Context, emotion: MascotEmotion, uri: Uri, dst: File): Boolean = withContext(Dispatchers.IO) {
        val bmp = decodeScaledBitmap(context, uri) ?: return@withContext false
        val tmp = File(dst.parentFile, "${dst.name}.${java.util.UUID.randomUUID()}.tmp")
        val ok = try {
            FileOutputStream(tmp).use { out ->
                check(bmp.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
            tmp.renameTo(dst)
        } catch (_: Throwable) {
            runCatching { tmp.delete() }
            false
        } finally {
            tmp.delete()
            if (!bmp.isRecycled) bmp.recycle()
        }
        if (ok) {
            cache.remove(emotion)
            withContext(Dispatchers.Main.immediate) { version++ }
        }
        ok
    }

    /** Удалить спрайт конкретной эмоции. */
    fun remove(context: Context, emotion: MascotEmotion) {
        runCatching { fileFor(context, emotion).delete() }
        cache.remove(emotion)
        version++
    }

    /** Удалить все пользовательские спрайты. */
    fun clearAll(context: Context) {
        for (e in MascotEmotion.entries) {
            runCatching { fileFor(context, e).delete() }
        }
        cache.clear()
        version++
    }

    /** Загрузить Compose ImageBitmap для эмоции (с откатом на базовый спрайт, если точной эмоции нет). */
    suspend fun loadImageBitmap(context: Context, emotion: MascotEmotion, exactOnly: Boolean = false): ImageBitmap? {
        val target = if (exactOnly) {
            emotion.takeIf { hasExact(context, it) }
        } else {
            resolveEffectiveEmotion(context, emotion)
        } ?: return null
        val file = fileFor(context, target)
        if (!file.exists() || file.length() <= 0L) return null
        val stamp = file.lastModified()
        cache[target]?.takeIf { it.file == file && it.stamp == stamp && !it.bitmap.isRecycled }?.let { return it.imageBitmap }
        return withContext(Dispatchers.IO) {
            loadAndCache(target, file, stamp)?.imageBitmap
        }
    }

    /** Синхронная загрузка Bitmap из кэша (для Canvas в BubbleView). */
    fun loadBitmapSync(context: Context, emotion: MascotEmotion): Bitmap? {
        val target = resolveEffectiveEmotion(context, emotion) ?: return null
        val file = fileFor(context, target)
        if (!file.exists() || file.length() <= 0L) return null
        val stamp = file.lastModified()
        cache[target]?.takeIf { it.file == file && it.stamp == stamp && !it.bitmap.isRecycled }?.let { return it.bitmap }
        return loadAndCache(target, file, stamp)?.bitmap
    }

    private fun loadAndCache(emotion: MascotEmotion, file: File, stamp: Long): CachedEntry? {
        val bmp = runCatching {
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull() ?: return null
        val entry = CachedEntry(file, stamp, bmp, bmp.asImageBitmap())
        cache[emotion] = entry
        return entry
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? = runCatching {
        // Inspect the decoder's format before normalizing every saved sprite to PNG.
        var png = false
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            png = info.mimeType == "image/png"
            val side = max(info.size.width, info.size.height)
            if (side > MAX_SIDE) {
                val scale = MAX_SIDE.toFloat() / side
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }
        if (png) return@runCatching bitmap
        val size = minOf(bitmap.width, bitmap.height)
        val radius = size / 2f
        val result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setTranslate(radius - bitmap.width / 2f, radius - bitmap.height / 2f) })
            }
        }
        Canvas(result).drawCircle(radius, radius, radius, paint)
        bitmap.recycle()
        result
    }.getOrNull()
}
