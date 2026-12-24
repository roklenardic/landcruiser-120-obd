import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.lc120.diag"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // The Play package name. The Kotlin code keeps its dev.lc120.diag packages (namespace).
        applicationId = "si.indigo.automotive.lc120"
        minSdk = 31
        targetSdk = 36
        // Raise versionCode for every upload to Play.
        versionCode = 3
        versionName = "0.3"
    }

    // Upload key for Play (Play App Signing re-signs for devices). keystore.properties and the key stay
    // out of git; see PUBLISHING.md. Without them the release build is simply unsigned.
    val keyProps = Properties().apply {
        rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
    }
    signingConfigs {
        if (keyProps.isNotEmpty()) {
            create("upload") {
                storeFile = file(keyProps.getProperty("storeFile"))
                storePassword = keyProps.getProperty("storePassword")
                keyAlias = keyProps.getProperty("keyAlias")
                keyPassword = keyProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        getByName("debug") {
            // Installs next to the Play version (different signature) as "LC120 Diag (debug)".
            applicationIdSuffix = ".debug"
            resValue("string", "app_name", "LC120 Diag (debug)")
        }
        getByName("release") {
            isMinifyEnabled = false
            resValue("string", "app_name", "LC120 Diag")
            signingConfigs.findByName("upload")?.let { signingConfig = it }
        }
    }

    // Trouble-code descriptions from the local, git-ignored reference folder (see FINDINGS.md); optional.
    sourceSets {
        getByName("main") {
            assets.srcDir("../reference/assets")
        }
    }

    buildFeatures {
        compose = true
        resValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.car.app:app:1.7.0")

    testImplementation("junit:junit:4.13.2")
}
