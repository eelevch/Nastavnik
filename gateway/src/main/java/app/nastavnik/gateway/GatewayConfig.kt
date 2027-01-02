package app.nastavnik.gateway

/** Конфигурация шлюза из переменных окружения (без зашитых ключей и привязки к одному провайдеру). */
data class GatewayConfig(
    val host: String = "0.0.0.0",
    val port: Int = 8080,
    val dbPath: String = "gateway.db",
    val upstreamBaseUrl: String = "https://api.openai.com/v1",
    val upstreamApiKey: String = "",
    val visionModel: String = "qwen2.5-vl-72b-instruct",
    val textModel: String = "qwen2.5-32b-instruct",
    val freePhotoPerDay: Int = 5,
    val freeTextPerDay: Int = 30,
    val maxTokensCap: Int = 4096,
    val maxBodyBytes: Int = 8 * 1024 * 1024,
    val maxImages: Int = 4,
    val maxMessages: Int = 40,
    val maxPromptChars: Int = 60_000,
    val deviceRegPerIpHour: Int = 20,
    val maxConcurrentRequests: Int = 64,
    val trustedProxies: Set<String> = emptySet(),
) {
    companion object {
        fun fromEnv(env: Map<String, String> = System.getenv()): GatewayConfig {
            fun str(key: String, def: String) = env[key]?.trim()?.takeIf { it.isNotEmpty() } ?: def
            fun int(key: String, def: Int) = env[key]?.trim()?.toIntOrNull() ?: def
            val proxies = env["TRUSTED_PROXIES"]
                ?.split(',', ';', ' ')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toSet()
                .orEmpty()
            return GatewayConfig(
                host = str("HOST", "0.0.0.0"),
                port = int("PORT", 8080),
                dbPath = str("DB_PATH", "gateway.db"),
                upstreamBaseUrl = str("UPSTREAM_BASE_URL", "https://api.openai.com/v1").trimEnd('/'),
                upstreamApiKey = env["UPSTREAM_API_KEY"]?.trim().orEmpty(),
                visionModel = str("VISION_MODEL", "qwen2.5-vl-72b-instruct"),
                textModel = str("TEXT_MODEL", "qwen2.5-32b-instruct"),
                freePhotoPerDay = int("FREE_PHOTO_PER_DAY", 5).coerceAtLeast(0),
                freeTextPerDay = int("FREE_TEXT_PER_DAY", 30).coerceAtLeast(0),
                maxTokensCap = int("MAX_TOKENS_CAP", 4096).coerceIn(256, 32768),
                maxBodyBytes = int("MAX_BODY_BYTES", 8 * 1024 * 1024).coerceAtLeast(64 * 1024),
                maxImages = int("MAX_IMAGES", 4).coerceIn(1, 12),
                maxMessages = int("MAX_MESSAGES", 40).coerceIn(1, 200),
                maxPromptChars = int("MAX_PROMPT_CHARS", 60_000).coerceIn(1_000, 500_000),
                deviceRegPerIpHour = int("DEVICE_REG_PER_IP_HOUR", 20).coerceAtLeast(1),
                maxConcurrentRequests = int("MAX_CONCURRENT_REQUESTS", 64).coerceIn(4, 512),
                trustedProxies = proxies,
            )
        }
    }
}
