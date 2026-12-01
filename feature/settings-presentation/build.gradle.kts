// ViewModels and UI state of the settings feature, without Compose. The Compose screens in
// :feature:settings and the macOS app (ADR-0033) both use them.
plugins {
    alias(libs.plugins.tohoop.kmp.library)
    alias(libs.plugins.tohoop.kmp.macos)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.data)
            api(libs.androidx.lifecycle.viewmodel)
            implementation(libs.koin.core.viewmodel)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
    }
}
