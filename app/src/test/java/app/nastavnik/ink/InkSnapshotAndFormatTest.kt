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

    @Test
    fun `magic3 round-trips audio-ink timecodes and preserves them across stroke transforms`() {
        val trackId = 555_001L
        val s0 = Stroke(Tool.PEN, 0xFF1F4FD1.toInt(), 3.2f, floatArrayOf(10f, 20f, 0.6f, 60f, 80f, 0.6f), audioId = trackId, audioOffsetMs = 12_450)
        val s1 = Stroke(Tool.PEN, 0xFF16161A.toInt(), 3.0f, floatArrayOf(100f, 20f, 0.5f, 150f, 40f, 0.5f))
        val s2 = s0.moved(15f, -5f).scaled(1.2f, 1.2f, 0f, 0f).recolored(0xFFD93A3A.toInt()).withGroup(99L)
        assertEquals(trackId, s2.audioId)
        assertEquals(12_450, s2.audioOffsetMs)

        val page = InkPage(id = 777L, paper = Paper.GRID, strokes = mutableListOf(s0, s1, s2))
        val baos = ByteArrayOutputStream()
        InkFormat.write(page, baos)
        val parsed = InkFormat.read(ByteArrayInputStream(baos.toByteArray()))

        assertEquals(3, parsed.strokes.size)
        assertEquals(trackId, parsed.strokes[0].audioId)
        assertEquals(12_450, parsed.strokes[0].audioOffsetMs)
        assertEquals(0L, parsed.strokes[1].audioId)
        assertEquals(-1, parsed.strokes[1].audioOffsetMs)
        assertEquals(trackId, parsed.strokes[2].audioId)
        assertEquals(12_450, parsed.strokes[2].audioOffsetMs)
        assertEquals(99L, parsed.strokes[2].groupId)

        // NotebookMeta.audioTracks serialization round-trip
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val meta = NotebookMeta(
            id = 1L,
            title = "Матанализ",
            createdAt = 100L,
            updatedAt = 200L,
            pages = listOf(777L),
            audioTracks = listOf(LectureAudioTrack(trackId, "Лекция 1", 95_000L, 150L, 777L)),
        )
        val encodedMeta = json.encodeToString(NotebookMeta.serializer(), meta)
        val decodedMeta = json.decodeFromString(NotebookMeta.serializer(), encodedMeta)
        assertEquals(1, decodedMeta.audioTracks.size)
        assertEquals("Лекция 1", decodedMeta.audioTracks[0].title)
        assertEquals(95_000L, decodedMeta.audioTracks[0].durationMs)
    }

    @Test
    fun `magic3 round-trips textbook snippets alongside audio-ink, undo, selection, and content bounds`() {
        val trackId = 900_001L
        val s0 = Stroke(Tool.PEN, 0xFF1F4FD1.toInt(), 3f, floatArrayOf(10f, 10f, 0.5f, 40f, 40f, 0.5f), groupId = 7L, audioId = trackId, audioOffsetMs = 5_000)
        val sn1 = PageSnippet(
            id = 3001L,
            x = 120f,
            y = 180f,
            width = 400f,
            height = 240f,
            fileName = "snip_3001.jpg",
            bookId = "book-fikh",
            bookTitle = "Фихтенгольц, том 1",
            bookPage = 141,
        )
        val page = InkPage(
            id = 888L,
            paper = Paper.GRID,
            strokes = mutableListOf(s0),
            snippets = mutableListOf(sn1),
        )

        val baos = ByteArrayOutputStream()
        InkFormat.write(page, baos)
        val parsed = InkFormat.read(ByteArrayInputStream(baos.toByteArray()))

        assertEquals(1, parsed.strokes.size)
        assertEquals(trackId, parsed.strokes[0].audioId)
        assertEquals(5_000, parsed.strokes[0].audioOffsetMs)
        assertEquals(7L, parsed.strokes[0].groupId)
        assertEquals(1, parsed.snippets.size)
        val rs = parsed.snippets[0]
        assertEquals(3001L, rs.id)
        assertEquals(120f, rs.x, 0.01f)
        assertEquals(180f, rs.y, 0.01f)
        assertEquals(400f, rs.width, 0.01f)
        assertEquals(240f, rs.height, 0.01f)
        assertEquals("snip_3001.jpg", rs.fileName)
        assertEquals("book-fikh", rs.bookId)
        assertEquals("Фихтенгольц, том 1", rs.bookTitle)
        assertEquals(141, rs.bookPage)
        assertEquals("Фихтенгольц, том 1, с. 142", rs.badgeLabel())

        // Snapshot isolates snippets list from later mutations
        val snap = parsed.snapshot()
        assertNotSame(parsed.snippets, snap.snippets)
        parsed.snippets.clear()
        assertEquals(1, snap.snippets.size)

        // UndoStack restores snippets on Replace
        val undo = UndoStack()
        val moved = rs.moved(30f, 50f).scaled(1.25f, 1.25f, 150f, 230f)
        undo.push(
            InkEdit.Replace(
                beforeStrokes = parsed.strokes.toList(),
                beforeTexts = emptyList(),
                afterStrokes = parsed.strokes.toList(),
                afterTexts = emptyList(),
                beforeSnippets = listOf(rs),
                afterSnippets = listOf(moved),
            ),
        )
        parsed.set(parsed.strokes.toList(), emptyList(), listOf(moved))
        assertEquals(1, parsed.snippets.size)
        assertTrue(undo.undo(parsed))
        assertEquals(120f, parsed.snippets[0].x, 0.01f)
        assertTrue(undo.redo(parsed))
        assertEquals(500f, parsed.snippets[0].width, 0.1f)

        // Selection detects snippet and bounds include it
        val lasso = floatArrayOf(100f, 160f, 700f, 160f, 700f, 600f, 100f, 600f)
        val picked = Selection.snippetsIn(lasso, parsed.snippets)
        assertEquals(1, picked.size)
        val sb = Selection.bounds(emptyList(), emptyList(), picked)!!
        assertEquals(moved.x, sb[0], 0.01f)
        assertEquals(moved.y + moved.height, sb[3], 0.01f)

        // Content bounds cover snippet + badge below it
        val cb = parsed.contentBounds()!!
        assertTrue(cb[3] >= moved.y + moved.height + PageSnippet.BADGE_H)
    }

    @Test
    fun `notebook store prunes only unreferenced snippet files`() {
        val root = java.nio.file.Files.createTempDirectory("nb-snip-prune").toFile()
        try {
            val store = NotebookStore(root)
            val (meta, _) = store.create("Тест", Paper.GRID)
            val keep = store.snippetFile(meta.id, NotebookStore.snippetFileName(10L))
            val orphan = store.snippetFile(meta.id, NotebookStore.snippetFileName(20L))
            keep.writeBytes(byteArrayOf(1, 2, 3))
            orphan.writeBytes(byteArrayOf(4, 5, 6))
            store.pruneUnusedSnippets(meta.id, setOf(keep.name))
            assertTrue("Active snippet must be kept", keep.exists())
            assertTrue("Orphan snippet must be deleted", !orphan.exists())
        } finally {
            root.deleteRecursively()
        }
    }
}
