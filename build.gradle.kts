// Known vulnerabilities in libraries that the Gradle plugins bring in (Dependabot alerts of
// 2026-11-30). The plugin classpath is resolved before any convention plugin runs, so the
// minimum versions are set here as constraints. Module configurations: build-logic SecurityFloors.
buildscript {
    dependencies {
        constraints {
            val v = libs.versions
            classpath("com.google.guava:guava:${v.secure.guava.get()}-jre")
            listOf("bcprov", "bcpkix", "bcutil").forEach { classpath("org.bouncycastle:$it-jdk18on:${v.secure.bouncycastle.get()}") }
            classpath("org.bitbucket.b_c:jose4j:${v.secure.jose4j.get()}")
            classpath("org.jdom:jdom2:${v.secure.jdom2.get()}")
            classpath("org.apache.commons:commons-lang3:${v.secure.commons.lang3.get()}")
            classpath("org.apache.httpcomponents:httpclient:${v.secure.httpclient.get()}")
        }
    }
}

// Load all plugins once at the root, so that every module uses one class loader.
plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.sqldelight) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kmp.library) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.ktlint) apply false
}

// The convention plugins live in an included build. Run their tests with every check.
tasks.register("check") {
    dependsOn(gradle.includedBuild("build-logic").task(":convention:test"))
}
