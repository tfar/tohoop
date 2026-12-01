import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Adds the Kotlin/Native target of the native macOS app (ADR-0033): Apple silicon only.
 * Apply it after `tohoop.kmp.library`, only to modules without Compose.
 */
class KmpMacosConventionPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        check(pluginManager.hasPlugin("tohoop.kmp.library")) {
            "$path: apply tohoop.kmp.library before tohoop.kmp.macos"
        }
        check(!pluginManager.hasPlugin(libs.pluginId("compose-multiplatform"))) {
            "$path: the macOS app draws its UI in SwiftUI. Compose modules do not get the macOS target."
        }
        extensions.configure<KotlinMultiplatformExtension> {
            macosArm64()
        }
    }
}
