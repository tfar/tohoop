import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinJvmCompilation

plugins {
    alias(libs.plugins.tohoop.kmp.library)
    alias(libs.plugins.tohoop.kmp.macos)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.sync)
            api(projects.core.webdav)
            api(libs.kotlinx.coroutines.core)
            api(libs.koin.core)
            implementation(libs.sqldelight.runtime)
            implementation(libs.androidx.datastore.preferences.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.zstd.kmp)
        }
        commonTest.dependencies {
            implementation(projects.core.testing)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        androidMain.dependencies {
            implementation(libs.sqldelight.android.driver)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.tink.android)
        }
        getByName("desktopMain").dependencies {
            implementation(libs.sqldelight.sqlite.driver)
            implementation(libs.ktor.client.java)
            implementation(libs.java.keyring)
            // Update signature check (ADR-0014): the JVM artifact of Tink, as on Android.
            implementation(libs.tink.jvm)
        }
        // Native macOS app (ADR-0033).
        macosMain.dependencies {
            implementation(libs.ktor.client.darwin)
            implementation(libs.sqldelight.native.driver)
        }
        getByName("desktopTest").dependencies {
            implementation(libs.sqldelight.sqlite.driver)
            implementation(libs.tink.jvm)
        }
    }
}

sqldelight {
    databases {
        create("TohoopDatabase") {
            packageName.set("io.github.tfar.tohoop.core.data.db")
        }
    }
}

// Integration tests against a real Nextcloud (scripts/nextcloud-integration-test.sh).
// They need a server, so they are not part of `check`.
kotlin {
    targets.getByName("desktop").compilations.create("integrationTest") {
        associateWith(target.compilations.getByName("main"))
        defaultSourceSet.dependencies {
            implementation(libs.kotlin.test.junit)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

tasks.register<Test>("desktopIntegrationTest") {
    description = "Runs the sync against a real Nextcloud. Needs TOHOOP_IT_URL, TOHOOP_IT_USER and TOHOOP_IT_PASSWORD."
    group = "verification"
    val compilation =
        kotlin.targets
            .getByName("desktop")
            .compilations
            .getByName("integrationTest")
    testClassesDirs = compilation.output.classesDirs
    classpath = files(compilation.output.allOutputs, (compilation as KotlinJvmCompilation).runtimeDependencyFiles)
    useJUnit()
    // The server state changes between runs; never reuse an earlier result.
    outputs.upToDateWhen { false }
}
