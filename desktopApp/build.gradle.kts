import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.tohoop.desktop.application)
}

val appVersionName = providers.gradleProperty("tohoop.versionName").get()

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
        jvmArgs += "-Dtohoop.version=$appVersionName"

        // DMG and MSI for the releases repository (ADR-0014). Both are unsigned.
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi)
            packageName = "Tohoop"
            packageVersion = appVersionName
            description = "Shared household tasks and shopping lists"
            vendor = "Tohoop"
            // From ./gradlew :desktopApp:suggestRuntimeModules.
            modules(
                "java.compiler",
                "java.instrument",
                "java.management",
                "java.net.http",
                "java.sql",
                "jdk.security.auth",
                "jdk.unsupported",
            )
            macOS {
                bundleID = "io.github.tfar.tohoop"
                iconFile.set(project.file("icons/tohoop.icns"))
                // macOS needs a first version number of at least 1. The app shows its real version.
                val (major, minor, patch) = appVersionName.split('.')
                val macVersion = if (major == "0") "1.$minor.$patch" else appVersionName
                packageVersion = macVersion
                dmgPackageVersion = macVersion
            }
            windows {
                iconFile.set(project.file("icons/tohoop.ico"))
                // Never change it: Windows finds the installed app by this code to upgrade it.
                upgradeUuid = "4b33fe8f-ffdf-4fcb-9086-0e6cf908ee62"
                perUserInstall = true
                menu = true
                shortcut = true
            }
            linux {
                iconFile.set(project.file("icons/tohoop.png"))
            }
        }
    }
}
