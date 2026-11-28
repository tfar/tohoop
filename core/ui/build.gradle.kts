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
            api(projects.core.model)
        }
        // QR encoding with zxing (ADR-0007). zxing runs on the JVM, so both targets share it.
        androidMain.dependencies {
            implementation(libs.zxing.core)
        }
        getByName("desktopMain").dependencies {
            implementation(libs.zxing.core)
        }
        getByName("desktopTest").dependencies {
            // Renders the QR code with Skia in tests, so it needs the native library of the host OS.
            implementation(compose.desktop.currentOs)
        }
    }
}

compose.resources {
    // Feature modules use the shared icons and strings.
    publicResClass = true
    packageOfResClass = "io.github.tfar.tohoop.core.ui.resources"
}
