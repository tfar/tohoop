plugins {
    alias(libs.plugins.tohoop.desktop.application)
}

dependencies {
    implementation(projects.composeApp)
    implementation(compose.desktop.currentOs)
    implementation(libs.compose.runtime)
    implementation(libs.compose.components.resources)
}

compose.desktop {
    application {
        mainClass = "io.github.tfar.tohoop.desktop.MainKt"
    }
}
