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
            api(projects.feature.listsPresentation)
            implementation(projects.core.data)
            implementation(projects.core.ui)
            implementation(libs.androidx.lifecycle.viewmodel.compose)
            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.koin.compose.viewmodel)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
        }
        // Resource lookup tests run on the desktop JVM. The lookup reads the system theme
        // through Skiko, which needs the native library of the host OS.
        getByName("desktopTest").dependencies {
            implementation(compose.desktop.currentOs)
        }
    }
}

compose.resources {
    packageOfResClass = "io.github.tfar.tohoop.feature.lists.resources"
}
