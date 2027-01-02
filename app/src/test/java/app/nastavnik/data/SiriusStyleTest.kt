package app.nastavnik.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SiriusStyleTest {
    @Test fun roundTrip() {
        val style = SiriusStyle(font = 3, accent = 0xff558833.toInt(), details = true, blur = 0)
        assertEquals(style, SiriusStyle.decode(style.encode()))
    }

    @Test fun missingOrDamagedPreferences() {
        for (value in listOf(null, "", "bad", "{}", """{"future":1}""")) {
            assertEquals(SiriusStyle(), SiriusStyle.decode(value))
        }
    }

    @Test fun safeBounds() {
        val style = SiriusStyle.decode("""{"font":99,"radius":-2,"opacity":0,"spacing":-20}""")
        assertEquals(SiriusStyle(font = 3, radius = 0, opacity = 50, spacing = -1), style)
    }
}
