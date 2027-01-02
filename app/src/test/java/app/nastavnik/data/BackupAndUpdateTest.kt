package app.nastavnik.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

class BackupAndUpdateTest {
    @get:Rule
    val tmp = TemporaryFolder()
    @Test
    fun backupEntriesGoOnlyWhereExpected() {
        assertEquals("databases/nastavnik.db", BackupLayout.target("db/nastavnik.db"))
        assertEquals("shared_prefs/settings.xml", BackupLayout.target("prefs/settings.xml"))
        assertEquals("files/notebooks/1/page_2.ink", BackupLayout.target("files/notebooks/1/page_2.ink"))
        assertEquals("files/notes/a/b.pdf", BackupLayout.target("files/notes/a/b.pdf"))
        // Ключи, чужие папки и попытки выйти наружу — мимо.
        assertNull(BackupLayout.target("prefs/secure_settings.xml"))
        assertNull(BackupLayout.target("files/notebooks/../../shared_prefs/x.xml"))
        assertNull(BackupLayout.target("/etc/passwd"))
        assertNull(BackupLayout.target("db/sub/x.db"))
        assertNull(BackupLayout.target("files/other/x"))

        // Mass-only entries: programs + user covers only (never cached net_ covers)
        assertEquals("files/programs/state.json", BackupLayout.target("files/programs/state.json", isMass = true))
        assertEquals("files/covers/user_algebra.jpg", BackupLayout.target("files/covers/user_algebra.jpg", isMass = true))
        assertNull(BackupLayout.target("files/covers/net_alg7.jpg", isMass = true))
        assertNull(BackupLayout.target("files/programs/state.json", isMass = false))
        assertNull(BackupLayout.target("files/covers/user_algebra.jpg", isMass = false))
    }

    @Test
    fun backupRoundTripForMassPreservesProgramsUserCoversAndProtectsAgainstCorruptZip() {
        val srcData = tmp.newFolder("src_data")
        val srcFiles = File(srcData, "files").apply { mkdirs() }
        File(srcData, "shared_prefs").apply { mkdirs() }
            .resolve("settings.xml").writeText("<map><int name=\"grade\" value=\"7\"/></map>")
        File(srcFiles, "programs").apply { mkdirs() }
            .resolve("state.json").writeText("""{"shelf":["algebra","physics"],"shelfGrade":7}""")
        val coversDir = File(srcFiles, "covers").apply { mkdirs() }
        File(coversDir, "user_algebra.jpg").writeBytes(byteArrayOf(1, 2, 3, 4))
        File(coversDir, "net_cached_123.jpg").writeBytes(byteArrayOf(9, 9, 9))
        File(srcFiles, "notebooks/1").apply { mkdirs() }
            .resolve("page_1.ink").writeText("ink-data")

        val zipOut = ByteArrayOutputStream()
        val count = BackupArchive.writeToZip(srcData, srcFiles, zipOut, isMass = true)
        assertTrue("Expected at least 4 archived files, got $count", count >= 4)
        val zipBytes = zipOut.toByteArray()

        // Restore into a fresh data dir
        val dstData = tmp.newFolder("dst_data")
        val dstFiles = File(dstData, "files").apply { mkdirs() }
        val ok = BackupArchive.restoreFromZip(
            dataDir = dstData,
            filesDir = dstFiles,
            open = { ByteArrayInputStream(zipBytes) },
            isMass = true,
        )
        assertTrue("Valid backup must restore cleanly", ok)
        assertTrue(File(dstFiles, "programs/state.json").readText().contains("algebra"))
        assertEquals(4, File(dstFiles, "covers/user_algebra.jpg").readBytes().size)
        assertFalse("Cached network cover must not be backed up", File(dstFiles, "covers/net_cached_123.jpg").exists())
        assertEquals("ink-data", File(dstFiles, "notebooks/1/page_1.ink").readText())

        // Corrupt/truncated archive must leave existing data untouched!
        val truncated = zipBytes.copyOf(zipBytes.size / 2)
        val failed = BackupArchive.restoreFromZip(
            dataDir = dstData,
            filesDir = dstFiles,
            open = { ByteArrayInputStream(truncated) },
            isMass = true,
        )
        assertFalse("Truncated backup must fail", failed)
        assertTrue("Existing programs/state.json must survive failed restore", File(dstFiles, "programs/state.json").exists())
        assertEquals("ink-data", File(dstFiles, "notebooks/1/page_1.ink").readText())
        // Zip-бомба: превышение лимита байт или числа файлов отклоняется без порчи текущих данных.
        val tooManyEntries = BackupArchive.restoreFromZip(
            dataDir = dstData,
            filesDir = dstFiles,
            open = { ByteArrayInputStream(zipBytes) },
            isMass = true,
            maxEntries = 2,
        )
        assertFalse("Archive exceeding maxEntries must be rejected", tooManyEntries)
        assertEquals("ink-data", File(dstFiles, "notebooks/1/page_1.ink").readText())

        val tooLargeBytes = BackupArchive.restoreFromZip(
            dataDir = dstData,
            filesDir = dstFiles,
            open = { ByteArrayInputStream(zipBytes) },
            isMass = true,
            maxTotalBytes = 10L,
        )
        assertFalse("Archive exceeding maxTotalBytes must be rejected", tooLargeBytes)
        assertEquals("ink-data", File(dstFiles, "notebooks/1/page_1.ink").readText())
    }

    private fun release(tag: String, url: String = "https://github.com/eelevch/Nastavnik/releases/download/$tag/nastavnik.apk") =
        """{"tag_name":"$tag","name":"Наставник, сборка","assets":[{"name":"notes.txt","browser_download_url":"x"},{"name":"nastavnik.apk","size":12000000,"browser_download_url":"$url"}]}"""

    @Test
    fun updateOnlyWhenNewerAndFromOurRepo() {
        val u = UpdateCheck.parse(release("build-57"), currentBuild = 50)!!
        assertEquals(57, u.build)
        assertEquals(12_000_000L, u.sizeBytes)
        assertNull(UpdateCheck.parse(release("build-50"), 50))
        assertNull(UpdateCheck.parse(release("build-60", "https://evil.example/app.apk"), 50))
        assertNull(UpdateCheck.parse(release("build-60", "https://github.com/Ee1evch/touchnotes/releases/download/build-60/nastavnik.apk"), 50))
        assertNull(UpdateCheck.parse("{\"tag_name\":\"build-70\",\"assets\":[]}", 50))
        assertNull(UpdateCheck.parse("не json", 50))
        // В релизе есть и APK родителя — берём свой, даже если родительский идёт первым.
        val both = """{"tag_name":"build-80","assets":[{"name":"parent.apk","browser_download_url":"https://github.com/eelevch/Nastavnik/releases/download/build-80/parent.apk"},""" +
            """{"name":"nastavnik.apk","size":5,"browser_download_url":"https://github.com/eelevch/Nastavnik/releases/download/build-80/nastavnik.apk"}]}"""
        assertEquals("https://github.com/eelevch/Nastavnik/releases/download/build-80/nastavnik.apk", UpdateCheck.parse(both, 50)!!.apkUrl)
        assertNull(UpdateCheck.parse("""{"tag_name":"build-81","assets":[{"name":"parent.apk","browser_download_url":"https://github.com/eelevch/Nastavnik/releases/download/build-81/parent.apk"}]}""", 50))
        // Выбирает свой APK по имени.
        val three = """{"tag_name":"build-82","assets":[{"name":"nastavnik.apk","browser_download_url":"https://github.com/eelevch/Nastavnik/releases/download/build-82/nastavnik.apk"},""" +
            """{"name":"student.apk","browser_download_url":"https://github.com/eelevch/Nastavnik/releases/download/build-82/student.apk"}]}"""
        assertEquals("https://github.com/eelevch/Nastavnik/releases/download/build-82/student.apk", UpdateCheck.parse(three, 50, "student.apk")!!.apkUrl)

        // Семантическая версия v1.1.11 корректно распознаётся новее старых сборок
        val semverRelease = release("v1.1.11")
        val semverUpdate = UpdateCheck.parse(semverRelease, currentBuild = 10110)!!
        assertEquals(10111, semverUpdate.build)
        assertNull(UpdateCheck.parse(semverRelease, currentBuild = 10111))
        // Если версия совпадает со строкой текущей версии — баннер не показывается
        assertNull(UpdateCheck.parse(semverRelease, currentBuild = 10110, currentVersionName = "1.1.11"))
        assertNull(UpdateCheck.parse(semverRelease, currentBuild = 10110, currentVersionName = "v1.1.11"))

        // Версии с 2 числами (v1.3) и из репозитория Nastavnik корректно парсятся; похожий чужой аккаунт Ee1evch отклоняется
        val nastavnikRelease = release("v1.3", url = "https://github.com/eelevch/Nastavnik/releases/download/v1.3/nastavnik.apk")
        val nastavnikUpdate = UpdateCheck.parse(nastavnikRelease, currentBuild = 10125)!!
        assertEquals(10300, nastavnikUpdate.build)
        assertEquals("https://github.com/eelevch/Nastavnik/releases/download/v1.3/nastavnik.apk", nastavnikUpdate.apkUrl)
        assertNull(UpdateCheck.parse(release("v1.3", url = "https://github.com/Ee1evch/Nastavnik/releases/download/v1.3/nastavnik.apk"), currentBuild = 10125))

        // Извлечение SHA-256 из тела релиза (включая строки с отступами в code-block) и sha256sums.txt asset
        val bodyWithSha = """{"tag_name":"v1.1.11","body":"Хеши:\n    11223344556677889900aabbccddeeff11223344556677889900aabbccddeeff  nastavnik.apk\naabbccddeeff11223344556677889900aabbccddeeff11223344556677889900  student.apk","assets":[{"name":"nastavnik.apk","size":5,"browser_download_url":"https://github.com/eelevch/Nastavnik/releases/download/v1.1.11/nastavnik.apk"},{"name":"sha256sums.txt","browser_download_url":"https://github.com/eelevch/Nastavnik/releases/download/v1.1.11/sha256sums.txt"}]}"""
        val parsedWithSha = UpdateCheck.parse(bodyWithSha, currentBuild = 10110)!!
        assertEquals("11223344556677889900aabbccddeeff11223344556677889900aabbccddeeff", parsedWithSha.sha256)
        assertEquals("https://github.com/eelevch/Nastavnik/releases/download/v1.1.11/sha256sums.txt", parsedWithSha.sha256Url)

        // Актуальный репозиторий eelevch/Nastavnik и парсинг релиза v1.5.0 с SHA-256
        assertEquals("eelevch/Nastavnik", UpdateCheck.REPO)
        assertEquals("https://api.github.com/repos/eelevch/Nastavnik/releases/latest", UpdateCheck.LATEST_URL)
        val sha150 = "d702dc0ab95a72fcd6baef38dcc17d8ae009a4b0247be02d252c178f20356c03"
        val release150 = """{"tag_name":"v1.5.0","name":"Наставник v1.5.0","body":"Релиз\n\n$sha150  nastavnik.apk","assets":[{"name":"nastavnik.apk","size":7400000,"browser_download_url":"https://github.com/eelevch/Nastavnik/releases/download/v1.5.0/nastavnik.apk"}]}"""
        val u150 = UpdateCheck.parse(release150, currentBuild = 10409, currentVersionName = "1.4.9")!!
        assertEquals(10500, u150.build)
        assertEquals("https://github.com/eelevch/Nastavnik/releases/download/v1.5.0/nastavnik.apk", u150.apkUrl)
        assertEquals(sha150, u150.sha256)
        assertNull(UpdateCheck.parse(release150, currentBuild = 10500))
        assertNull(UpdateCheck.parse(release150, currentBuild = 10409, currentVersionName = "1.5.0"))

        // Массовая редакция: nastavnik-mass.apk принимается только когда версия строго больше текущей
        val release190 = """{"tag_name":"v1.9.0","name":"Наставник 1.9.0","body":"$sha150  nastavnik-mass.apk","assets":[{"name":"nastavnik-mass.apk","size":8000000,"browser_download_url":"https://github.com/eelevch/Nastavnik/releases/download/v1.9.0/nastavnik-mass.apk"}]}"""
        val u190 = UpdateCheck.parse(release190, currentBuild = 10800, apkName = "nastavnik-mass.apk", currentVersionName = "1.8.0")!!
        assertEquals(10900, u190.build)
        assertEquals(sha150, u190.sha256)
        assertNull(UpdateCheck.parse(release190, currentBuild = 10900, apkName = "nastavnik-mass.apk", currentVersionName = "1.8.0"))
    }
}
