package app.nastavnik.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import app.nastavnik.BuildConfig
import app.nastavnik.NastavnikApp
import app.nastavnik.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.system.exitProcess

/**
 * Чистая JVM-логика архивации и атомарного восстановления резервной копии
 * (распаковка во временную папку с подменой, чтобы сбой потока не уничтожил текущие данные).
 */
internal object BackupArchive {
    fun writeToZip(
        dataDir: File,
        filesDir: File,
        out: OutputStream,
        isMass: Boolean = BuildConfig.MASS,
    ): Int {
        var count = 0
        ZipOutputStream(out.buffered()).use { zip ->
            fun put(name: String, file: File) {
                zip.putNextEntry(ZipEntry(name).apply { time = file.lastModified() })
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
                count++
            }
            zip.putNextEntry(ZipEntry(BackupLayout.MANIFEST))
            zip.write("${BackupLayout.MAGIC}\n${System.currentTimeMillis()}\n".toByteArray())
            zip.closeEntry()
            File(dataDir, "databases").listFiles()
                ?.filter { it.isFile && it.name.startsWith(AppDatabase.DB_NAME) && !it.name.endsWith("-shm") }
                ?.forEach { put("db/${it.name}", it) }
            File(dataDir, "shared_prefs/${BackupLayout.PREFS_FILE}")
                .takeIf { it.exists() }
                ?.let { put("prefs/${BackupLayout.PREFS_FILE}", it) }
            for (dir in BackupLayout.dirsFor(isMass)) {
                val root = File(filesDir, dir)
                if (!root.exists()) continue
                root.walkTopDown().filter { it.isFile }.forEach { f ->
                    val rel = f.relativeTo(root).invariantSeparatorsPath
                    if (BackupLayout.shouldIncludeFile(dir, rel)) {
                        put("files/$dir/$rel", f)
                    }
                }
            }
        }
        return count
    }

    fun looksValid(input: InputStream): Boolean = runCatching {
        // Первый проход по ZipInputStream найдёт манифест, но для проверки целостности хвоста (EOCD)
        // дочитываем поток до конца в кольцевой хвост 66 КБ — без загрузки всего архива в память.
        val tailCap = 65_557
        val tail = ByteArray(tailCap)
        var totalRead = 0L
        var tailPos = 0
        val counting = object : InputStream() {
            override fun read(): Int {
                val b = input.read()
                if (b >= 0) {
                    tail[tailPos] = b.toByte()
                    tailPos = (tailPos + 1) % tailCap
                    totalRead++
                }
                return b
            }

            override fun read(buf: ByteArray, off: Int, len: Int): Int {
                val n = input.read(buf, off, len)
                if (n > 0) {
                    var rem = n
                    var src = off
                    if (rem >= tailCap) {
                        System.arraycopy(buf, off + rem - tailCap, tail, 0, tailCap)
                        tailPos = 0
                    } else {
                        val first = minOf(rem, tailCap - tailPos)
                        System.arraycopy(buf, src, tail, tailPos, first)
                        tailPos = (tailPos + first) % tailCap
                        src += first
                        rem -= first
                        if (rem > 0) {
                            System.arraycopy(buf, src, tail, 0, rem)
                            tailPos = rem
                        }
                    }
                    totalRead += n
                }
                return n
            }

            override fun close() {
                input.close()
            }
        }

        var manifestOk = false
        ZipInputStream(counting).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                if (e.name == BackupLayout.MANIFEST) {
                    manifestOk = zip.readBytes().decodeToString().startsWith(BackupLayout.MAGIC)
                    break
                }
                e = zip.nextEntry
            }
            if (manifestOk) {
                val drain = ByteArray(16 * 1024)
                while (counting.read(drain) >= 0) { /* дочитываем хвост архива */ }
            }
        }
        if (!manifestOk || totalRead < 22L) return@runCatching false
        val tailLen = minOf(totalRead, tailCap.toLong()).toInt()
        val linearTail = ByteArray(tailLen)
        if (totalRead <= tailCap) {
            System.arraycopy(tail, 0, linearTail, 0, tailLen)
        } else {
            val firstPart = tailCap - tailPos
            System.arraycopy(tail, tailPos, linearTail, 0, firstPart)
            System.arraycopy(tail, 0, linearTail, firstPart, tailPos)
        }
        hasValidZipEocd(linearTail)
    }.getOrDefault(false)

    /**
     * Проверяет наличие корректной записи End of Central Directory (`PK\005\006`) в хвосте ZIP-архива.
     * Защищает от оборванных на границе файла архивов, на которых `ZipInputStream` молча возвращает `null`.
     */
    internal fun hasValidZipEocd(bytes: ByteArray): Boolean {
        if (bytes.size < 22) return false
        val minPos = (bytes.size - 65_557).coerceAtLeast(0)
        for (i in (bytes.size - 22) downTo minPos) {
            if (bytes[i] == 0x50.toByte() &&
                bytes[i + 1] == 0x4B.toByte() &&
                bytes[i + 2] == 0x05.toByte() &&
                bytes[i + 3] == 0x06.toByte()
            ) {
                val commentLen = (bytes[i + 20].toInt() and 0xFF) or ((bytes[i + 21].toInt() and 0xFF) shl 8)
                if (i + 22 + commentLen == bytes.size) return true
            }
        }
        return false
    }

    const val DEFAULT_MAX_ENTRIES = 20_000
    const val DEFAULT_MAX_ENTRY_BYTES = 256L * 1024 * 1024
    const val DEFAULT_MAX_TOTAL_BYTES = 1024L * 1024 * 1024

    /**
     * Сначала распаковывает весь архив во временную папку; если архив оборван, повреждён
     * или превышает лимиты распаковки (защита от zip-бомбы) — временная папка удаляется,
     * а текущие данные пользователя остаются нетронутыми.
     */
    fun restoreFromZip(
        dataDir: File,
        filesDir: File,
        open: () -> InputStream?,
        isMass: Boolean = BuildConfig.MASS,
        beforeSwap: () -> Unit = {},
        maxEntries: Int = DEFAULT_MAX_ENTRIES,
        maxEntryBytes: Long = DEFAULT_MAX_ENTRY_BYTES,
        maxTotalBytes: Long = DEFAULT_MAX_TOTAL_BYTES,
    ): Boolean {
        if (open()?.let { looksValid(it) } != true) return false
        val staging = File(dataDir, "restore_tmp_${System.currentTimeMillis()}")
        try {
            staging.mkdirs()
            val stream = open() ?: return false
            var manifestSeen = false
            var entryCount = 0
            var totalBytes = 0L
            val copyBuf = ByteArray(16 * 1024)
            ZipInputStream(stream).use { zip ->
                var e = zip.nextEntry
                while (e != null) {
                    entryCount++
                    if (entryCount > maxEntries) return false
                    if (e.name == BackupLayout.MANIFEST) {
                        val header = ByteArray(256)
                        val n = zip.read(header)
                        manifestSeen = n > 0 && String(header, 0, n, Charsets.UTF_8).startsWith(BackupLayout.MAGIC)
                    } else if (!e.isDirectory) {
                        val rel = BackupLayout.target(e.name, isMass = isMass)
                        if (rel != null) {
                            val dst = File(staging, rel)
                            dst.parentFile?.mkdirs()
                            var entryBytes = 0L
                            dst.outputStream().use { out ->
                                while (true) {
                                    val n = zip.read(copyBuf)
                                    if (n < 0) break
                                    entryBytes += n
                                    totalBytes += n
                                    if (entryBytes > maxEntryBytes || totalBytes > maxTotalBytes) {
                                        return false
                                    }
                                    out.write(copyBuf, 0, n)
                                }
                            }
                        }
                    }
                    e = zip.nextEntry
                }
            }
            if (!manifestSeen) return false

            beforeSwap()

            // Подмена базы данных (только если в архиве действительно есть база)
            val stagedDbFiles = File(staging, "databases").listFiles()?.filter { it.isFile }.orEmpty()
            if (stagedDbFiles.isNotEmpty()) {
                val dbDst = File(dataDir, "databases").apply { mkdirs() }
                dbDst.listFiles()?.filter { it.name.startsWith(AppDatabase.DB_NAME) }?.forEach { it.delete() }
                stagedDbFiles.forEach { src ->
                    copyOrMove(src, File(dbDst, src.name))
                }
            }

            // Подмена настроек (без ключей)
            val stagedPrefs = File(staging, "shared_prefs/${BackupLayout.PREFS_FILE}")
            if (stagedPrefs.exists()) {
                val prefsDst = File(dataDir, "shared_prefs/${BackupLayout.PREFS_FILE}")
                prefsDst.parentFile?.mkdirs()
                copyOrMove(stagedPrefs, prefsDst)
            }

            // Подмена файловых директорий
            for (dir in BackupLayout.dirsFor(isMass)) {
                val dstDir = File(filesDir, dir)
                val srcDir = File(staging, "files/$dir")
                if (dir == "covers") {
                    // В covers удаляем только user_* (не трогаем постороннее) и переносим восстановленные user_*.
                    dstDir.listFiles()?.filter { it.name.startsWith("user_") }?.forEach { it.delete() }
                    if (srcDir.exists()) {
                        dstDir.mkdirs()
                        srcDir.listFiles()?.forEach { src ->
                            if (src.isFile && src.name.startsWith("user_")) {
                                copyOrMove(src, File(dstDir, src.name))
                            }
                        }
                    }
                } else {
                    dstDir.deleteRecursively()
                    if (srcDir.exists()) {
                        moveTree(srcDir, dstDir)
                    }
                }
            }
            return true
        } catch (_: Exception) {
            return false
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun copyOrMove(src: File, dst: File) {
        dst.parentFile?.mkdirs()
        if (dst.exists()) dst.delete()
        if (!src.renameTo(dst)) {
            src.copyTo(dst, overwrite = true)
            src.delete()
        }
    }

    private fun moveTree(srcDir: File, dstDir: File) {
        dstDir.parentFile?.mkdirs()
        if (!srcDir.renameTo(dstDir)) {
            srcDir.copyRecursively(dstDir, overwrite = true)
            srcDir.deleteRecursively()
        }
    }
}

/**
 * Резервная копия: база (задачи, чистовики, карточки, прогресс), тетради, PDF чистовиков, настройки
 * и (в массовой редакции) выбранные программы/учебники с пользовательскими обложками.
 * API-ключи хранятся отдельно в зашифрованном виде и в копию не попадают — после восстановления их вводят заново.
 */
object Backup {
    suspend fun write(app: NastavnikApp, out: OutputStream): Int = withContext(Dispatchers.IO) {
        // Сбрасываем журнал WAL в основной файл базы, чтобы копия была целой.
        runCatching { app.db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() } }
        val dataDir = app.filesDir.parentFile!!
        BackupArchive.writeToZip(dataDir, app.filesDir, out, isMass = BuildConfig.MASS)
    }

    /** Проверка без распаковки: это наша копия? */
    fun looksValid(input: InputStream): Boolean = BackupArchive.looksValid(input)

    /**
     * Восстановить: архив сперва полностью распаковывается во временную папку, затем заменяет текущие данные.
     * После этого приложение перезапускается — открытая база и настройки в памяти больше не годятся.
     */
    suspend fun restore(app: NastavnikApp, open: () -> InputStream?): Boolean = withContext(Dispatchers.IO) {
        val dataDir = app.filesDir.parentFile!!
        BackupArchive.restoreFromZip(
            dataDir = dataDir,
            filesDir = app.filesDir,
            open = open,
            isMass = BuildConfig.MASS,
            beforeSwap = { runCatching { app.db.close() } },
        )
    }

    /** Мгновенный перезапуск задачи в новом процессе — работает на Android 14–16 без блокировки фоновых Alarm'ов. */
    fun restart(context: Context) {
        runCatching {
            val restartIntent = Intent.makeRestartActivityTask(ComponentName(context, MainActivity::class.java))
            context.startActivity(restartIntent)
        }
        exitProcess(0)
    }
}
