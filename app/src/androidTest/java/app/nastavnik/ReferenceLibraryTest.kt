package app.nastavnik

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.nastavnik.study.ReferenceKind
import app.nastavnik.study.ReferenceLibrary
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReferenceLibraryTest {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.app

    @Test fun pdfPersistsAfterSourceIsGoneAndRemembersReadingPosition() = runBlocking<Unit> {
        val file = File.createTempFile("example", ".pdf", app.cacheDir)
        val pdf = PdfDocument()
        try {
            repeat(4) { i ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(300, 400, i + 1).create())
                page.canvas.drawColor(if (i == 3) Color.BLUE else Color.WHITE)
                pdf.finishPage(page)
            }
            file.outputStream().use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
        val lib = app.references
        val id = app.notebooks.store.newId()
        val book = lib.importFile(Uri.fromFile(file)).getOrThrow().book
        try {
            assertEquals(4, book.pages)
            assertTrue(lib.importFile(Uri.fromFile(file)).getOrThrow().existing)
            assertEquals(1, lib.list().count { it.id == book.id })
            assertTrue(lib.rename(book, "Геометрия"))
            lib.pin(id, book.id, true)
            lib.rememberPage(book, 80)
            assertTrue(file.delete())
            val restored = ReferenceLibrary(app)
            assertEquals(book.id, restored.pinned(id))
            assertTrue(restored.expanded(id))
            assertEquals("Геометрия", restored.find(book.id)?.title)
            assertEquals(3, restored.currentPage(book))
            val image = requireNotNull(restored.render(book, restored.currentPage(book), 1200))
            assertEquals(1200, image.height)
            assertTrue(Color.blue(image.getPixel(10, 10)) > 240)
            assertTrue(Color.red(image.getPixel(10, 10)) < 30)
            image.recycle()
            assertTrue(restored.remove(book))
            assertNull(lib.pinned(id))
            assertNull(lib.find(book.id))
        } finally {
            lib.remove(book)
            file.delete()
        }
    }

    @Test fun invalidInputAndLargePhotoDoNotLeavePartialBooks() = runBlocking<Unit> {
        val lib = app.references
        val before = lib.list().size
        val file = File.createTempFile("test", ".png", app.cacheDir)
        try {
            assertTrue(lib.importFile(Uri.fromFile(file)).isFailure)
            file.writeText("%PDF-1.6\nbroken")
            assertTrue(lib.importFile(Uri.fromFile(file)).isFailure)
            assertEquals(before, lib.list().size)
            val photo = Bitmap.createBitmap(3200, 1700, Bitmap.Config.ARGB_8888)
            photo.eraseColor(Color.GREEN)
            file.outputStream().use { photo.compress(Bitmap.CompressFormat.PNG, 100, it) }
            photo.recycle()
            val book = lib.importFile(Uri.fromFile(file)).getOrThrow().book
            try {
                assertEquals(ReferenceKind.IMAGE, book.kind)
                val image = requireNotNull(lib.render(book, 0, Int.MAX_VALUE))
                assertTrue(image.width * image.height <= 3_600_000)
                image.recycle()
                assertFalse(lib.rename(book, " "))
                assertTrue(lib.remove(book))
                assertTrue(file.isFile)
            } finally {
                lib.remove(book)
            }
        } finally {
            file.delete()
        }
    }
}
