package app.nastavnik.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class InkSnapshotAndFormatTest {

    @Test
    fun `snapshot isolates strokes and texts from later mutations`() {
        val stroke1 = Stroke(Tool.PEN, 0xFF000000.toInt(), 3f, floatArrayOf(10f, 10f, 0.5f, 40f, 50f, 0.5f))
        val text1 = TextBox(20f, 30f, 200f, "Привет", 22f, 0xFF000000.toInt())
        val page = InkPage(1L, Paper.GRID, strokes = mutableListOf(stroke1), texts = mutableListOf(text1))
        page.touch()

        val snap = page.snapshot()
        assertNotSame(page.strokes, snap.strokes)
        assertNotSame(page.texts, snap.texts)
        assertEquals(page.version, snap.version)

        // Mutating original page after snapshot must not affect snapshot
        page.strokes.clear()
        page.texts.clear()
        assertEquals(1, snap.strokes.size)
        assertEquals(1, snap.texts.size)
    }

    @Test
    fun `ink format guards NaN height and rejects corrupt negative stroke counts`() {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeInt(0x4E4B4932) // MAGIC2
            out.writeLong(42L)
            out.writeUTF("GRID")
            out.writeUTF("")
            out.writeFloat(Float.NaN)
            out.writeInt(0) // 0 strokes
            out.writeInt(0) // 0 texts
        }
        val parsed = InkFormat.read(ByteArrayInputStream(baos.toByteArray()))
        assertTrue(parsed.height.isFinite())
        assertEquals(A4_H, parsed.height, 0.01f)

        val badBaos = ByteArrayOutputStream()
        DataOutputStream(badBaos).use { out ->
            out.writeInt(0x4E4B4932)
            out.writeLong(43L)
            out.writeUTF("GRID")
            out.writeUTF("")
            out.writeFloat(A4_H)
            out.writeInt(-5) // corrupt negative count
        }
        var threw = false
        try {
            InkFormat.read(ByteArrayInputStream(badBaos.toByteArray()))
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Expected IllegalArgumentException on negative stroke count", threw)
    }
}
