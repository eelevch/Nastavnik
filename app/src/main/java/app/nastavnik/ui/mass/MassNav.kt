package app.nastavnik.ui.mass

import app.nastavnik.program.SchoolSubject
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Типизированные маршруты массовой редакции («Наставник»).
 * Чистый Kotlin без Android-зависимостей — сериализуется в строковый стек для переживания смерти процесса.
 */
sealed interface MassRoute {
    fun encode(): String

    data class Home(val tab: MassTab = MassTab.STUDY) : MassRoute {
        override fun encode(): String = "home|${tab.name}"
    }

    data class Subject(val subjectId: String) : MassRoute {
        override fun encode(): String = "subject|${enc(subjectId)}"
    }

    data class TextbookPicker(val subjectId: String) : MassRoute {
        override fun encode(): String = "picker|${enc(subjectId)}"
    }

    data class Coach(
        val subjectId: String? = null,
        val prompt: String? = null,
        val photoUri: String? = null,
        val conversationId: Long? = null,
    ) : MassRoute {
        override fun encode(): String = listOf(
            "coach",
            enc(subjectId.orEmpty()),
            enc(prompt.orEmpty()),
            enc(photoUri.orEmpty()),
            conversationId?.toString().orEmpty(),
        ).joinToString("|")
    }

    data class Practice(val modeToken: String = DAILY) : MassRoute {
        override fun encode(): String = "practice|${enc(modeToken)}"

        companion object {
            const val DAILY = "daily"
            fun topic(topicId: String): String = "topic:$topicId"
            fun code(code: String): String = "code:$code"
        }
    }

    data object Map : MassRoute {
        override fun encode(): String = "map"
    }

    data class Lab(val labId: String = "parabola") : MassRoute {
        override fun encode(): String = "lab|${enc(labId)}"
    }

    data class Profile(val direct: Boolean = false) : MassRoute {
        override fun encode(): String = "profile|${if (direct) "1" else "0"}"
    }

    data object Settings : MassRoute {
        override fun encode(): String = "settings"
    }

    data class Notebook(val id: Long, val ask: String? = null) : MassRoute {
        override fun encode(): String = "notebook|$id|${enc(ask.orEmpty())}"
    }

    data object Review : MassRoute {
        override fun encode(): String = "review"
    }

    data object CleanHistory : MassRoute {
        override fun encode(): String = "clean_history"
    }

    data object Clean : MassRoute {
        override fun encode(): String = "clean"
    }

    data object CleanTest : MassRoute {
        override fun encode(): String = "clean_test"
    }

    data object CoachHistory : MassRoute {
        override fun encode(): String = "coach_history"
    }

    companion object {
        private fun enc(s: String): String = URLEncoder.encode(s, StandardCharsets.UTF_8.name())
        private fun dec(s: String): String =
            runCatching { URLDecoder.decode(s, StandardCharsets.UTF_8.name()) }.getOrDefault(s)

        fun decode(raw: String?): MassRoute? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split('|')
            return when (parts[0]) {
                "home" -> {
                    val tab = parts.getOrNull(1)?.let { name -> MassTab.entries.firstOrNull { it.name == name } }
                        ?: MassTab.STUDY
                    Home(tab)
                }
                "subject" -> {
                    val sid = parts.getOrNull(1)?.let(::dec).orEmpty().ifBlank { return null }
                    Subject(sid)
                }
                "picker" -> {
                    val sid = parts.getOrNull(1)?.let(::dec).orEmpty().ifBlank { return null }
                    TextbookPicker(sid)
                }
                "coach" -> {
                    val sid = parts.getOrNull(1)?.let(::dec)?.ifBlank { null }
                    val prompt = parts.getOrNull(2)?.let(::dec)?.ifBlank { null }
                    val photo = parts.getOrNull(3)?.let(::dec)?.ifBlank { null }
                    val convId = parts.getOrNull(4)?.toLongOrNull()
                    Coach(subjectId = sid, prompt = prompt, photoUri = photo, conversationId = convId)
                }
                "practice" -> {
                    val token = parts.getOrNull(1)?.let(::dec)?.ifBlank { Practice.DAILY } ?: Practice.DAILY
                    Practice(token)
                }
                "map" -> Map
                "lab" -> {
                    val labId = parts.getOrNull(1)?.let(::dec)?.ifBlank { "parabola" } ?: "parabola"
                    Lab(labId)
                }
                "profile" -> Profile(direct = parts.getOrNull(1) == "1")
                "settings" -> Settings
                "notebook" -> {
                    val id = parts.getOrNull(1)?.toLongOrNull() ?: return null
                    val ask = parts.getOrNull(2)?.let(::dec)?.ifBlank { null }
                    Notebook(id = id, ask = ask)
                }
                "review" -> Review
                "clean_history" -> CleanHistory
                "clean" -> Clean
                "clean_test" -> CleanTest
                "coach_history" -> CoachHistory
                else -> null
            }
        }

        /**
         * Строгий allowlist экранов, которые разрешено открывать внешним интентом в массовой редакции.
         * Защищает от запуска скрытых экранов Сириуса (`lks`, `lock_setup`, `onboarding`, `settings_advanced`, …).
         */
        fun fromIntentScreen(screen: String?, profileDone: Boolean): MassRoute? {
            if (screen.isNullOrBlank()) return null
            if (!profileDone && (screen == "practice" || screen == "map")) {
                return Profile(direct = false)
            }
            return when (screen) {
                "practice" -> Practice(Practice.DAILY)
                "map" -> Map
                "coach" -> Coach()
                "subject" -> Subject(SchoolSubject.ALGEBRA.id)
                "notebooks" -> Home(MassTab.NOTEBOOKS)
                else -> null
            }
        }
    }
}

/**
 * Настоящий стек навигации массовой редакции с корректным возвратом «Назад».
 */
class MassBackStack(initial: List<MassRoute>) {
    constructor(initial: MassRoute) : this(listOf(initial))

    private val entries = ArrayDeque<MassRoute>().apply {
        if (initial.isEmpty()) addLast(MassRoute.Home()) else addAll(initial)
    }

    val top: MassRoute get() = entries.last()
    val size: Int get() = entries.size

    fun push(route: MassRoute) {
        entries.addLast(route)
    }

    /** Удаляет верхний экран. Возвращает false, если в стеке остался один корневой экран. */
    fun pop(): Boolean {
        if (entries.size <= 1) return false
        entries.removeLast()
        return true
    }

    fun replaceTop(route: MassRoute) {
        if (entries.isNotEmpty()) entries.removeLast()
        entries.addLast(route)
    }

    fun reset(route: MassRoute) {
        entries.clear()
        entries.addLast(route)
    }

    /** Сворачивает стек до последнего элемента, удовлетворяющего [predicate]. */
    fun popTo(predicate: (MassRoute) -> Boolean): Boolean {
        val idx = entries.indexOfLast(predicate)
        if (idx < 0) return false
        while (entries.size - 1 > idx) {
            entries.removeLast()
        }
        return true
    }

    fun toList(): List<MassRoute> = entries.toList()

    fun encodeAll(): ArrayList<String> = ArrayList(entries.map { it.encode() })

    companion object {
        fun fromList(routes: List<MassRoute>, fallback: MassRoute = MassRoute.Home()): MassBackStack =
            MassBackStack(routes.ifEmpty { listOf(fallback) })

        fun decodeAll(encoded: List<String>?, fallback: MassRoute = MassRoute.Home()): MassBackStack =
            fromList(encoded.orEmpty().mapNotNull(MassRoute::decode), fallback)
    }
}
