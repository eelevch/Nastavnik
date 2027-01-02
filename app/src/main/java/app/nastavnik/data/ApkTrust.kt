package app.nastavnik.data

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import app.nastavnik.BuildConfig
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/** Результат проверки целостности и доверенности APK-файла. */
sealed class TrustResult {
    data object Valid : TrustResult()
    data class Rejected(val reason: String, val isSignatureMismatch: Boolean = false) : TrustResult()
}

/**
 * Защита обновления приложения (ApkTrust):
 * 1. Проверка контрольной суммы SHA-256 файла.
 * 2. Проверка соответствия applicationId (пакета).
 * 3. Защита от отката версии (downgrade attack): versionCode обновления >= текущего.
 * 4. Проверка отпечатка ключа подписи (SHA-256 сертификата) против установленного приложения.
 * 5. В случае отклонения файл немедленно удаляется.
 */
object ApkTrust {

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(64 * 1024)
            var n: Int
            while (fis.read(buf).also { n = it } != -1) {
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun computeCertFingerprint(certBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(certBytes).joinToString(":") { "%02X".format(it) }
    }

    fun verifyMetadata(
        apkPackage: String?,
        expectedPackage: String,
        apkVersionCode: Long,
        currentVersionCode: Long,
        apkCertFingerprints: List<String>,
        currentCertFingerprints: List<String>,
        fileDigestSha256: String,
        expectedDigestSha256: String? = null,
        failClosedOnEmptyCerts: Boolean = true,
        requireStrictlyGreaterVersion: Boolean = BuildConfig.MASS,
        requireExpectedDigest: Boolean = false,
    ): TrustResult {
        if (apkPackage == null || apkPackage != expectedPackage) {
            return TrustResult.Rejected("Пакет обновления ($apkPackage) не совпадает с установленным ($expectedPackage)")
        }
        if (apkVersionCode < currentVersionCode) {
            return TrustResult.Rejected("Попытка отката версии: $apkVersionCode < $currentVersionCode")
        }
        if (requireStrictlyGreaterVersion && apkVersionCode == currentVersionCode) {
            return TrustResult.Rejected("Обновление не новее установленной версии: $apkVersionCode == $currentVersionCode")
        }
        if (requireExpectedDigest && expectedDigestSha256.isNullOrBlank()) {
            return TrustResult.Rejected("Не удалось получить контрольную сумму SHA-256 релиза. Установка отклонена.")
        }
        if (!expectedDigestSha256.isNullOrBlank() && !fileDigestSha256.equals(expectedDigestSha256, ignoreCase = true)) {
            return TrustResult.Rejected("Контрольная сумма SHA-256 ($fileDigestSha256) не совпадает с ожидаемой ($expectedDigestSha256)")
        }
        if (failClosedOnEmptyCerts && (currentCertFingerprints.isEmpty() || apkCertFingerprints.isEmpty())) {
            return TrustResult.Rejected(
                "Не удалось проверить ключ подписи обновления. Установка отклонена.",
                isSignatureMismatch = true,
            )
        }
        if (currentCertFingerprints.isNotEmpty() && apkCertFingerprints.isNotEmpty()) {
            val matches = apkCertFingerprints.toSet() == currentCertFingerprints.toSet()
            if (!matches) {
                return TrustResult.Rejected(
                    "Ключ подписи релиза изменился. Сделайте резервную копию настроек и переустановите приложение.",
                    isSignatureMismatch = true
                )
            }
        }
        return TrustResult.Valid
    }

    fun getInstalledCertFingerprints(context: Context): List<String> {
        return runCatching {
            val pm = context.packageManager
            val pkg = context.packageName
            val pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
            extractCertFingerprints(pi)
        }.getOrDefault(emptyList())
    }

    fun getApkCertFingerprints(context: Context, apkFile: File): Pair<PackageInfo?, List<String>> {
        return runCatching {
            val pm = context.packageManager
            val pi = pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            pi to (pi?.let { extractCertFingerprints(it) } ?: emptyList())
        }.getOrDefault(null to emptyList())
    }

    private fun extractCertFingerprints(pi: PackageInfo): List<String> {
        val signingInfo = pi.signingInfo ?: return emptyList()
        val certs = signingInfo.apkContentsSigners ?: return emptyList()
        return certs.map { computeCertFingerprint(it.toByteArray()) }
    }

    fun verify(
        context: Context,
        apkFile: File,
        expectedPackage: String = context.packageName,
        currentVersionCode: Long = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode,
        expectedDigestSha256: String? = null,
        requireExpectedDigest: Boolean = false,
    ): TrustResult {
        val fileSha256 = try {
            computeSha256(apkFile)
        } catch (e: Exception) {
            apkFile.delete()
            return TrustResult.Rejected("Не удалось вычислить SHA-256: ${e.message}")
        }

        val (pi, apkCerts) = getApkCertFingerprints(context, apkFile)
        if (pi == null) {
            apkFile.delete()
            return TrustResult.Rejected("Файл APK повреждён или не является пакетом Android")
        }

        val apkVersionCode = pi.longVersionCode

        val currentCerts = getInstalledCertFingerprints(context)
        val result = verifyMetadata(
            apkPackage = pi.packageName,
            expectedPackage = expectedPackage,
            apkVersionCode = apkVersionCode,
            currentVersionCode = currentVersionCode,
            apkCertFingerprints = apkCerts,
            currentCertFingerprints = currentCerts,
            fileDigestSha256 = fileSha256,
            expectedDigestSha256 = expectedDigestSha256,
            requireExpectedDigest = requireExpectedDigest,
        )

        if (result is TrustResult.Rejected) {
            apkFile.delete()
        }
        return result
    }
}
