// Kök derleme dosyası. Sürümler birbiriyle uyumlu seçildi:
// Gradle 8.10.2 (workflow'da sabit) + AGP 8.7.3 + Kotlin 2.1.0 + JDK 17.
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.1.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.1.0" apply false
}
