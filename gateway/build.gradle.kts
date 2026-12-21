// Лёгкий провайдеро-независимый ИИ-шлюз массовой редакции «Наставника»
// (анонимные токены устройств, дневные квоты, маршрутизация vision/text, потоковый SSE).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

kotlin {
    jvmToolchain(17)
}

application {
    mainClass.set("app.nastavnik.gateway.MainKt")
}

dependencies {
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.sqlite.jdbc)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
}
