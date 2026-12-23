package app.nastavnik.math

/** Фрагмент математического текста для аккуратного отображения дробей. */
sealed interface MathSeg {
    data class Plain(val text: String) : MathSeg
    data class Frac(val num: String, val den: String) : MathSeg
}

private val FRAC_REGEX = Regex("""(?<![\p{L}\d/,.])([−-]?\d+)/(\d+)(?![\p{L}\d/]|[,.]\d)""")

/**
 * Разбивает строку на обычный текст и обыкновенные дроби вида `3/4` или `−5/6`.
 * Деление с пробелами (`42 / 14`) остаётся обычным текстом.
 */
fun mathSegments(text: String): List<MathSeg> {
    if (text.isEmpty() || '/' !in text) return listOf(MathSeg.Plain(text))
    val out = ArrayList<MathSeg>()
    var cursor = 0
    for (m in FRAC_REGEX.findAll(text)) {
        if (m.range.first > cursor) {
            out += MathSeg.Plain(text.substring(cursor, m.range.first))
        }
        out += MathSeg.Frac(m.groupValues[1], m.groupValues[2])
        cursor = m.range.last + 1
    }
    if (cursor < text.length) {
        out += MathSeg.Plain(text.substring(cursor))
    }
    return if (out.isEmpty()) listOf(MathSeg.Plain(text)) else out
}
