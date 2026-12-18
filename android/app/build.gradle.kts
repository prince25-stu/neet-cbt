plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// The app's signing key lives in the repository (signing/bephaedra.jks) on purpose: every build — here, in a
// cloud session or on GitHub — is signed the same way, so a new APK always installs over the old one.
// The repository is public, so anyone could sign an APK with it: only install Be Phaedra APKs from this
// repository's Releases page.
android {
    namespace = "io.github.prince25stu.bephaedra"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.prince25stu.bephaedra"
        minSdk = 24
        targetSdk = 35
        // minutes since 2026-01-01: every build (here or on GitHub) is newer than the one before,
        // so it always installs over it
        val minutes = ((System.currentTimeMillis() / 1000 - 1767225600L) / 60).toInt()
        versionCode = minutes
        versionName = "1.1." + minutes
        // the image check's runtime is native: phones only (keeps the APK smaller)
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        create("release") {
            storeFile = rootProject.file("signing/bephaedra.jks")
            storePassword = "bephaedra-public"
            keyAlias = "bephaedra"
            keyPassword = "bephaedra-public"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")
}
