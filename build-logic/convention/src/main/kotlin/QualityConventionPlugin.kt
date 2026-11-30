import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.DetektExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType
import org.jlleitschuh.gradle.ktlint.KtlintExtension

/** Applies ktlint and detekt with the shared project configuration (AGENTS.md §3). */
class QualityConventionPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        pluginManager.apply(libs.pluginId("ktlint"))
        pluginManager.apply(libs.pluginId("detekt"))
        // Every module: raise libraries with known vulnerabilities (Dependabot alerts).
        pluginManager.apply("tohoop.security")

        extensions.configure<KtlintExtension> {
            version.set(libs.versionOf("ktlint"))
            filter {
                // Generated code (for example the Compose resource accessors) is not ours to format.
                exclude { it.file.path.contains("${java.io.File.separator}build${java.io.File.separator}") }
            }
        }

        extensions.configure<DetektExtension> {
            buildUponDefaultConfig.set(true)
            parallel.set(true)
            config.setFrom(rootProject.file("config/detekt/detekt.yml"))
            // The default source paths miss the KMP layout (src/<sourceSet>/kotlin).
            source.setFrom(layout.projectDirectory.dir("src"))
        }

        tasks.withType<Detekt>().configureEach {
            jvmTarget.set(DESKTOP_JVM_TARGET.target)
        }
    }
}
