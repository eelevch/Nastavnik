package app.nastavnik.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** Свежая сборка в GitHub Releases: номер, ссылка на APK, размер и контрольная сумма SHA-256. */
data class UpdateInfo(
    val build: Int,
    val apkUrl: String,
    val sizeBytes: Long,
    val title: String,
    val sha256: String? = null,
    val sha256Url: String? = null,
)

/** Разбор ответа GitHub API `releases/latest`. Без Android — проверяется тестами. */
object UpdateCheck {
    const val REPO = "eelevch/Nastavnik"
    const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"

    private val json = Json { ignoreUnknownKeys = true }

    private fun isTrustedDownloadUrl(url: String): Boolean =
        url.startsWith("https://github.com/eelevch/Nastavnik/", ignoreCase = true)

    /** Обновление, если релиз новее [currentBuild], не совпадает с [currentVersionName] и в нём есть APK; иначе null. */
    fun parse(body: String, currentBuild: Int, apkName: String = "nastavnik.apk", currentVersionName: String = ""): UpdateInfo? {
        val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val tag = obj.str("tag_name") ?: return null
        val latestVer = tag.removePrefix("v").trim()
        val curVer = currentVersionName.trim().removePrefix("v").trim()
        if (curVer.isNotBlank() && latestVer.equals(curVer, ignoreCase = true)) {
            return null
        }
        val semver = Regex("v?(\\d+)\\.(\\d+)(?:\\.(\\d+))?").find(tag)
        val build = if (semver != null) {
            val maj = semver.groupValues[1].toIntOrNull() ?: return null
            val min = semver.groupValues[2].toIntOrNull() ?: return null
            val patch = semver.groupValues.getOrNull(3)?.takeIf { it.isNotBlank() }?.toIntOrNull() ?: 0
            if (maj > 20_000 || min > 99 || patch > 99) return null
            maj * 10000 + min * 100 + patch
        } else {
            Regex("(\\d+)$").find(tag)?.value?.toIntOrNull() ?: return null
        }
        if (build <= currentBuild) return null
        // В релизе несколько APK — берём только свой.
        val assets = (obj["assets"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val asset = assets.firstOrNull { it.str("name") == apkName && it.str("name")?.endsWith(".apk") == true } ?: return null
        val url = asset.str("browser_download_url") ?: return null
        if (!isTrustedDownloadUrl(url)) return null

        val shaAssetUrl = assets.firstOrNull { it.str("name").equals("sha256sums.txt", ignoreCase = true) }
            ?.str("browser_download_url")
            ?.takeIf(::isTrustedDownloadUrl)

        val notes = obj.str("body")
        val sha256 = extractSha256(notes, apkName)

        return UpdateInfo(
            build = build,
            apkUrl = url,
            sizeBytes = asset.str("size")?.toLongOrNull() ?: 0,
            title = obj.str("name") ?: tag,
            sha256 = sha256,
            sha256Url = shaAssetUrl,
        )
    }

    fun extractSha256(notes: String?, apkName: String): String? {
        if (notes.isNullOrBlank()) return null
        val escaped = Regex.escape(apkName)
        // Формат sha256sum (включая строки с отступами внутри markdown code-block): "<64-hex> [*]?<filename>"
        val r1 = Regex("""(?im)^\s*([a-f0-9]{64})\s+[*]?$escaped\s*$""").find(notes)
        if (r1 != null) return r1.groupValues[1].lowercase()
        // Формат "filename: <64-hex>" или "filename - <64-hex>"
        val r2 = Regex("""(?im)^\s*$escaped[:\s\-]+([a-f0-9]{64})\s*$""").find(notes)
        if (r2 != null) return r2.groupValues[1].lowercase()
        // Произвольный формат "filename ... <64-hex>" в пределах одной строки
        val r3 = Regex("""(?i)$escaped[^\r\n]*?([a-f0-9]{64})""").find(notes)
        if (r3 != null) return r3.groupValues[1].lowercase()
        return null
    }

    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
}
