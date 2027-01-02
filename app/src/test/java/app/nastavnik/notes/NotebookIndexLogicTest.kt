package app.nastavnik.notes

import app.nastavnik.ai.CoordMode
import app.nastavnik.ai.Prompts
import app.nastavnik.ai.Strictness
import app.nastavnik.ink.CanvasBookmark
import app.nastavnik.ink.InkPage
import app.nastavnik.ink.NotebookMeta
import app.nastavnik.ink.PageSnippet
import app.nastavnik.ink.Paper
import app.nastavnik.ink.Stroke
import app.nastavnik.ink.TextBox
import app.nastavnik.ink.Tool
import app.nastavnik.study.PracticeTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotebookIndexLogicTest {

    @Test
    fun `handwriting signature is zero for blank page and changes when strokes change`() {
        val blank = InkPage(1L, Paper.GRID)
        assertEquals(0L, NotebookIndexLogic.handwritingSignature(blank))

        val textOnly = InkPage(2L, Paper.GRID, texts = mutableListOf(TextBox(10f, 10f, 200f, "Текст", 22f, 0)))
        assertEquals(0L, NotebookIndexLogic.handwritingSignature(textOnly))

        val s1 = Stroke(Tool.PEN, 0xFF000000.toInt(), 3f, floatArrayOf(10f, 20f, 0.5f, 80f, 90f, 0.5f))
        val hw = InkPage(3L, Paper.GRID, strokes = mutableListOf(s1))
        val sig1 = NotebookIndexLogic.handwritingSignature(hw)
        assertNotEquals(0L, sig1)
        assertEquals(sig1, NotebookIndexLogic.handwritingSignature(hw))

        hw.strokes += Stroke(Tool.PEN, 0xFF000000.toInt(), 3f, floatArrayOf(100f, 120f, 0.5f, 150f, 160f, 0.5f))
        val sig2 = NotebookIndexLogic.handwritingSignature(hw)
        assertNotEquals(sig1, sig2)
    }

    @Test
    fun `extractLocalText collects texts, bookmarks, snippet badges, and page-0 tasks`() {
        val meta = NotebookMeta(
            id = 10L,
            title = "Лекция 3",
            createdAt = 1L,
            updatedAt = 2L,
            pages = listOf(100L, 101L),
            subject = "Матанализ",
            tasks = listOf(PracticeTask("Найти предел последовательности", "1")),
        )
        val page0 = InkPage(
            id = 100L,
            paper = Paper.GRID,
            texts = mutableListOf(TextBox(10f, 10f, 300f, "Теорема Вейерштрасса", 22f, 0)),
            bookmarks = mutableListOf(CanvasBookmark(1L, "Компактность", 50f, 50f)),
            snippets = mutableListOf(PageSnippet(2L, 0f, 0f, 200f, 100f, "snip_2.jpg", "b1", "Фихтенгольц", 41)),
        )
        val text0 = NotebookIndexLogic.extractLocalText(meta, page0, pageIndex = 0, chatPlainText = "Разбор признака Коши")
        assertTrue(text0.contains("Теорема Вейерштрасса"))
        assertTrue(text0.contains("Компактность"))
        assertTrue(text0.contains("Фихтенгольц, с. 42"))
        assertTrue(text0.contains("Найти предел последовательности"))
        assertTrue(text0.contains("Разбор признака Коши"))

        // Page 1 must not duplicate notebook-level tasks or chat
        val text1 = NotebookIndexLogic.extractLocalText(meta, page0, pageIndex = 1, chatPlainText = "Разбор признака Коши")
        assertFalse(text1.contains("Найти предел последовательности"))
        assertFalse(text1.contains("Разбор признака Коши"))
    }

    @Test
    fun `cleanAiSummary strips markdown and treats ПУСТО as empty`() {
        assertEquals("", NotebookIndexLogic.cleanAiSummary("ПУСТО"))
        assertEquals("", NotebookIndexLogic.cleanAiSummary("  пусто.  "))
        assertEquals(
            "Теорема Лагранжа о среднем значении и формула Тейлора",
            NotebookIndexLogic.cleanAiSummary("«**Теорема Лагранжа** о среднем значении и формула Тейлора»"),
        )
    }

    @Test
    fun `sidecar JSON round-trips AI page summaries`() {
        val items = listOf(
            NotebookIndexLogic.SavedPageSummary(101L, 987654L, "Определение равномерной сходимости ряда", 5000L),
            NotebookIndexLogic.SavedPageSummary(102L, 123456L, "Признак Вейерштрасса", 6000L),
        )
        val encoded = NotebookIndexLogic.encodeSidecar(items)
        val decoded = NotebookIndexLogic.decodeSidecar(encoded)
        assertEquals(items, decoded)
    }

    @Test
    fun `searchPages finds semantic AI summary with Cyrillic ё normalization`() {
        val entries = listOf(
            NotebookIndexLogic.IndexedPage(
                notebookId = 1L, pageId = 11L, pageNumber = 3, notebookTitle = "Лекция 14 окт",
                subject = "Матанализ", localSig = 1L, localText = "",
                aiSig = 99L, aiSummary = "Интегрирование по частям и теорема Ньютона-Лейбница", updatedAt = 100L,
            ),
            NotebookIndexLogic.IndexedPage(
                notebookId = 2L, pageId = 21L, pageNumber = 1, notebookTitle = "Линал · Матрицы",
                subject = "Линейная алгебра", localSig = 2L, localText = "Определитель матрицы 3x3",
                aiSig = 0L, aiSummary = "", updatedAt = 200L,
            ),
        )
        val hits = NotebookIndexLogic.searchPages(entries, Search.words("теорема лейбница"))
        assertEquals(1, hits.size)
        assertEquals(1L, hits[0].notebookId)
        assertEquals(11L, hits[0].pageId)
        assertEquals(3, hits[0].pageNumber)
        assertTrue(hits[0].hasAiSummary)
        assertTrue(hits[0].snippet.contains("Ньютона-Лейбница"))
    }

    @Test
    fun `retrieveSubjectContext prioritizes matching subject and excludes current notebook`() {
        val candidates = listOf(
            NotebookIndexLogic.IndexedPage(
                notebookId = 10L, pageId = 1L, pageNumber = 1, notebookTitle = "Текущая тетрадь",
                subject = "Матанализ", localSig = 1L, localText = "Компактность и теорема Больцано",
                aiSig = 1L, aiSummary = "Компактность и теорема Больцано", updatedAt = 999L,
            ),
            NotebookIndexLogic.IndexedPage(
                notebookId = 20L, pageId = 2L, pageNumber = 4, notebookTitle = "Лекция 14 окт",
                subject = "Матанализ", localSig = 2L, localText = "",
                aiSig = 2L, aiSummary = "Теорема Больцано-Вейерштрасса о сходящейся подпоследовательности", updatedAt = 500L,
            ),
            NotebookIndexLogic.IndexedPage(
                notebookId = 30L, pageId = 3L, pageNumber = 2, notebookTitle = "Физика · Оптика",
                subject = "Физика", localSig = 3L, localText = "",
                aiSig = 3L, aiSummary = "Дифракция и интерференция волн, теорема Больцано-подобная", updatedAt = 800L,
            ),
        )

        // With subject "Матанализ", Physics lecture must NOT leak in, and current notebook 10L is excluded
        val rag = NotebookIndexLogic.retrieveSubjectContext(
            query = "Как применить теорему Больцано?",
            currentNotebookId = 10L,
            currentSubject = "Матанализ",
            currentPageText = "",
            candidates = candidates,
        )
        assertEquals(1, rag.size)
        assertTrue(rag[0].contains("Лекция 14 окт"))
        assertTrue(rag[0].contains("стр. 4"))
        assertFalse(rag[0].contains("Физика"))

        // Generic quick prompt ("Где ошибка?") still falls back to recent lecture of the same subject
        val quickRag = NotebookIndexLogic.retrieveSubjectContext(
            query = "Проверь то, что я уже написал. Где ошибка?",
            currentNotebookId = 10L,
            currentSubject = "Матанализ",
            currentPageText = "",
            candidates = candidates,
        )
        assertEquals(1, quickRag.size)
        assertTrue(quickRag[0].contains("Лекция 14 окт"))
    }

    @Test
    fun `mentor prompts include subjectContext section only when provided`() {
        val withoutRag = Prompts.mentorSystem(Strictness.HINTS, CoordMode.PIXELS_XY, emptyList())
        assertFalse(withoutRag.contains("Память предмета"))

        val withRag = Prompts.mentorSystem(
            Strictness.HINTS,
            CoordMode.PIXELS_XY,
            emptyList(),
            subjectContext = listOf("Конспект «Лекция 14 окт» (Матанализ, стр. 3): Критерий Коши"),
        )
        assertTrue(withRag.contains("Память предмета"))
        assertTrue(withRag.contains("Критерий Коши"))

        val textWithRag = Prompts.mentorTextChatSystem(
            Strictness.HINTS,
            subjectContext = listOf("Конспект «Лекция 14 окт» (Матанализ, стр. 3): Критерий Коши"),
        )
        assertTrue(textWithRag.contains("Память предмета"))
        assertTrue(textWithRag.contains("Критерий Коши"))
    }
}
