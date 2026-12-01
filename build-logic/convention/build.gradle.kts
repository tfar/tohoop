plugins {
    `kotlin-dsl`
}

group = "io.github.tfar.tohoop.buildlogic"

dependencies {
    compileOnly(libs.gradlePlugin.kotlin)
    compileOnly(libs.gradlePlugin.compose.compiler)
    compileOnly(libs.gradlePlugin.compose)
    compileOnly(libs.gradlePlugin.android)
    compileOnly(libs.gradlePlugin.detekt)
    compileOnly(libs.gradlePlugin.ktlint)
    // Unit tests of generator logic (ADR-0033: String Catalog). The root check task runs them.
    testImplementation(libs.kotlin.test.junit)
}

gradlePlugin {
    plugins {
        register("quality") {
            id = "tohoop.quality"
            implementationClass = "QualityConventionPlugin"
        }
        register("kmpLibrary") {
            id = "tohoop.kmp.library"
            implementationClass = "KmpLibraryConventionPlugin"
        }
        register("kmpMacos") {
            id = "tohoop.kmp.macos"
            implementationClass = "KmpMacosConventionPlugin"
        }
        register("appleFramework") {
            id = "tohoop.apple.framework"
            implementationClass = "AppleFrameworkConventionPlugin"
        }
        register("kmpCompose") {
            id = "tohoop.kmp.compose"
            implementationClass = "KmpComposeConventionPlugin"
        }
        register("androidApplication") {
            id = "tohoop.android.application"
            implementationClass = "AndroidApplicationConventionPlugin"
        }
        register("security") {
            id = "tohoop.security"
            implementationClass = "SecurityConventionPlugin"
        }
        register("licenses") {
            id = "tohoop.licenses"
            implementationClass = "LicensesConventionPlugin"
        }
        register("desktopApplication") {
            id = "tohoop.desktop.application"
            implementationClass = "DesktopApplicationConventionPlugin"
        }
    }
}
