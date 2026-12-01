// Test fixtures: in-memory fakes shared by the tests of several modules (AGENTS.md §9).
plugins {
    alias(libs.plugins.tohoop.kmp.library)
    alias(libs.plugins.tohoop.kmp.macos)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.sync)
        }
    }
}
