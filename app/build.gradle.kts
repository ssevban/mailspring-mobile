import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Firebase is configured by app/google-services.json, which is not in the repository.
// Without it the app builds and runs with push notifications turned off.
val hasGoogleServices = file("google-services.json").exists()
if (hasGoogleServices) {
    apply(plugin = "com.google.gms.google-services")
}

// Build-time settings from .env (see .env.example). Every value here ends up inside the
// APK, so it must not hold anything secret to you.
val env: Map<String, String> = rootProject.file(".env").let { file ->
    if (!file.exists()) return@let emptyMap()
    file.readLines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains("=") }
        .associate { line -> line.substringBefore("=").trim() to line.substringAfter("=").trim() }
}
fun envString(key: String) = "\"" + (env[key] ?: "").replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "com.ssevban.mailspringmobile"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ssevban.mailspringmobile"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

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
            // JavaMail resolves its providers reflectively; shrinking would strip them.
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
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
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += setOf("META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/DEPENDENCIES", "META-INF/*.md")
        }
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.browser:browser:1.8.0")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.sun.mail:android-mail:1.6.8")
    implementation("com.sun.mail:android-activation:1.6.8")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("com.icegreen:greenmail:1.6.15") {
        // android-mail already provides javax.mail.
        exclude(group = "com.sun.mail", module = "jakarta.mail")
    }
}

tasks.withType<Test>().configureEach {
    // EndToEndTest runs against a Mailspring-API checkout when this is set, and is skipped otherwise.
    System.getenv("MAILSPRING_API_DIR")?.let { environment("MAILSPRING_API_DIR", it) }
}
