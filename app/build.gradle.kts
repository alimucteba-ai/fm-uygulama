import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Depo sahibi: -PGH_SAHIP=... veya ortam değişkeni GH_SAHIP (Actions: github.repository_owner).
val ghSahip: String = (project.findProperty("GH_SAHIP") as String?)?.takeIf { it.isNotBlank() }
    ?: System.getenv("GH_SAHIP")?.takeIf { it.isNotBlank() }
    ?: "BELIRSIZ"

// Sürüm: BUILD_NUMBER (Actions: github.run_number), yoksa 1.
val derlemeNo: Int = System.getenv("BUILD_NUMBER")?.toIntOrNull() ?: 1

// Geçici şifre biberi (TASARIM §3.2): yalnızca ortam değişkeni FM_BIBER'den (GitHub secret); kaynak kodda bulunmaz.
// Debug / birim test derlemesinde boş kalabilir; release derlemesi biber olmadan durur.
val fmBiber: String = System.getenv("FM_BIBER")?.trim() ?: ""
if (fmBiber.any { it == '"' || it == '\\' || it == '$' || it.isWhitespace() }) {
    throw GradleException("FM_BIBER geçersiz karakter içeriyor (Base64 metni olmalı).")
}

// Release imzası yalnızca ortam değişkenlerinden okunur; gizli bilgi kaynak koda yazılmaz.
val imzaDegiskenleri = listOf("KEYSTORE_FILE", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")
val imzaEksik: List<String> = imzaDegiskenleri.filter { System.getenv(it).isNullOrBlank() }
val releaseEksik: List<String> = imzaEksik + (if (fmBiber.isEmpty()) listOf("FM_BIBER") else emptyList())

android {
    namespace = "tr.fmmesai.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "tr.fmmesai.app"
        minSdk = 26
        targetSdk = 35
        versionCode = derlemeNo
        versionName = "1.0.$derlemeNo"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "GH_SAHIP", "\"$ghSahip\"")
        buildConfigField("String", "FM_BIBER", "\"$fmBiber\"")
    }

    signingConfigs {
        if (imzaEksik.isEmpty()) {
            create("release") {
                storeFile = file(System.getenv("KEYSTORE_FILE"))
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            if (imzaEksik.isEmpty()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        // Lint uyarıları derlemeyi durdurmasın (yalnızca Actions'ta derleniyor).
        checkReleaseBuilds = false
        abortOnError = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// İmza bilgisi yoksa release derlemesi anlaşılır bir hatayla durur (debug ve birim testleri etkilenmez).
tasks.configureEach {
    if (name == "preReleaseBuild") {
        val eksik = releaseEksik
        doFirst {
            if (eksik.isNotEmpty()) {
                throw GradleException(
                    "Release derlemesi için ortam değişkenleri eksik: ${eksik.joinToString(", ")}. " +
                        "GitHub Actions'ta KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD, FM_BIBER secret'larını tanımlayın."
                )
            }
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Davet kare kodu: üretme ve okuma (TASARIM §12.3)
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    testImplementation("junit:junit:4.13.2")

    // Ekran yerleşim testleri (emülatör; .github/workflows/arayuz-test.yml)
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
