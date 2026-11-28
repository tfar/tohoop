import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/** Android app module (ADR-0010). Uses the built-in Kotlin support of AGP 9. */
class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        pluginManager.apply(libs.pluginId("android-application"))
        pluginManager.apply(libs.pluginId("compose-compiler"))
        pluginManager.apply("tohoop.quality")

        extensions.configure<ApplicationExtension> {
            compileSdk = libs.intVersionOf("android-compileSdk")
            defaultConfig {
                minSdk = libs.intVersionOf("android-minSdk")
                targetSdk = libs.intVersionOf("android-targetSdk")
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            buildFeatures { compose = true }
            buildTypes {
                getByName("release") {
                    isMinifyEnabled = true
                    isShrinkResources = true
                    proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
                }
            }
            lint {
                // AGENTS.md §7.3 and §8.1: these checks must stay errors.
                error += setOf("NewApi", "InlinedApi", "MissingTranslation")
                abortOnError = true
                checkDependencies = true
            }
        }
    }
}
