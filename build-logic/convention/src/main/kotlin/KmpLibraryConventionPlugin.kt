import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.ExtensionAware
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Kotlin Multiplatform library with the targets from ADR-0001: Android and Desktop (JVM).
 * Uses the AGP 9 Android-KMP library plugin (ADR-0010).
 */
class KmpLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        pluginManager.apply(libs.pluginId("kotlin-multiplatform"))
        pluginManager.apply(libs.pluginId("android-kmp-library"))
        pluginManager.apply("tohoop.quality")

        extensions.configure<KotlinMultiplatformExtension> {
            explicitApi()

            (this as ExtensionAware).extensions.configure<KotlinMultiplatformAndroidLibraryTarget>("android") {
                namespace = "io.github.tfar.tohoop." + path.removePrefix(":").replace(':', '.').replace('-', '_')
                compileSdk = libs.intVersionOf("android-compileSdk")
                minSdk = libs.intVersionOf("android-minSdk")
                compilerOptions { jvmTarget.set(ANDROID_JVM_TARGET) }
                withHostTest {}
                lint {
                    // AGENTS.md §7.3 and §8.1: these checks must stay errors.
                    error += setOf("NewApi", "InlinedApi", "MissingTranslation")
                    abortOnError = true
                    checkDependencies = false
                }
            }

            jvm("desktop") {
                compilerOptions { jvmTarget.set(DESKTOP_JVM_TARGET) }
            }

            sourceSets.getByName("commonTest").dependencies {
                implementation(libs.library("kotlin-test"))
            }
        }
    }
}
