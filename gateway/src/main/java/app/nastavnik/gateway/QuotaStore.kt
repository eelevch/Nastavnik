package app.nastavnik.gateway

import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.Connection
import java.sql.DriverManager
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Base64

enum class QuotaKind { PHOTO, TEXT }

data class QuotaCheck(
    val allowed: Boolean,
    val used: Int,
    val limit: Int,
    val resetAtIso: String,
    val dayUtc: String = "",
)

/**
 * Хранилище анонимных токенов устройств и дневных квот на SQLite.
 * Сырые токены НЕ хранятся — в БД пишется только SHA-256.
 */
class QuotaStore(
    dbPath: String,
    private val clock: () -> Instant = { Instant.now() },
    private val maxIpBuckets: Int = DEFAULT_MAX_IP_BUCKETS,
) : AutoCloseable {
    private val conn: Connection = DriverManager.getConnection("jdbc:sqlite:$dbPath")
    private val rng = SecureRandom()
    private val ipHits = LinkedHashMap<String, MutableList<Long>>(256, 0.75f, true)
    private var regOpsSinceCleanup = 0
    private var lastUsagePruneDay: String = ""

    init {
        conn.createStatement().use { st ->
            st.execute("PRAGMA journal_mode=WAL")
            st.execute("PRAGMA busy_timeout=5000")
            st.execute(
                """
                CREATE TABLE IF NOT EXISTS devices (
                    token_sha256 TEXT PRIMARY KEY,
                    created_at INTEGER NOT NULL,
                    ip_hash TEXT NOT NULL
                )
                """.trimIndent(),
            )
            st.execute(
                """
                CREATE TABLE IF NOT EXISTS daily_usage (
                    token_sha256 TEXT NOT NULL,
                    day_utc TEXT NOT NULL,
                    photo_used INTEGER NOT NULL DEFAULT 0,
                    text_used INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (token_sha256, day_utc)
                )
                """.trimIndent(),
            )
        }
    }

    internal val trackedIpBucketCount: Int
        @Synchronized get() = ipHits.size

    private fun pruneIpHits(nowMs: Long) {
        val it = ipHits.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            entry.value.removeAll { nowMs - it > HOUR_MS }
            if (entry.value.isEmpty()) {
                it.remove()
            }
        }
        while (ipHits.size > maxIpBuckets) {
            val eldest = ipHits.entries.iterator()
            if (!eldest.hasNext()) break
            eldest.next()
            eldest.remove()
        }
    }

    private fun pruneOldDailyUsage(today: LocalDate) {
        val todayStr = today.toString()
        if (lastUsagePruneDay == todayStr) return
        lastUsagePruneDay = todayStr
        val cutoff = today.minusDays(USAGE_RETENTION_DAYS).toString()
        conn.prepareStatement("DELETE FROM daily_usage WHERE day_utc < ?").use { ps ->
            ps.setString(1, cutoff)
            ps.executeUpdate()
        }
    }

    /** Выдаёт новый 32-байтовый токен устройства с rate-limit по IP (null при превышении лимита регистраций). */
    @Synchronized
    fun registerDevice(ip: String, maxPerHour: Int): String? {
        val nowMs = clock().toEpochMilli()
        regOpsSinceCleanup++
        if (regOpsSinceCleanup >= CLEANUP_INTERVAL || ipHits.size > maxIpBuckets) {
            regOpsSinceCleanup = 0
            pruneIpHits(nowMs)
        }

        val ipHash = sha256Hex("ip:$ip")
        val hits = ipHits.getOrPut(ipHash) { mutableListOf() }
        hits.removeAll { nowMs - it > HOUR_MS }
        if (hits.size >= maxPerHour) return null
        hits += nowMs
        if (ipHits.size > maxIpBuckets) {
            pruneIpHits(nowMs)
        }

        val bytes = ByteArray(32)
        rng.nextBytes(bytes)
        val token = "nsk_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val hash = sha256Hex(token)

        conn.prepareStatement("INSERT INTO devices (token_sha256, created_at, ip_hash) VALUES (?, ?, ?)").use { ps ->
            ps.setString(1, hash)
            ps.setLong(2, nowMs)
            ps.setString(3, ipHash)
            ps.executeUpdate()
        }
        return token
    }

    @Synchronized
    fun isValidToken(rawToken: String): Boolean {
        if (rawToken.isBlank()) return false
        val hash = sha256Hex(rawToken)
        conn.prepareStatement("SELECT 1 FROM devices WHERE token_sha256 = ?").use { ps ->
            ps.setString(1, hash)
            ps.executeQuery().use { rs -> return rs.next() }
        }
    }

    /** Атомарно проверяет и списывает 1 единицу дневной квоты (photo или text) по UTC-дню. */
    @Synchronized
    fun consume(rawToken: String, kind: QuotaKind, limit: Int): QuotaCheck {
        val now = clock()
        val day = LocalDate.ofInstant(now, ZoneOffset.UTC)
        val dayStr = day.toString()
        pruneOldDailyUsage(day)
        val resetIso = day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toString()
        val hash = sha256Hex(rawToken)

        var photo = 0
        var text = 0
        var exists = false
        conn.prepareStatement("SELECT photo_used, text_used FROM daily_usage WHERE token_sha256 = ? AND day_utc = ?").use { ps ->
            ps.setString(1, hash)
            ps.setString(2, dayStr)
            ps.executeQuery().use { rs ->
                if (rs.next()) {
                    exists = true
                    photo = rs.getInt(1)
                    text = rs.getInt(2)
                }
            }
        }
        val current = if (kind == QuotaKind.PHOTO) photo else text
        if (current >= limit) {
            return QuotaCheck(allowed = false, used = current, limit = limit, resetAtIso = resetIso, dayUtc = dayStr)
        }
        val nextPhoto = if (kind == QuotaKind.PHOTO) photo + 1 else photo
        val nextText = if (kind == QuotaKind.TEXT) text + 1 else text
        if (!exists) {
            conn.prepareStatement("INSERT INTO daily_usage (token_sha256, day_utc, photo_used, text_used) VALUES (?, ?, ?, ?)").use { ps ->
                ps.setString(1, hash)
                ps.setString(2, dayStr)
                ps.setInt(3, nextPhoto)
                ps.setInt(4, nextText)
                ps.executeUpdate()
            }
        } else {
            conn.prepareStatement("UPDATE daily_usage SET photo_used = ?, text_used = ? WHERE token_sha256 = ? AND day_utc = ?").use { ps ->
                ps.setInt(1, nextPhoto)
                ps.setInt(2, nextText)
                ps.setString(3, hash)
                ps.setString(4, dayStr)
                ps.executeUpdate()
            }
        }
        return QuotaCheck(allowed = true, used = current + 1, limit = limit, resetAtIso = resetIso, dayUtc = dayStr)
    }

    /** Возвращает 1 единицу дневной квоты (например, если upstream ответил 5xx или оборвал соединение). */
    @Synchronized
    fun refund(rawToken: String, kind: QuotaKind, dayUtc: String? = null) {
        if (rawToken.isBlank()) return
        val dayStr = dayUtc?.takeIf { it.isNotBlank() } ?: LocalDate.ofInstant(clock(), ZoneOffset.UTC).toString()
        val hash = sha256Hex(rawToken)
        val col = if (kind == QuotaKind.PHOTO) "photo_used" else "text_used"
        conn.prepareStatement(
            "UPDATE daily_usage SET $col = CASE WHEN $col > 0 THEN $col - 1 ELSE 0 END WHERE token_sha256 = ? AND day_utc = ?",
        ).use { ps ->
            ps.setString(1, hash)
            ps.setString(2, dayStr)
            ps.executeUpdate()
        }
    }

    override fun close() {
        runCatching { conn.close() }
    }

    companion object {
        private const val HOUR_MS = 3_600_000L
        private const val CLEANUP_INTERVAL = 256
        private const val DEFAULT_MAX_IP_BUCKETS = 10_000
        private const val USAGE_RETENTION_DAYS = 14L

        fun sha256Hex(s: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(s.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }
}
