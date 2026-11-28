import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal fun VersionCatalog.versionOf(alias: String): String =
    findVersion(alias).orElseThrow { IllegalStateException("Version '$alias' is missing in libs.versions.toml") }.requiredVersion

internal fun VersionCatalog.intVersionOf(alias: String): Int =
    versionOf(alias).toIntOrNull() ?: error("Version '$alias' in libs.versions.toml must be an integer")

internal fun VersionCatalog.library(alias: String) =
    findLibrary(alias).orElseThrow { IllegalStateException("Library '$alias' is missing in libs.versions.toml") }

internal fun VersionCatalog.pluginId(alias: String): String =
    findPlugin(alias).orElseThrow { IllegalStateException("Plugin '$alias' is missing in libs.versions.toml") }.get().pluginId

/** Bytecode level for Android code. D8 supports Java 17 on every supported API level. */
internal val ANDROID_JVM_TARGET = JvmTarget.JVM_17

/** Bytecode level for desktop code. The packaged desktop app ships its own Java 21+ runtime. */
internal val DESKTOP_JVM_TARGET = JvmTarget.JVM_21
internal const val DESKTOP_JAVA_RELEASE = 21
