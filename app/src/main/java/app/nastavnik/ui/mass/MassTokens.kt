package app.nastavnik.ui.mass

/**
 * Семантические цветовые токены дизайн-системы массовой редакции v2 — «Тихая полка».
 * Чистый Kotlin (`Long` ARGB) без Android/Compose-зависимостей для строгой JVM-проверки контрастности WCAG AA.
 */
object MassTokens {
    object Light {
        const val bg: Long = 0xFFF7F6F3
        const val surface: Long = 0xFFFFFFFF
        const val surfaceAlt: Long = 0xFFF0EEEA
        const val line: Long = 0xFFE6E3DD
        const val lineStrong: Long = 0xFFD2CEC6
        const val ink: Long = 0xFF1B1D21
        const val inkSoft: Long = 0xFF565B63
        /** Подстроен с #6E737A до #62676E с сохранением холодного оттенка ради WCAG AA ≥ 4.5 на bg/surfaceAlt. */
        const val inkMuted: Long = 0xFF62676E
        const val accent: Long = 0xFF3346D3
        const val onAccent: Long = 0xFFFFFFFF
        const val accentSoft: Long = 0xFFECEEFD
        const val accentText: Long = 0xFF2B3BB5
        const val success: Long = 0xFF17784B
        const val successSoft: Long = 0xFFE4F3EB
        const val warning: Long = 0xFF9A5A00
        const val warningSoft: Long = 0xFFFFF1DB
        const val danger: Long = 0xFFC2372E
        const val dangerSoft: Long = 0xFFFCEBE9
        const val focus: Long = accent
    }

    object Dark {
        const val bg: Long = 0xFF121316
        const val surface: Long = 0xFF1B1D21
        const val surfaceAlt: Long = 0xFF24262B
        const val line: Long = 0xFF30333A
        const val lineStrong: Long = 0xFF3D4048
        const val ink: Long = 0xFFECEDEF
        const val inkSoft: Long = 0xFFB0B4BB
        const val inkMuted: Long = 0xFF969AA2
        const val accent: Long = 0xFF8E9CFF
        const val onAccent: Long = 0xFF10121A
        const val accentSoft: Long = 0xFF23284A
        const val accentText: Long = 0xFFA9B4FF
        const val success: Long = 0xFF5CC48D
        const val successSoft: Long = 0xFF17301F
        const val warning: Long = 0xFFF0B357
        const val warningSoft: Long = 0xFF33270F
        const val danger: Long = 0xFFFF8A80
        const val dangerSoft: Long = 0xFF3A1D1B
        const val focus: Long = accent
    }
}
