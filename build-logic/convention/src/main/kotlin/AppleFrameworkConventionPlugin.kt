import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * The Kotlin/Native framework of the native macOS app (ADR-0033). It has the macOS target
 * only. The module's build file declares the framework and what it exports to Swift.
 */
class AppleFrameworkConventionPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        pluginManager.apply(libs.pluginId("kotlin-multiplatform"))
        pluginManager.apply("tohoop.quality")

        extensions.configure<KotlinMultiplatformExtension> {
            explicitApi()
            macosArm64()
            sourceSets.getByName("commonTest").dependencies {
                implementation(libs.library("kotlin-test"))
            }
        }
    }
}
