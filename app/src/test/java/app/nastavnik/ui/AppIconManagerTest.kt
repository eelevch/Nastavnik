package app.nastavnik.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppIconManagerTest {

    @Test
    fun `all six app icon choices have unique ids and alias class names`() {
        val entries = AppIconChoice.entries
        assertEquals(6, entries.size)
        assertEquals(6, entries.map { it.id }.toSet().size)
        assertEquals(6, entries.map { it.aliasClassName }.toSet().size)
        assertEquals(3, AppIconChoice.BLUE_ROW.size)
        assertEquals(3, AppIconChoice.WHITE_ROW.size)
        assertTrue(AppIconChoice.BLUE_ROW.all { it.isBlueBg })
        assertTrue(AppIconChoice.WHITE_ROW.all { !it.isBlueBg })
    }

    @Test
    fun `byId resolves known choices and falls back to default`() {
        for (choice in AppIconChoice.entries) {
            assertEquals(choice, AppIconChoice.byId(choice.id))
        }
        assertEquals(AppIconChoice.DEFAULT, AppIconChoice.byId(null))
        assertEquals(AppIconChoice.DEFAULT, AppIconChoice.byId(""))
        assertEquals(AppIconChoice.DEFAULT, AppIconChoice.byId("unknown_icon"))
    }
}
