plugins {
    alias(libs.plugins.tohoop.desktop.application)
}

dependencies {
    implementation(projects.composeApp)
    implementation(compose.desktop.currentOs)
    implementation(libs.compose.runtime)
    implementation(libs.compose.components.resources)
    implementation(libs.koin.core)
    // Dispatchers.Main for desktop: ViewModels run their coroutines on it.
    implementation(libs.kotlinx.coroutines.swing)
}

compose.desktop {
    application {
        mainClass = "io.github.tfar.tohoop.desktop.MainKt"
        // The updater compares this version with the latest release (ADR-0014).
        jvmArgs += "-Dtohoop.version=${providers.gradleProperty("tohoop.versionName").get()}"
    }
}
