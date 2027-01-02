package app.nastavnik.ui.mass

/**
 * Архитектурные цветовые токены массовой редакции v3 (уровень Linear / Notion / Vercel):
 * сдержанная монохромная шкала поверхностей, тонкие структурные линии 1.dp и один точный индиго-акцент.
 * Чистый Kotlin (`0xAARRGGBB`) без Android-зависимостей — все текстовые пары проверяются на WCAG 2.1 AA (≥ 4.5:1)
 * в `MassTokensContrastTest`.
 */
object MassTokens {
    object Light {
        const val bg: Long = 0xFFF9F9FB
        const val surface: Long = 0xFFFFFFFF
        const val surfaceAlt: Long = 0xFFF2F3F7
        const val line: Long = 0xFFE5E7EE
        const val lineStrong: Long = 0xFFD0D5E0
        const val ink: Long = 0xFF111318
        const val inkSoft: Long = 0xFF4E5564
        const val inkMuted: Long = 0xFF616877
        const val accent: Long = 0xFF3B49DF
        const val onAccent: Long = 0xFFFFFFFF
        const val accentSoft: Long = 0xFFEEF0FF
        const val accentText: Long = 0xFF2D3AB8
        const val success: Long = 0xFF157347
        const val successSoft: Long = 0xFFE9F7EF
        const val warning: Long = 0xFF945300
        const val warningSoft: Long = 0xFFFEF4E6
        const val danger: Long = 0xFFC02626
        const val dangerSoft: Long = 0xFFFDECEC
        const val focus: Long = 0xFF3B49DF
    }

    object Dark {
        const val bg: Long = 0xFF0D0E12
        const val surface: Long = 0xFF14161C
        const val surfaceAlt: Long = 0xFF1C1F27
        const val line: Long = 0xFF232731
        const val lineStrong: Long = 0xFF333947
        const val ink: Long = 0xFFF2F3F7
        const val inkSoft: Long = 0xFFA0A7B5
        const val inkMuted: Long = 0xFF8890A0
        const val accent: Long = 0xFF818CF8
        const val onAccent: Long = 0xFF0B0D14
        const val accentSoft: Long = 0xFF1D2240
        const val accentText: Long = 0xFFA5B4FC
        const val success: Long = 0xFF4ADE80
        const val successSoft: Long = 0xFF122B1E
        const val warning: Long = 0xFFFBBF24
        const val warningSoft: Long = 0xFF2D210B
        const val danger: Long = 0xFFF87171
        const val dangerSoft: Long = 0xFF311518
        const val focus: Long = 0xFF818CF8
    }
}
