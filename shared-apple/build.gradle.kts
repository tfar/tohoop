// TohoopKit: the Kotlin/Native framework that the SwiftUI app on macOS uses (ADR-0033).
plugins {
    alias(libs.plugins.tohoop.apple.framework)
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
