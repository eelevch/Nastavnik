package app.nastavnik.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Independent overrides for the Sirius "Новый" style. */
@Serializable
data class SiriusStyle(
    val palette: Boolean = false,
    val accent: Int = 0,
    val radius: Int = 16,
    val spacing: Int = 0,
    val iconStyle: Int = 0,
    val iconSize: Int = 29,
    val details: Boolean = false,
    val dividers: Boolean = true,
    val font: Int = 0,
    val bold: Boolean = false,
    val contrast: Boolean = false,
    val opacity: Int = 72,
    val blur: Int = 42,
    val vibration: Boolean = true,
    val animateCards: Boolean = true,
    val switchAccent: Boolean = false,
) {
    fun encode() = codec.encodeToString(this)

    companion object {
        private val codec = Json { ignoreUnknownKeys = true }
        fun decode(value: String?): SiriusStyle {
            if (value.isNullOrBlank()) return SiriusStyle()
            val s = runCatching { codec.decodeFromString<SiriusStyle>(value) }.getOrNull() ?: return SiriusStyle()
            return s.copy(
                accent = if (s.accent == 0) 0 else s.accent or 0xff000000.toInt(),
                radius = s.radius.coerceIn(0, 32), spacing = s.spacing.coerceIn(-1, 2),
                iconStyle = s.iconStyle.coerceIn(0, 2), iconSize = s.iconSize.coerceIn(24, 36),
                font = s.font.coerceIn(0, 3), opacity = s.opacity.coerceIn(50, 100),
                blur = s.blur.coerceIn(0, 48),
            )
        }
    }
}
