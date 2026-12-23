package app.nastavnik.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncCryptoTest {

    @Test
    fun roundtripEncryptionAndDecryption() {
        val original = "Тестовые данные конспекта по высшей математике: $\\int x dx = \\frac{x^2}{2} + C$".encodeToByteArray()
        val passphrase = "правильная-секретная-фраза-студента"

        val encrypted = SyncCrypto.encrypt(original, passphrase)
        assertTrue(SyncCrypto.isEncrypted(encrypted))
        assertFalse(original.contentEquals(encrypted))

        val decrypted = SyncCrypto.decrypt(encrypted, passphrase)
        assertArrayEquals(original, decrypted)
        assertEquals(original.decodeToString(), decrypted.decodeToString())
    }

    @Test
    fun wrongPassphraseThrowsException() {
        val original = "Секретные записи".encodeToByteArray()
        val encrypted = SyncCrypto.encrypt(original, "верный-пароль")

        val e = assertThrows(BadPassphraseException::class.java) {
            SyncCrypto.decrypt(encrypted, "неверный-пароль")
        }
        assertTrue(e.message!!.contains("Не удалось расшифровать"))
    }

    @Test
    fun tamperedCiphertextThrowsException() {
        val original = "Важные данные".encodeToByteArray()
        val encrypted = SyncCrypto.encrypt(original, "пароль")
        val jsonStr = encrypted.decodeToString()

        // Подменяем один символ в зашифрованном Base64
        val tamperedJson = jsonStr.replace(Regex("\"ciphertext\":\"([^\"]+)"), "\"ciphertext\":\"AAAA$1")
        val tamperedBytes = tamperedJson.encodeToByteArray()

        assertThrows(BadPassphraseException::class.java) {
            SyncCrypto.decrypt(tamperedBytes, "пароль")
        }
    }

    @Test
    fun unencryptedLegacyDataPassesThroughTransparently() {
        val plaintext = "Обычные незашифрованные данные от старой версии".encodeToByteArray()
        assertFalse(SyncCrypto.isEncrypted(plaintext))

        val result = SyncCrypto.decrypt(plaintext, "любой-пароль")
        assertArrayEquals(plaintext, result)
    }

    @Test
    fun emptyPassphraseOnEncryptedDataThrowsException() {
        val original = "Конспект".encodeToByteArray()
        val encrypted = SyncCrypto.encrypt(original, "пароль")

        val e = assertThrows(BadPassphraseException::class.java) {
            SyncCrypto.decrypt(encrypted, "")
        }
        assertTrue(e.message!!.contains("требуется парольная фраза"))
    }

    @Test
    fun legacyV1EnvelopeRemainsFullyDecryptable() {
        SyncCrypto.clearCachesForTest()
        val original = "Конспект из версии 2.3.0 (v1)".encodeToByteArray()
        val passphrase = "legacy-passphrase-230"
        val legacyEncrypted = SyncCrypto.encryptV1ForTest(original, passphrase)

        assertTrue(SyncCrypto.isEncrypted(legacyEncrypted))
        assertTrue(legacyEncrypted.decodeToString().contains("\"v\":1"))
        val decrypted = SyncCrypto.decrypt(legacyEncrypted, passphrase)
        assertArrayEquals(original, decrypted)

        assertThrows(BadPassphraseException::class.java) {
            SyncCrypto.decrypt(legacyEncrypted, "wrong-legacy")
        }
    }

    @Test
    fun envelopeV2SessionSharesKidAndUnwrapsOnceForManyBlobs() {
        SyncCrypto.clearCachesForTest()
        val passphrase = "batch-session-passphrase"
        val session = SyncCrypto.newSession(passphrase)!!

        val blobs = (0 until 32).map { i -> "Страница #$i: содержимое штрихов".encodeToByteArray() }
        val encryptedBlobs = blobs.map { session.encrypt(it) }

        assertTrue(encryptedBlobs.all { SyncCrypto.isEncrypted(it) })
        assertTrue(encryptedBlobs.all { it.decodeToString().contains("\"v\":2") })
        assertTrue(encryptedBlobs.all { it.decodeToString().contains("\"kid\":\"${session.kid}\"") })

        // Очищаем кеш, имитируя приём на втором устройстве: PBKDF2 выполнится ровно один раз.
        SyncCrypto.clearCachesForTest()
        val decrypted = encryptedBlobs.map { SyncCrypto.decrypt(it, passphrase) }
        for (i in blobs.indices) {
            assertArrayEquals(blobs[i], decrypted[i])
        }

        // Проверка отклонения подменённого kid
        val spoofed = encryptedBlobs[0].decodeToString()
            .replace("\"kid\":\"${session.kid}\"", "\"kid\":\"0000000000000000\"")
            .encodeToByteArray()
        assertThrows(BadPassphraseException::class.java) {
            SyncCrypto.decrypt(spoofed, passphrase)
        }
    }

    @Test
    fun isEncryptedRejectsPlainJsonAndDetectsBothV1AndV2() {
        assertFalse(SyncCrypto.isEncrypted("""{"v":2,"title":"Просто JSON"}""".toByteArray()))
        assertFalse(SyncCrypto.isEncrypted("""{"v":1,"salt":"x"}""".toByteArray()))
        val v1 = SyncCrypto.encryptV1ForTest("a".toByteArray(), "p")
        val v2 = SyncCrypto.encrypt("b".toByteArray(), "p")
        assertTrue(SyncCrypto.isEncrypted(v1))
        assertTrue(SyncCrypto.isEncrypted(v2))
    }
}
