import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Version: the release workflow passes VERSION_CODE and VERSION_NAME (from the tag, e.g. v1.2.0).
// Built by hand in Android Studio it falls back to version.properties.
val versionProps = Properties().apply {
    val f = rootProject.file("version.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val vCode = (System.getenv("VERSION_CODE") ?: versionProps.getProperty("versionCode", "1")).toInt()
val vName = System.getenv("VERSION_NAME") ?: versionProps.getProperty("versionName", "1.0.0")

// Signing: every release must be signed with the SAME key, or Android refuses to install it over the old one.
// The key is read from CI secrets when they exist, otherwise from keystore/release.jks + keystore/keystore.properties.
val ksProps = Properties().apply {
    val f = rootProject.file("keystore/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val ksFile = System.getenv("SIGNING_KEYSTORE_PATH") ?: ksProps.getProperty("storeFile")?.let { rootProject.file("keystore/$it").path }

android {
    namespace = "com.utcut.memoevolution"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.utcut.memoevolution"
        minSdk = 26
        targetSdk = 35
        versionCode = vCode
        versionName = vName
    }

    signingConfigs {
        create("release") {
            if (ksFile != null && file(ksFile).exists()) {
                storeFile = file(ksFile)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD") ?: ksProps.getProperty("storePassword")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS") ?: ksProps.getProperty("keyAlias")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD") ?: ksProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
}
