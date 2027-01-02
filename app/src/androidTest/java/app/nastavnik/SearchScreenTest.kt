package app.nastavnik

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.nastavnik.data.CleanNoteEntity
import app.nastavnik.notes.CleanNote
import app.nastavnik.notes.CleanNoteParser
import app.nastavnik.notes.NoteBlock
import app.nastavnik.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SearchScreenTest {
    @Test
    fun cleanNoteOnlyMatchOpensSavedTextWithoutPdf() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        androidx.test.uiautomator.Configurator.getInstance().waitForIdleTimeout = 500L
        val notes = context.app.db.cleanNotes()
        val term = "lookup" + System.nanoTime()
        val conclusion = "Предел равен единице"
        val note = CleanNote(
            title = "Замечательный предел",
            blocks = listOf(NoteBlock(text = "$term " + "пример ".repeat(24) + conclusion)),
        )
        val id = runBlocking {
            notes.insert(CleanNoteEntity(
                conversationId = null, subject = "", title = note.title, json = CleanNoteParser.toJson(note),
                pdfPath = null, pngPaths = null, publicPath = null, createdAt = System.currentTimeMillis(),
            ))
        }
        try {
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_SEARCH)
            ActivityScenario.launch<MainActivity>(intent).use {
                val field = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 10_000)
                checkNotNull(field).text = term
                assertTrue("Пропала группа чистовиков", device.wait(Until.hasObject(By.text("ЧИСТОВИКИ · 1")), 8_000))
                val title = By.text(note.title)
                checkNotNull(device.wait(Until.findObject(title), 5_000)).click()
                assertTrue("Не открылся весь текст", device.wait(Until.hasObject(By.textContains(conclusion)), 5_000))
                android.os.SystemClock.sleep(500)
                checkNotNull(device.wait(Until.findObject(title), 5_000)).click()
                assertTrue("Текст не свернулся", device.wait(Until.gone(By.textContains(conclusion)), 8_000))
            }
        } finally {
            runBlocking { notes.delete(id) }
        }
    }
}
