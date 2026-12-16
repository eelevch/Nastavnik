package app.nastavnik.ui.mass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MassNavTest {

    @Test
    fun encodeDecodeRoundTripForEveryRoute() {
        val routes = listOf(
            MassRoute.Home(MassTab.STUDY),
            MassRoute.Home(MassTab.SHELF),
            MassRoute.Home(MassTab.NOTEBOOKS),
            MassRoute.Home(MassTab.ME),
            MassRoute.Subject("algebra"),
            MassRoute.TextbookPicker("history"),
            MassRoute.Coach(),
            MassRoute.Coach(
                subjectId = "physics",
                prompt = "Разбери задачу №5 | с переносом\nстроки и символами %&=?",
                photoUri = "content://com.android.providers.media.documents/document/image%3A42",
                conversationId = 99L,
            ),
            MassRoute.Practice(MassRoute.Practice.DAILY),
            MassRoute.Practice(MassRoute.Practice.topic("quadratic_eq")),
            MassRoute.Practice(MassRoute.Practice.code("A1B2")),
            MassRoute.Map,
            MassRoute.Lab("parabola"),
            MassRoute.Profile(direct = false),
            MassRoute.Profile(direct = true),
            MassRoute.Settings,
            MassRoute.Notebook(id = 17L, ask = null),
            MassRoute.Notebook(id = 42L, ask = "Объясни теорему Пифагора | шаг 1"),
            MassRoute.Review,
            MassRoute.CleanHistory,
            MassRoute.Clean,
            MassRoute.CleanTest,
            MassRoute.CoachHistory,
        )

        for (route in routes) {
            val encoded = route.encode()
            val decoded = MassRoute.decode(encoded)
            assertEquals("Round-trip failed for $route (encoded=$encoded)", route, decoded)
        }

        assertNull(MassRoute.decode(null))
        assertNull(MassRoute.decode(""))
        assertNull(MassRoute.decode("unknown_screen"))
        assertNull(MassRoute.decode("subject|"))
        assertNull(MassRoute.decode("notebook|not_a_number|"))
    }

    @Test
    fun backStackPushPopReplaceAndRestore() {
        val stack = MassBackStack(MassRoute.Home(MassTab.STUDY))
        assertFalse("Pop on single root must return false", stack.pop())
        assertEquals(MassRoute.Home(MassTab.STUDY), stack.top)

        // Home -> Subject -> Coach -> Settings -> Back -> Coach -> Back -> Subject -> Back -> Home
        stack.push(MassRoute.Subject("algebra"))
        stack.push(MassRoute.Coach(subjectId = "algebra"))
        stack.push(MassRoute.Settings)
        assertEquals(4, stack.size)
        assertEquals(MassRoute.Settings, stack.top)

        // Encode & restore simulates process death
        val restored = MassBackStack.decodeAll(stack.encodeAll())
        assertEquals(stack.toList(), restored.toList())

        assertTrue(restored.pop())
        assertEquals(MassRoute.Coach(subjectId = "algebra"), restored.top)
        assertTrue(restored.pop())
        assertEquals(MassRoute.Subject("algebra"), restored.top)

        // Subject -> Notebook -> Back returns to Subject (not Notebooks tab!)
        restored.push(MassRoute.Notebook(5L))
        assertTrue(restored.pop())
        assertEquals(MassRoute.Subject("algebra"), restored.top)

        // popTo Home
        restored.push(MassRoute.Map)
        assertTrue(restored.popTo { it is MassRoute.Home })
        assertEquals(1, restored.size)
        assertEquals(MassRoute.Home(MassTab.STUDY), restored.top)

        // replaceTop
        restored.replaceTop(MassRoute.Home(MassTab.ME))
        assertEquals(MassRoute.Home(MassTab.ME), restored.top)
        assertFalse(restored.pop())
    }

    @Test
    fun intentAllowlistBlocksSiriusScreensInMass() {
        assertEquals(MassRoute.Practice(), MassRoute.fromIntentScreen("practice", profileDone = true))
        assertEquals(MassRoute.Profile(direct = false), MassRoute.fromIntentScreen("practice", profileDone = false))
        assertEquals(MassRoute.Profile(direct = false), MassRoute.fromIntentScreen("map", profileDone = false))
        assertEquals(MassRoute.Map, MassRoute.fromIntentScreen("map", profileDone = true))
        assertEquals(MassRoute.Coach(), MassRoute.fromIntentScreen("coach", profileDone = true))
        assertEquals(MassRoute.Subject("algebra"), MassRoute.fromIntentScreen("subject", profileDone = true))
        assertEquals(MassRoute.Home(MassTab.NOTEBOOKS), MassRoute.fromIntentScreen("notebooks", profileDone = true))

        // Sirius-only / unsafe screens must be rejected
        for (blocked in listOf("lks", "lock_setup", "evening", "reminders", "onboarding", "schedule", "grades", "settings_advanced", "appearance")) {
            assertNull("Screen '$blocked' must be blocked in mass", MassRoute.fromIntentScreen(blocked, profileDone = true))
        }
    }
}
