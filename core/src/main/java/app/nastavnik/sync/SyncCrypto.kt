package app.nastavnik.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class EncryptedEnvelope(
    val v: Int = 1,
    val salt: String,
    val nonce: String,
    val kid: String = "",
    val wrapNonce: String = "",
    val wrappedKey: String = "",
    val ciphertext: String,
)

class BadPassphraseException(message: String = "Неверная парольная фраза или повреждённые данные") : SecurityException(message)

/**
 * E2E-шифрование данных синхронизации (AES-256-GCM + PBKDF2WithHmacSHA256, 210 000 итераций).
 *
 * Формат `v = 2` использует Envelope Encryption: для сессии синхронизации генерируется случайный
 * 256-битный ключ данных (DEK) и оборачивается один раз ключом KEK, полученным через PBKDF2.
 * Каждый файл шифруется своим случайным 96-битным nonce на ключе DEK (~40–50× быстрее пакетной
 * синхронизации), а получатель кеширует развёрнутый DEK по `kid` в памяти.
 * Поддерживается полная обратная совместимость расшифровки со старым форматом `v = 1`.
 */
object SyncCrypto {
    private const val ITERATIONS = 210_000
    private const val KEY_LEN = 256
    private const val KEY_BYTES = KEY_LEN / 8
    private const val SALT_LEN = 16
    private const val NONCE_LEN = 12
    private const val TAG_LEN_BITS = 128
    private const val TAG_BYTES = TAG_LEN_BITS / 8
    private const val MAX_DEK_CACHE = 64
    private const val MAX_SESSION_CACHE = 8
    private val KEK_AAD = "nastavnik-kek-v2".toByteArray(Charsets.UTF_8)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val random = SecureRandom()

    private val dekCacheLock = Any()
    private val dekCache = object : LinkedHashMap<String, SecretKeySpec>(MAX_DEK_CACHE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SecretKeySpec>?): Boolean =
            size > MAX_DEK_CACHE
    }

    private val sessionCacheLock = Any()
    private val sessionCache = object : LinkedHashMap<String, EncryptionSession>(MAX_SESSION_CACHE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, EncryptionSession>?): Boolean =
            size > MAX_SESSION_CACHE
    }

    /** Сессия конвертного шифрования `v = 2`: KEK вычисляется через PBKDF2 ровно один раз. */
    class EncryptionSession internal constructor(
        internal val kid: String,
        private val saltB64: String,
        private val wrapNonceB64: String,
        private val wrappedKeyB64: String,
        private val dek: SecretKeySpec,
    ) {
        private val blobAad = "nastavnik-v2:$kid".toByteArray(Charsets.UTF_8)

        fun encrypt(plaintext: ByteArray): ByteArray {
            val nonce = ByteArray(NONCE_LEN).also { random.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, dek, GCMParameterSpec(TAG_LEN_BITS, nonce))
            cipher.updateAAD(blobAad)
            val ciphertext = cipher.doFinal(plaintext)

            val envelope = EncryptedEnvelope(
                v = 2,
                salt = saltB64,
                nonce = Base64.getEncoder().encodeToString(nonce),
                kid = kid,
                wrapNonce = wrapNonceB64,
                wrappedKey = wrappedKeyB64,
                ciphertext = Base64.getEncoder().encodeToString(ciphertext),
            )
            return json.encodeToString(EncryptedEnvelope.serializer(), envelope).encodeToByteArray()
        }
    }

    fun isEncrypted(bytes: ByteArray): Boolean {
        if (bytes.size < 24) return false
        val head = String(bytes, 0, minOf(bytes.size, 384), Charsets.UTF_8).trimStart()
        if (!head.startsWith("{")) return false
        val hasVersion = head.contains("\"v\":1") || head.contains("\"v\": 1") ||
            head.contains("\"v\":2") || head.contains("\"v\": 2")
        return hasVersion &&
            head.contains("\"salt\"") &&
            head.contains("\"nonce\"") &&
            (head.contains("\"ciphertext\"") || head.contains("\"wrappedKey\""))
    }

    /** Создаёт новую сессию `v = 2` (1 вызов PBKDF2) или `null`, если парольная фраза пуста. */
    fun newSession(passphrase: String): EncryptionSession? {
        if (passphrase.isBlank()) return null
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        val wrapNonce = ByteArray(NONCE_LEN).also { random.nextBytes(it) }
        val dekBytes = ByteArray(KEY_BYTES).also { random.nextBytes(it) }

        val kek = deriveKey(passphrase, salt)
        val wrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
        wrapCipher.init(Cipher.ENCRYPT_MODE, kek, GCMParameterSpec(TAG_LEN_BITS, wrapNonce))
        wrapCipher.updateAAD(KEK_AAD)
        val wrappedDek = wrapCipher.doFinal(dekBytes)

        val kid = computeKid(salt, wrapNonce, wrappedDek)
        val dek = SecretKeySpec(dekBytes, "AES")
        val passDigest = passphraseDigest(passphrase)
        synchronized(dekCacheLock) {
            dekCache["$passDigest:$kid"] = dek
        }

        val enc = Base64.getEncoder()
        return EncryptionSession(
            kid = kid,
            saltB64 = enc.encodeToString(salt),
            wrapNonceB64 = enc.encodeToString(wrapNonce),
            wrappedKeyB64 = enc.encodeToString(wrappedDek),
            dek = dek,
        )
    }

    fun encrypt(plaintext: ByteArray, passphrase: String): ByteArray {
        if (passphrase.isBlank()) return plaintext
        val passDigest = passphraseDigest(passphrase)
        val cached = synchronized(sessionCacheLock) { sessionCache[passDigest] }
        val session = cached ?: newSession(passphrase)!!.also { created ->
            synchronized(sessionCacheLock) { sessionCache[passDigest] = created }
        }
        return session.encrypt(plaintext)
    }

    /** Оставлено для тестов обратной совместимости `v = 1`. */
    internal fun encryptV1ForTest(plaintext: ByteArray, passphrase: String): ByteArray {
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        val nonce = ByteArray(NONCE_LEN).also { random.nextBytes(it) }
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_LEN_BITS, nonce))
        val ciphertext = cipher.doFinal(plaintext)
        val envelope = EncryptedEnvelope(
            v = 1,
            salt = Base64.getEncoder().encodeToString(salt),
            nonce = Base64.getEncoder().encodeToString(nonce),
            ciphertext = Base64.getEncoder().encodeToString(ciphertext),
        )
        return json.encodeToString(EncryptedEnvelope.serializer(), envelope).encodeToByteArray()
    }

    internal fun clearCachesForTest() {
        synchronized(dekCacheLock) { dekCache.clear() }
        synchronized(sessionCacheLock) { sessionCache.clear() }
    }

    fun decrypt(data: ByteArray, passphrase: String): ByteArray {
        if (!isEncrypted(data)) return data
        if (passphrase.isBlank()) throw BadPassphraseException("Для расшифровки данных требуется парольная фраза")

        val envelope = try {
            json.decodeFromString(EncryptedEnvelope.serializer(), data.decodeToString())
        } catch (e: Exception) {
            throw BadPassphraseException("Повреждённый конверт шифрования: ${e.message}")
        }

        return when (envelope.v) {
            2 -> decryptV2(envelope, passphrase)
            1 -> decryptV1(envelope, passphrase)
            else -> throw BadPassphraseException("Неподдерживаемая версия конверта шифрования: v=${envelope.v}")
        }
    }

    private fun decryptV2(envelope: EncryptedEnvelope, passphrase: String): ByteArray {
        val dec = Base64.getDecoder()
        val salt: ByteArray
        val nonce: ByteArray
        val wrapNonce: ByteArray
        val wrappedKey: ByteArray
        val ciphertext: ByteArray
        try {
            salt = dec.decode(envelope.salt)
            nonce = dec.decode(envelope.nonce)
            wrapNonce = dec.decode(envelope.wrapNonce)
            wrappedKey = dec.decode(envelope.wrappedKey)
            ciphertext = dec.decode(envelope.ciphertext)
        } catch (e: IllegalArgumentException) {
            throw BadPassphraseException("Повреждённый Base64 в конверте шифрования: ${e.message}")
        }

        if (salt.isEmpty() || nonce.size != NONCE_LEN || wrapNonce.size != NONCE_LEN ||
            wrappedKey.size != KEY_BYTES + TAG_BYTES || envelope.kid.isBlank()
        ) {
            throw BadPassphraseException("Некорректные параметры конверта шифрования v2")
        }

        val expectedKid = computeKid(salt, wrapNonce, wrappedKey)
        if (expectedKid != envelope.kid) {
            throw BadPassphraseException("Не удалось расшифровать: несовпадение идентификатора ключа (kid)")
        }

        val cacheKey = "${passphraseDigest(passphrase)}:${envelope.kid}"
        val dek = synchronized(dekCacheLock) { dekCache[cacheKey] } ?: run {
            val kek = deriveKey(passphrase, salt)
            val unwrapped = try {
                val unwrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
                unwrapCipher.init(Cipher.DECRYPT_MODE, kek, GCMParameterSpec(TAG_LEN_BITS, wrapNonce))
                unwrapCipher.updateAAD(KEK_AAD)
                unwrapCipher.doFinal(wrappedKey)
            } catch (e: Exception) {
                throw BadPassphraseException("Не удалось расшифровать: неверная парольная фраза или ошибка аутентификационного тега")
            }
            if (unwrapped.size != KEY_BYTES) {
                throw BadPassphraseException("Не удалось расшифровать: некорректная длина ключа данных")
            }
            SecretKeySpec(unwrapped, "AES").also { key ->
                synchronized(dekCacheLock) { dekCache[cacheKey] = key }
            }
        }

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        return try {
            cipher.init(Cipher.DECRYPT_MODE, dek, GCMParameterSpec(TAG_LEN_BITS, nonce))
            cipher.updateAAD("nastavnik-v2:${envelope.kid}".toByteArray(Charsets.UTF_8))
            cipher.doFinal(ciphertext)
        } catch (e: Exception) {
            throw BadPassphraseException("Не удалось расшифровать: неверная парольная фраза или ошибка аутентификационного тега")
        }
    }

    private fun decryptV1(envelope: EncryptedEnvelope, passphrase: String): ByteArray {
        val (salt, nonce, ciphertext) = try {
            Triple(
                Base64.getDecoder().decode(envelope.salt),
                Base64.getDecoder().decode(envelope.nonce),
                Base64.getDecoder().decode(envelope.ciphertext),
            )
        } catch (e: IllegalArgumentException) {
            throw BadPassphraseException("Повреждённый Base64 в конверте шифрования: ${e.message}")
        }
        if (salt.isEmpty() || nonce.size != NONCE_LEN) {
            throw BadPassphraseException("Некорректные параметры соли или nonce в конверте шифрования")
        }

        val cacheKey = "${passphraseDigest(passphrase)}:v1:${envelope.salt}"
        val cachedKey = synchronized(dekCacheLock) { dekCache[cacheKey] }
        val key = cachedKey ?: deriveKey(passphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        return try {
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LEN_BITS, nonce))
            cipher.doFinal(ciphertext).also {
                if (cachedKey == null) {
                    synchronized(dekCacheLock) { dekCache[cacheKey] = key }
                }
            }
        } catch (e: Exception) {
            throw BadPassphraseException("Не удалось расшифровать: неверная парольная фраза или ошибка аутентификационного тега")
        }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val keySpec = PBEKeySpec(passphrase.toCharArray(), salt, ITERATIONS, KEY_LEN)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            SecretKeySpec(factory.generateSecret(keySpec).encoded, "AES")
        } finally {
            keySpec.clearPassword()
        }
    }

    private fun computeKid(salt: ByteArray, wrapNonce: ByteArray, wrappedDek: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        md.update(wrapNonce)
        md.update(wrappedDek)
        return md.digest().joinToString("") { "%02x".format(it) }.take(16)
    }

    private fun passphraseDigest(passphrase: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(passphrase.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}
