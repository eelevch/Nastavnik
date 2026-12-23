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

    @Test
    fun `magic3 round-trips infinite flag, bookmarks, and stroke group ids`() {
        val g1 = 777L
        val s1 = Stroke(Tool.PEN, 0xFF111111.toInt(), 3f, floatArrayOf(0f, 0f, 0.5f, 100f, 0f, 0.5f), groupId = g1)
        val s2 = Stroke(Tool.PEN, 0xFF111111.toInt(), 3f, floatArrayOf(100f, 0f, 0.5f, 100f, 100f, 0.5f), groupId = g1)
        val s3 = Stroke(Tool.PEN, 0xFF222222.toInt(), 3f, floatArrayOf(-300f, -200f, 0.5f, -250f, -150f, 0.5f))
        val page = InkPage(
            id = 99L,
            paper = Paper.DOTS,
            strokes = mutableListOf(s1, s2, s3),
            infinite = true,
            bookmarks = mutableListOf(CanvasBookmark(101L, "Теорема", -275f, -175f, 1.5f)),
        )

        val baos = ByteArrayOutputStream()
        InkFormat.write(page, baos)
        val parsed = InkFormat.read(ByteArrayInputStream(baos.toByteArray()))

        assertTrue(parsed.infinite)
        assertEquals(1, parsed.bookmarks.size)
        assertEquals("Теорема", parsed.bookmarks[0].title)
        assertEquals(-275f, parsed.bookmarks[0].x, 0.01f)
        assertEquals(1.5f, parsed.bookmarks[0].zoom, 0.01f)
        assertEquals(g1, parsed.strokes[0].groupId)
        assertEquals(g1, parsed.strokes[1].groupId)
        assertEquals(0L, parsed.strokes[2].groupId)

        // expandGroups selects the whole grouped shape when only one edge is picked
        val expanded = parsed.expandGroups(listOf(parsed.strokes[0]))
        assertEquals(2, expanded.size)
        assertTrue(expanded.contains(parsed.strokes[0]) && expanded.contains(parsed.strokes[1]))

        // contentBounds covers negative coordinates on infinite canvas (padded by stroke width = 3f)
        val bounds = parsed.contentBounds()!!
        assertEquals(-303f, bounds[0], 0.01f)
        assertEquals(-203f, bounds[1], 0.01f)
        assertEquals(103f, bounds[2], 0.01f)
        assertEquals(103f, bounds[3], 0.01f)
    }

    @Test
    fun `empty stroke before grouped shape does not shift group ids and SavedChat preserves reverse flags`() {
        val empty = Stroke(Tool.PEN, 0xFF000000.toInt(), 2f, FloatArray(0), groupId = 0L)
        val g = 9001L
        val edge1 = Stroke(Tool.PEN, 0xFF000000.toInt(), 3f, floatArrayOf(0f, 0f, 0.5f, 50f, 0f, 0.5f), groupId = g)
        val edge2 = Stroke(Tool.PEN, 0xFF000000.toInt(), 3f, floatArrayOf(50f, 0f, 0.5f, 50f, 50f, 0.5f), groupId = g)
        val page = InkPage(id = 123L, paper = Paper.GRID, strokes = mutableListOf(empty, edge1, edge2))

        val baos = ByteArrayOutputStream()
        InkFormat.write(page, baos)
        val parsed = InkFormat.read(ByteArrayInputStream(baos.toByteArray()))
        assertEquals(2, parsed.strokes.size)
        assertEquals(g, parsed.strokes[0].groupId)
        assertEquals(g, parsed.strokes[1].groupId)

        val mark = app.nastavnik.ai.Mark(
            kind = app.nastavnik.ai.MarkKind.HINT,
            box = null,
            text = "Стрелка влево-вверх",
            drawing = app.nastavnik.ai.Drawing(app.nastavnik.ai.DrawingKind.ARROW, reverseX = true, reverseY = true),
        )
        val msg = app.nastavnik.ui.NotebookController.MentorChatMessage(
            id = 1L,
            isUser = false,
            text = "",
            kind = app.nastavnik.session.AskKind.USER,
            answer = app.nastavnik.session.AnswerUi(
                seq = 7L,
                kind = app.nastavnik.session.AskKind.USER,
                question = "Покажи стрелкой",
                marks = listOf(mark),
                streaming = false,
                status = null,
                done = false,
                allGood = false,
                errorText = null,
            ),
            timestamp = 1_000L,
        )
        val encoded = SavedChatCodec.encode(listOf(msg))
        val decoded = SavedChatCodec.decode(encoded).single().answer!!.marks.single().drawing!!
        assertTrue(decoded.reverseX)
        assertTrue(decoded.reverseY)
    }
}
