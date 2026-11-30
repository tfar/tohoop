import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

/** Desktop (JVM) app module with Compose (ADR-0010). Packaging follows in M8 (ADR-0006). */
class DesktopApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        pluginManager.apply(libs.pluginId("kotlin-jvm"))
        pluginManager.apply(libs.pluginId("compose-multiplatform"))
        pluginManager.apply(libs.pluginId("compose-compiler"))
        pluginManager.apply("tohoop.quality")
        pluginManager.apply("tohoop.licenses")
        // ADR-0026: list what the packaged app ships.
        extensions.configure<LicensesExtension> {
            configuration.set("runtimeClasspath")
            packageName.set("io.github.tfar.tohoop.desktop")
        }
        val licenses = tasks.named("generateLicenses", GenerateLicensesTask::class.java)

        extensions.configure<KotlinJvmProjectExtension> {
            compilerOptions { jvmTarget.set(DESKTOP_JVM_TARGET) }
            sourceSets.getByName("main").kotlin.srcDir(licenses.flatMap { it.outputDir })
        }
        tasks.withType<JavaCompile>().configureEach {
            options.release.set(DESKTOP_JAVA_RELEASE)
        }
    }
}
