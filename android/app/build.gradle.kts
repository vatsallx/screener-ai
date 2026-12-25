plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Private settings come from the repo's .env file, which is never committed,
// so the forwarding number, server address and app secret are not in the source code.
val env: Map<String, String> = rootProject.file("../.env").takeIf { it.exists() }
    ?.readLines()
    ?.filter { it.contains("=") && !it.startsWith("#") }
    ?.associate { it.substringBefore("=").trim() to it.substringAfter("=").trim() }
    .orEmpty()

android {
    namespace = "com.screenerai"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.screenerai"
        // Android 10 is the first version with the call screening role this app needs.
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"

        // Where the app reads screened calls from. During development the phone
        // reaches the laptop's server through the USB cable (adb reverse).
        buildConfigField("String", "SERVER_URL", "\"${env["SERVER_URL"] ?: "http://127.0.0.1:8787"}\"")
        buildConfigField("String", "APP_TOKEN", "\"${env["APP_TOKEN"].orEmpty()}\"")
        buildConfigField("String", "FORWARDING_NUMBER", "\"${env["BOLNA_PHONE_NUMBER"].orEmpty()}\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.12.4")
}
