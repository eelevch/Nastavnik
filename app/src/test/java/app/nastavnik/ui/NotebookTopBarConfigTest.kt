package app.nastavnik.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotebookTopBarConfigTest {

    @Test
    fun `empty raw string decodes to default order`() {
        assertEquals(NotebookBarItem.DEFAULT_ORDER, NotebookBarItem.decode(""))
        assertEquals(NotebookBarItem.DEFAULT_ORDER, NotebookBarItem.decode("   "))
    }

    @Test
    fun `encode and decode round-trips custom order without duplicates`() {
        val custom = listOf(
            NotebookBarItem.UNDO,
            NotebookBarItem.REDO,
            NotebookBarItem.TITLE,
            NotebookBarItem.EXPORT_PDF,
            NotebookBarItem.UNDO, // duplicate should be stripped
        )
        val encoded = NotebookBarItem.encode(custom)
        val decoded = NotebookBarItem.decode(encoded)
        assertEquals(
            listOf(NotebookBarItem.UNDO, NotebookBarItem.REDO, NotebookBarItem.TITLE, NotebookBarItem.EXPORT_PDF),
            decoded,
        )
    }

    @Test
    fun `empty list stays empty after encode and decode`() {
        val encoded = NotebookBarItem.encode(emptyList())
        assertTrue(NotebookBarItem.decode(encoded).isEmpty())
    }

    @Test
    fun `unknown or removed legacy ids are skipped safely`() {
        val decoded = NotebookBarItem.decode("title,clean,unknown_id,pages,chat")
        assertEquals(
            listOf(NotebookBarItem.TITLE, NotebookBarItem.PAGES, NotebookBarItem.CHAT),
            decoded,
        )
    }

    @Test
    fun `moveLeft moveRight addItem and removeItem update ordering accurately`() {
        var items = listOf(NotebookBarItem.TITLE, NotebookBarItem.PAGES, NotebookBarItem.UNDO)
        items = NotebookBarItem.moveLeft(items, NotebookBarItem.UNDO)
        assertEquals(listOf(NotebookBarItem.TITLE, NotebookBarItem.UNDO, NotebookBarItem.PAGES), items)

        // Moving first element left is a safe no-op
        assertEquals(items, NotebookBarItem.moveLeft(items, NotebookBarItem.TITLE))

        items = NotebookBarItem.moveRight(items, NotebookBarItem.TITLE)
        assertEquals(listOf(NotebookBarItem.UNDO, NotebookBarItem.TITLE, NotebookBarItem.PAGES), items)

        // Moving last element right is a safe no-op
        assertEquals(items, NotebookBarItem.moveRight(items, NotebookBarItem.PAGES))

        items = NotebookBarItem.addItem(items, NotebookBarItem.PAPER)
        assertTrue(NotebookBarItem.PAPER in items)
        assertEquals(4, items.size)

        // Adding duplicate is a no-op
        assertEquals(items, NotebookBarItem.addItem(items, NotebookBarItem.PAPER))

        items = NotebookBarItem.removeItem(items, NotebookBarItem.TITLE)
        assertFalse(NotebookBarItem.TITLE in items)
        assertEquals(3, items.size)
    }
}
