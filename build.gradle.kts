plugins {
    id("com.android.application") version "9.5.3" apply false
    // Kotlin itself is built in to AGP 9; only the Compose compiler plugin is applied separately.
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
