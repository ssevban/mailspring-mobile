import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

// Firebase is configured by android/app/google-services.json, which is not in the repository.
// Without it the app builds and runs with push notifications turned off.
val hasGoogleServices = file("google-services.json").exists()
if (hasGoogleServices) {
    apply(plugin = "com.google.gms.google-services")
}

// Build-time settings from .env in the repository root (see .env.example). Every value here
// ends up inside the APK, so it must not hold anything secret to you.
val env: Map<String, String> = rootProject.file("../.env").let { file ->
    if (!file.exists()) return@let emptyMap()
    file.readLines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains("=") }
        .associate { line -> line.substringBefore("=").trim() to line.substringAfter("=").trim() }
}
fun envString(key: String) = "\"" + (env[key] ?: "").replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val keystoreProperties = Properties().apply {
    val file = rootProject.file("../keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "com.ssevban.mailspringmobile"
    // flutter_local_notifications needs 37.
    compileSdk = 37
    ndkVersion = flutter.ndkVersion

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Required by flutter_local_notifications.
        isCoreLibraryDesugaringEnabled = true
    }

    defaultConfig {
        applicationId = "com.ssevban.mailspringmobile"
        minSdk = 26
        targetSdk = 35
        versionCode = flutter.versionCode
        versionName = flutter.versionName

        buildConfigField("String", "MAILSPRING_SERVER_URL", envString("MAILSPRING_SERVER_URL"))
        buildConfigField("String", "GMAIL_CLIENT_ID", envString("GMAIL_CLIENT_ID"))
        buildConfigField("String", "GMAIL_CLIENT_SECRET", envString("GMAIL_CLIENT_SECRET"))
        buildConfigField("boolean", "PUSH_CONFIGURED", hasGoogleServices.toString())
    }

    signingConfigs {
        if (keystoreProperties.containsKey("storeFile")) {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Without keystore.properties the debug key signs it, so test builds still install.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")
}

flutter {
    source = "../.."
}
