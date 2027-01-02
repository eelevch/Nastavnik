package app.nastavnik.ui.mass

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class MassTokensContrastTest {

    private fun srgbChannelToLinear(channel8: Int): Double {
        val c = (channel8 and 0xFF) / 255.0
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun relativeLuminance(argb: Long): Double {
        val r = ((argb shr 16) and 0xFF).toInt()
        val g = ((argb shr 8) and 0xFF).toInt()
        val b = (argb and 0xFF).toInt()
        return 0.2126 * srgbChannelToLinear(r) +
            0.7152 * srgbChannelToLinear(g) +
            0.0722 * srgbChannelToLinear(b)
    }

    private fun contrastRatio(fg: Long, bg: Long): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun assertAa(label: String, fg: Long, bg: Long, minRatio: Double = 4.5) {
        val r = contrastRatio(fg, bg)
        assertTrue(
            "$label contrast %.2f:1 is below WCAG AA %.1f:1 (fg=#%06X, bg=#%06X)".format(
                r,
                minRatio,
                fg and 0xFFFFFF,
                bg and 0xFFFFFF,
            ),
            r >= minRatio,
        )
    }

    @Test
    fun lightThemeMeetsWcagAaContrastOnAllSurfacesAndBadges() {
        val backgrounds = listOf(
            "Light.bg" to MassTokens.Light.bg,
            "Light.surface" to MassTokens.Light.surface,
            "Light.surfaceAlt" to MassTokens.Light.surfaceAlt,
        )
        val foregrounds = listOf(
            "Light.ink" to MassTokens.Light.ink,
            "Light.inkSoft" to MassTokens.Light.inkSoft,
            "Light.inkMuted" to MassTokens.Light.inkMuted,
            "Light.accentText" to MassTokens.Light.accentText,
            "Light.success" to MassTokens.Light.success,
            "Light.warning" to MassTokens.Light.warning,
            "Light.danger" to MassTokens.Light.danger,
        )
        for ((fgName, fg) in foregrounds) {
            for ((bgName, bg) in backgrounds) {
                assertAa("$fgName on $bgName", fg, bg)
            }
        }
        assertAa("Light.onAccent on Light.accent", MassTokens.Light.onAccent, MassTokens.Light.accent)
        assertAa("Light.accentText on Light.accentSoft", MassTokens.Light.accentText, MassTokens.Light.accentSoft)
        assertAa("Light.success on Light.successSoft", MassTokens.Light.success, MassTokens.Light.successSoft)
        assertAa("Light.warning on Light.warningSoft", MassTokens.Light.warning, MassTokens.Light.warningSoft)
        assertAa("Light.danger on Light.dangerSoft", MassTokens.Light.danger, MassTokens.Light.dangerSoft)
    }

    @Test
    fun darkThemeMeetsWcagAaContrastOnAllSurfacesAndBadges() {
        val backgrounds = listOf(
            "Dark.bg" to MassTokens.Dark.bg,
            "Dark.surface" to MassTokens.Dark.surface,
            "Dark.surfaceAlt" to MassTokens.Dark.surfaceAlt,
        )
        val foregrounds = listOf(
            "Dark.ink" to MassTokens.Dark.ink,
            "Dark.inkSoft" to MassTokens.Dark.inkSoft,
            "Dark.inkMuted" to MassTokens.Dark.inkMuted,
            "Dark.accentText" to MassTokens.Dark.accentText,
            "Dark.success" to MassTokens.Dark.success,
            "Dark.warning" to MassTokens.Dark.warning,
            "Dark.danger" to MassTokens.Dark.danger,
        )
        for ((fgName, fg) in foregrounds) {
            for ((bgName, bg) in backgrounds) {
                assertAa("$fgName on $bgName", fg, bg)
            }
        }
        assertAa("Dark.onAccent on Dark.accent", MassTokens.Dark.onAccent, MassTokens.Dark.accent)
        assertAa("Dark.accentText on Dark.accentSoft", MassTokens.Dark.accentText, MassTokens.Dark.accentSoft)
        assertAa("Dark.success on Dark.successSoft", MassTokens.Dark.success, MassTokens.Dark.successSoft)
        assertAa("Dark.warning on Dark.warningSoft", MassTokens.Dark.warning, MassTokens.Dark.warningSoft)
        assertAa("Dark.danger on Dark.dangerSoft", MassTokens.Dark.danger, MassTokens.Dark.dangerSoft)
    }
}
