plugins {
    alias(libs.plugins.tohoop.kmp.library)
    alias(libs.plugins.tohoop.kmp.macos)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.sync)
            api(libs.ktor.client.core)
            implementation(libs.xmlutil.core)
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(libs.ktor.client.mock)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
