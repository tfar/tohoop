plugins {
    alias(libs.plugins.tohoop.kmp.compose)
}

kotlin {
    android {
        // Compose Multiplatform resources need Android resource processing in this module.
        androidResources { enable = true }
    }
    sourceSets {
        commonMain.dependencies {
            api(projects.core.data)
            api(projects.feature.onboarding)
            implementation(projects.feature.lists)
            implementation(projects.feature.tasks)
            implementation(projects.feature.people)
            implementation(projects.feature.stats)
            implementation(projects.feature.settings)
            api(projects.core.ui)
            implementation(libs.androidx.navigation3.ui)
            // Bottom bar or rail by window size class (ADR-0037).
            implementation(libs.compose.material3.adaptive)
            implementation(libs.compose.material3.adaptive.navigation.suite)
            implementation(libs.androidx.lifecycle.viewmodel.navigation3)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
            implementation(libs.androidx.lifecycle.runtime.compose)
        }
        // Resource lookup tests run on the desktop JVM, where resources load from the classpath.
        getByName("desktopTest").dependencies {
            implementation(projects.core.testing)
            implementation(libs.compose.ui.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
            // The desktop resource lookup reads the system theme through Skiko, which needs
            // the native library of the host OS.
            implementation(compose.desktop.currentOs)
        }
    }
}

compose.resources {
    // The app entry modules (androidApp, desktopApp) read strings such as the window title.
    publicResClass = true
    packageOfResClass = "io.github.tfar.tohoop.resources"
}
