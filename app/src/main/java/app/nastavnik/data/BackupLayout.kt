package app.nastavnik.data

import app.nastavnik.BuildConfig

/** Что лежит в резервной копии и куда это возвращается. Без Android — чтобы проверить тестами. */
object BackupLayout {
    const val MANIFEST = "nastavnik-backup.txt"
    const val MAGIC = "nastavnik-backup v1"

    /** Папки внутри files/, которые копируем: тетради, чистовики, запомненные страницы конспекта. */
    val FILE_DIRS = listOf("notebooks", "notes", "notebook")

    /** Дополнительные папки массовой редакции: выбранные программы/учебники и пользовательские обложки. */
    val MASS_EXTRA_DIRS = listOf("programs", "covers")

    fun dirsFor(isMass: Boolean = BuildConfig.MASS): List<String> =
        if (isMass) FILE_DIRS + MASS_EXTRA_DIRS else FILE_DIRS

    /** Для `covers` в копию попадают только снятые пользователем обложки `user_*`, без сетевого кэша. */
    fun shouldIncludeFile(dir: String, relativePath: String): Boolean {
        if (dir == "covers") {
            val fileName = relativePath.substringAfterLast('/')
            return fileName.startsWith("user_")
        }
        return true
    }

    /**
     * Куда распаковать запись архива (путь относительно корня данных приложения) или null,
     * если запись чужая или пытается выйти за пределы папки («../»).
     */
    fun target(entry: String, isMass: Boolean = BuildConfig.MASS): String? {
        val name = entry.replace('\\', '/')
        if (name.startsWith("/") || name.split('/').any { it == ".." || it == "." }) return null
        return when {
            name.startsWith("db/") && name.count { it == '/' } == 1 &&
                name.removePrefix("db/").startsWith(AppDatabase.DB_NAME) && !name.endsWith("-shm") ->
                "databases/" + name.removePrefix("db/")
            name == "prefs/$PREFS_FILE" -> "shared_prefs/$PREFS_FILE"
            FILE_DIRS.any { name.startsWith("files/$it/") } -> name
            isMass && name.startsWith("files/programs/") -> name
            isMass && name.startsWith("files/covers/") &&
                shouldIncludeFile("covers", name.removePrefix("files/covers/")) -> name
            else -> null
        }
    }

    /** Настройки без ключей: файл защищённого хранилища в копию не попадает никогда. */
    const val PREFS_FILE = "settings.xml"
}
