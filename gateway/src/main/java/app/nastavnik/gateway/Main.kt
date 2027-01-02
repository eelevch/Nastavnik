package app.nastavnik.gateway

fun main() {
    val cfg = GatewayConfig.fromEnv()
    val store = QuotaStore(cfg.dbPath)
    val server = GatewayServer(cfg, store)
    Runtime.getRuntime().addShutdownHook(
        Thread {
            runCatching { server.close() }
            runCatching { store.close() }
        },
    )
    server.start()
}
