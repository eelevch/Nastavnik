package app.nastavnik

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.nastavnik.ui.CustomMascotSprites
import app.nastavnik.ui.MascotEmotion
import app.nastavnik.ui.MascotLibrary
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class MascotLibraryTest {
    @Test fun formatsAndProfilesSurviveSwitching() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val library = MascotLibrary(context)
        val previous = library.active
        val source = File.createTempFile("mascot", ".img", context.cacheDir)
        val bitmap = Bitmap.createBitmap(80, 48, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        bitmap.setPixel(1, 1, Color.TRANSPARENT)
        val emotion = MascotEmotion.IDLE
        val sprites = CustomMascotSprites
        library.save("First", true)
        val first = library.active
        try {
            source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            assertTrue(sprites.save(context, emotion, Uri.fromFile(source)))
            val png = requireNotNull(sprites.loadBitmapSync(context, emotion))
            assertEquals(80, png.width)
            assertEquals(0, Color.alpha(png.getPixel(1, 1)))
            assertEquals(255, Color.alpha(png.getPixel(0, 0)))
            library.save("Second", true)
            try {
                assertFalse(sprites.hasAny(context))
                source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                assertTrue(sprites.save(context, emotion, Uri.fromFile(source)))
                val photo = requireNotNull(sprites.loadBitmapSync(context, MascotEmotion.SPEAKING))
                assertEquals(48, photo.width)
                assertEquals(0, Color.alpha(photo.getPixel(0, 0)))
                assertEquals(255, Color.alpha(photo.getPixel(24, 24)))
                library.save("Renamed", false)
                assertEquals("Renamed", MascotLibrary(context).profiles[library.active])
            } finally {
                library.delete()
            }
            library.select(first)
            assertEquals(80, sprites.loadBitmapSync(context, emotion)?.width)
        } finally {
            library.select(first)
            library.delete()
            library.select(previous)
            source.delete()
            bitmap.recycle()
        }
    }
}
