import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.DependencyResolveDetails
import org.gradle.api.artifacts.VersionCatalog

/**
 * Raises transitive libraries with known vulnerabilities (Dependabot alerts of 2026-11-30) to
 * their first fixed version in every resolvable configuration of the module: the app runtime
 * (Guava from CameraX on Android) and tool classpaths such as ktlint (logback) and Android Lint
 * (Bouncy Castle, commons-lang3, httpclient). The versions are in the version catalog
 * (`secure-*`). The root build.gradle.kts does the same for the plugin classpath.
 */
class SecurityConventionPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        val floors = SecurityFloors.from(libs)
        configurations.configureEach {
            if (isCanBeResolved) resolutionStrategy.eachDependency { floors.raise(this) }
        }
    }
}

/** Minimum versions per module ("group:name"). Guava keeps its "-android" or "-jre" flavor. */
internal class SecurityFloors(
    private val minimum: Map<String, String>,
) {
    fun raise(details: DependencyResolveDetails) {
        val module = "${details.requested.group}:${details.requested.name}"
        val floor = minimum[module]
        val requested = details.requested.version.orEmpty()
        if (floor != null && isLower(requested.substringBefore('-'), floor)) {
            details.useVersion(floor + flavor(module, requested))
            details.because("Known vulnerability fixed in $floor (Dependabot alert)")
        }
    }

    companion object {
        private const val GUAVA = "com.google.guava:guava"

        fun from(catalog: VersionCatalog): SecurityFloors {
            fun v(alias: String) = catalog.versionOf(alias)
            val bouncyCastle = v("secure-bouncycastle")
            val logback = v("secure-logback")
            return SecurityFloors(
                mapOf(
                    GUAVA to v("secure-guava"),
                    "org.bouncycastle:bcprov-jdk18on" to bouncyCastle,
                    "org.bouncycastle:bcpkix-jdk18on" to bouncyCastle,
                    "org.bouncycastle:bcutil-jdk18on" to bouncyCastle,
                    "ch.qos.logback:logback-core" to logback,
                    "ch.qos.logback:logback-classic" to logback,
                    "org.bitbucket.b_c:jose4j" to v("secure-jose4j"),
                    "org.jdom:jdom2" to v("secure-jdom2"),
                    "org.apache.commons:commons-lang3" to v("secure-commons-lang3"),
                    "org.apache.httpcomponents:httpclient" to v("secure-httpclient"),
                ),
            )
        }

        /** Guava publishes "-android" and "-jre" builds; keep the one that was asked for. */
        private fun flavor(
            module: String,
            requested: String,
        ): String =
            when {
                module != GUAVA -> ""
                requested.endsWith("-android") -> "-android"
                else -> "-jre"
            }

        /** Numeric comparison of dotted versions; missing or non-numeric parts count as 0. */
        internal fun isLower(
            version: String,
            floor: String,
        ): Boolean {
            val a = version.split('.').map { it.toIntOrNull() ?: 0 }
            val b = floor.split('.').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x < y
            }
            return false
        }
    }
}
