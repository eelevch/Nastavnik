package app.nastavnik.theme

/**
 * Визуализация того, как наставник читает и анализирует страницу.
 */
enum class MentorVisionStyle(
    val id: String,
    val title: String,
    val subtitle: String,
) {
    AURORA_SCAN(
        id = "AURORA_SCAN",
        title = "Световой луч",
        subtitle = "Плавная волна чтения страницы и подсветка распознанных строк.",
    ),
    LINE_FOCUS(
        id = "LINE_FOCUS",
        title = "Фокус строк",
        subtitle = "Чёткие стеклянные контуры вокруг формул и строк с переключением фокуса при анализе.",
    ),
    SUBTLE(
        id = "SUBTLE",
        title = "Деликатный",
        subtitle = "Мягкая рамка при проверке страницы.",
    ),
    OFF(
        id = "OFF",
        title = "Выкл.",
        subtitle = "Без световых эффектов поверх страницы.",
    );

    companion object {
        fun fromId(raw: String?): MentorVisionStyle {
            val clean = raw?.trim()
            if (clean.isNullOrEmpty()) return AURORA_SCAN
            return entries.firstOrNull { it.id.equals(clean, ignoreCase = true) } ?: AURORA_SCAN
        }
    }
}
