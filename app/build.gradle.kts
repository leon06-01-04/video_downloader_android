plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Version der yt-dlp-Bibliothek für Android (Maven Central)
val youtubedlAndroid = "0.18.1"

android {
    namespace = "de.ytdl.downloader"
    compileSdk = 35

    defaultConfig {
        applicationId = "de.ytdl.downloader"
        minSdk = 29 // Android 10+ (Downloads werden per MediaStore gespeichert)
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        // Nur 64-Bit-ARM (praktisch alle Handys seit ~2018) -> kleinere APK.
        // Für ältere 32-Bit-Handys "armeabi-v7a", für den Emulator "x86_64" ergänzen
        // (und dieselben ABIs in .github/workflows/build-apk.yml bei ABIS eintragen).
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        jniLibs {
            // Pflicht: Python/ffmpeg/qjs müssen als echte Dateien im Installationsordner liegen,
            // sonst kann yt-dlp sie nicht starten.
            useLegacyPackaging = true
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")

    implementation("io.github.junkfood02.youtubedl-android:library:$youtubedlAndroid")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$youtubedlAndroid")
}
