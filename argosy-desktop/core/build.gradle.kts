plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)

    api(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.json)

    api(libs.koin.core)

    implementation(libs.sqlite.jdbc)

    implementation(libs.commons.compress)
    implementation(libs.xz)
    implementation(libs.zstd.jni)

    implementation(libs.slf4j.nop)

    testImplementation(kotlin("test"))
}
