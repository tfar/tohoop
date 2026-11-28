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
    }
}

compose.resources {
    // Feature modules use the shared icons and strings.
    publicResClass = true
    packageOfResClass = "io.github.tfar.tohoop.core.ui.resources"
}
