// TohoopKit: the Kotlin/Native framework that the SwiftUI app on macOS uses (ADR-0033).
plugins {
    alias(libs.plugins.tohoop.apple.framework)
    alias(libs.plugins.tohoop.licenses)
}

// ADR-0026: the native About window lists what the framework ships, as the other apps do.
tohoopLicenses {
    configuration.set("macosArm64CompileKlibraries")
    packageName.set("io.github.tfar.tohoop.apple")
}

kotlin {
    macosArm64 {
        binaries.framework {
            baseName = "TohoopKit"
            isStatic = true
            // The SQLDelight native driver uses the SQLite library of the system. The app must
            // link with dead-code stripping (Xcode: DEAD_CODE_STRIPPING = YES): SQLiter wraps
            // sqlite3_load_extension and sqlite3_enable_load_extension, which the macOS SDK
            // 27.2 no longer has. Stripping removes the unused wrappers.
            linkerOpts("-lsqlite3")
            export(projects.core.model)
            export(projects.core.data)
            export(projects.feature.onboardingPresentation)
            export(projects.feature.listsPresentation)
            export(projects.feature.tasksPresentation)
            export(projects.feature.peoplePresentation)
            export(projects.feature.statsPresentation)
            export(projects.feature.settingsPresentation)
        }
    }
    sourceSets {
        macosMain {
            kotlin.srcDir(tasks.named<GenerateLicensesTask>("generateLicenses").flatMap { it.outputDir })
        }
        macosMain.dependencies {
            api(projects.core.model)
            api(projects.core.data)
            api(projects.feature.onboardingPresentation)
            api(projects.feature.listsPresentation)
            api(projects.feature.tasksPresentation)
            api(projects.feature.peoplePresentation)
            api(projects.feature.statsPresentation)
            api(projects.feature.settingsPresentation)
            implementation(libs.koin.core.viewmodel)
        }
        macosTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

// Strings for the SwiftUI app, from the Compose resources (ADR-0033). The Xcode project uses
// build/generated/strings: Localizable.xcstrings and Strings.swift.
val generateStringCatalog by tasks.registering(GenerateStringCatalogTask::class) {
    val resources = "src/commonMain/composeResources"
    prefixes.putAll(
        mapOf(
            "app" to rootDir.resolve("composeApp/$resources").path,
            "ui" to rootDir.resolve("core/ui/$resources").path,
            "onboarding" to rootDir.resolve("feature/onboarding/$resources").path,
            "lists" to rootDir.resolve("feature/lists/$resources").path,
            "tasks" to rootDir.resolve("feature/tasks/$resources").path,
            "people" to rootDir.resolve("feature/people/$resources").path,
            "stats" to rootDir.resolve("feature/stats/$resources").path,
            "settings" to rootDir.resolve("feature/settings/$resources").path,
        ),
    )
    outputDir.set(layout.buildDirectory.dir("generated/strings"))
}
