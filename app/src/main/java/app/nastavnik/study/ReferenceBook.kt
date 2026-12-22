package app.nastavnik.study

import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.sqrt

@Serializable
enum class ReferenceKind { PDF, IMAGE, TEXT }

/** Самостоятельный материал для чтения. Ссылки на учебники с заданиями доступны только для просмотра. */
@Serializable
data class ReferenceBook(
    val id: String,
    val title: String,
    val kind: ReferenceKind,
    val pages: Int,
    val added: Long,
    val bytes: Long,
    val subject: String? = null,
) {
    val fromHomework: Boolean get() = id.startsWith("hw-")
    fun page(index: Int): Int = index.coerceIn(0, (pages - 1).coerceAtLeast(0))
    val valid: Boolean get() = (LOCAL_ID.matches(id) || HOMEWORK_ID.matches(id)) &&
        title.isNotBlank() && pages > 0 && bytes > 0

    companion object {
        val LOCAL_ID = Regex("[0-9a-f]{64}")
        val HOMEWORK_ID = Regex("hw-[a-zA-Z0-9_-]{1,80}")

        fun cleanTitle(raw: String): String = raw.filterNot { it.isISOControl() }
            .trim().take(100).trimEnd().dropLastWhile { it.isHighSurrogate() }

        /** Не искажаем пропорции, ограничиваем обе стороны и объём памяти независимо от исходного DPI. */
        fun dimensions(w: Int, h: Int, side: Int, maxPixels: Int): Pair<Int, Int> {
            require(w > 0 && h > 0 && side > 0 && maxPixels > 0)
            val k = minOf(side.toDouble() / max(w, h), sqrt(maxPixels / (w.toDouble() * h)))
            return (w * k).toInt().coerceIn(1, side) to (h * k).toInt().coerceIn(1, side)
        }

        /** Сохраняем абзацы, а в длинных строках не разрываем многобайтные символы. */
        fun splitText(text: String): List<String> {
            require(text.isNotBlank() && '\u0000' !in text)
            return buildList {
                var i = 0
                while (i < text.length) {
                    var end = minOf(i + 1800, text.length)
                    if (end < text.length) {
                        val newline = text.lastIndexOf('\n', end - 1)
                        if (newline > i + 1200) end = newline + 1
                        if (text[end - 1].isHighSurrogate()) end--
                    }
                    add(text.substring(i, end))
                    i = end
                }
            }
        }
    }
}
