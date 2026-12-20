plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val run = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "com.superflix.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.superflix.app"
        // libtorrent4j 2.1.0-39 necesita Android 9 (API 28) o superior
        minSdk = 28
        targetSdk = 34
        versionCode = run
        versionName = "1.0.$run"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // La firma de siempre (la misma que superTV)
    signingConfigs {
        create("fija") {
            storeFile = file("firma.keystore")
            storePassword = "supertv2026"
            keyAlias = "supertv"
            keyPassword = "supertv2026"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("fija")
        }
        debug { signingConfig = signingConfigs.getByName("fija") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
        jniLibs { useLegacyPackaging = true }
    }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")

    val media3 = "1.5.0"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    // Descodificador FFmpeg (de Jellyfin, GPL-3.0): audio AC3/E-AC3/DTS/TrueHD que muchas TV Box no saben reproducir
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.5.0+1")
    // Reproductor de reserva: VLC (libVLC, LGPL-2.1) para lo que ExoPlayer no lee (AVI/Xvid, H.264 10 bits, VC-1, WMV, PGS…)
    implementation("org.videolan.android:libvlc-all:3.6.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-video:2.7.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Generador de códigos QR (ZXing, licencia Apache 2.0): calcula el QR en la propia TV Box, sin internet
    implementation("com.google.zxing:core:3.5.3")

    // Carga de imágenes (carátulas), la misma que usa superTV
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Motor torrent: libtorrent (C++) con su envoltorio Java libtorrent4j, licencia MIT
    val lt = "2.1.0-39"
    implementation("org.libtorrent4j:libtorrent4j:$lt")
    implementation("org.libtorrent4j:libtorrent4j-android-arm64:$lt")
    implementation("org.libtorrent4j:libtorrent4j-android-arm:$lt")
}
