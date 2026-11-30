plugins {
    alias(libs.plugins.tohoop.android.application)
}

val appVersionName = providers.gradleProperty("tohoop.versionName").get()

// Release signing (ADR-0014). CI sets these from secrets; local release builds stay unsigned.
val releaseKeystore = providers.environmentVariable("TOHOOP_KEYSTORE_FILE")

android {
    namespace = "io.github.tfar.tohoop.android"
    if (releaseKeystore.isPresent) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseKeystore.get())
                storePassword = providers.environmentVariable("TOHOOP_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("TOHOOP_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("TOHOOP_KEY_PASSWORD").get()
            }
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("release")
    }
    defaultConfig {
        // The application ID cannot change after the first release.
        applicationId = "io.github.tfar.tohoop"
        versionName = appVersionName
        // ADR-0006: versionCode = major * 10000 + minor * 100 + patch.
        versionCode =
            appVersionName.split('.').map(String::toInt).let { (major, minor, patch) ->
                major * 10_000 + minor * 100 + patch
            }
    }
}

dependencies {
    implementation(projects.composeApp)
    implementation(libs.compose.runtime)
    // Localized notification texts come from Compose resources.
    implementation(libs.compose.components.resources)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work.runtime)
    // Home-screen widgets (ADR-0030).
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.workmanager)
    // QR scanning for device linking (ADR-0015): CameraX preview, zxing decoding.
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
    implementation(libs.zxing.core)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
}
