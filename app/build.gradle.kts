plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.perpetux.explorator"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.perpetux.explorator"
        minSdk = 26
        targetSdk = 35
        versionCode = (findProperty("numeroBuild") as String?)?.toIntOrNull() ?: 1
        versionName = findProperty("versione") as String
        // Build di un ramo prova/...: si aggiorna anche dalla pre-release "prova".
        buildConfigField("boolean", "DI_PROVA", (findProperty("diProva") == "true").toString())
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "regole.pro")
        }
        // Come quella vera, ma con un Telegram finto: serve a provare i canali senza un account.
        create("prova") {
            initWith(getByName("release"))
            applicationIdSuffix = ".prova"
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    sourceSets {
        for (x in listOf("debug", "release")) getByName(x).java.srcDir("src/vera/java")
    }
    // TDLib pesa 16 MB per ogni tipo di processore: un APK per ciascuno.
    splits { abi { isEnable = true; reset(); include("arm64-v8a", "x86_64"); isUniversalApk = false } }
    // Python è un programma: deve stare su disco, non dentro l'APK.
    packaging { jniLibs { useLegacyPackaging = true; keepDebugSymbols += "**/libpython.zip.so" } }
    // La chiave di Telegram e LAME si aggiungono durante la build (.github/scripts).
    if (file("src/main/cpp/chiave.c").exists() || file("src/main/cpp/lame").exists()) externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt") } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")
    // Python, QuickJS e yt-dlp per scaricare da link (GPL-3.0). Il resto della libreria non serve.
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1@aar")
    implementation("io.github.junkfood02.youtubedl-android:common:0.18.1")
    testImplementation("org.json:json:20240303")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
