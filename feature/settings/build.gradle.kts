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
            implementation(projects.core.data)
            implementation(projects.core.ui)
            implementation(libs.androidx.lifecycle.viewmodel.compose)
            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.koin.compose.viewmodel)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
    }
}

compose.resources {
    packageOfResClass = "io.github.tfar.tohoop.feature.settings.resources"
}
