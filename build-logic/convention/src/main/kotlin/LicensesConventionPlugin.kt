import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.attributes.Attribute
import org.gradle.api.attributes.Category
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.maven.MavenModule
import org.gradle.maven.MavenPomArtifact
import org.gradle.api.provider.Property
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.register

/** Settings of the license list (ADR-0026). */
interface LicensesExtension {
    /** The runtime classpath that ships, for example "releaseRuntimeClasspath". */
    val configuration: Property<String>

    /** Package of the generated `GeneratedLicenses` object. */
    val packageName: Property<String>
}

/**
 * Generates the list of shipped libraries and their licenses from the Maven POMs of the
 * runtime classpath (ADR-0026). The app module adds the generated source to its sources.
 */
class LicensesConventionPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        val settings = extensions.create<LicensesExtension>("tohoopLicenses")
        // The shipped libraries: the resolved graph of the runtime classpath, without projects and
        // platforms (BOMs). The graph needs no build; resolving artifacts would build the jars.
        val modules =
            settings.configuration
                .flatMap { name -> configurations.named(name) }
                .flatMap { it.incoming.resolutionResult.rootComponent }
                .map(::libraryModules)
        // The POM of each module, without variant selection: a POM-only dependency of a Kotlin
        // Multiplatform module ("annotation-macosarm64") has several variants and no attributes
        // to choose one, so the native framework could not list its libraries.
        val pomArtifacts = modules.map { list -> list.mapNotNull { pomOf(it) } }
        tasks.register<GenerateLicensesTask>("generateLicenses") {
            description = "Writes the list of shipped libraries and their licenses (ADR-0026)."
            pomEntries.set(pomArtifacts.map { pairs -> pairs.map { (module, file) -> module + "\t" + file.name }.sorted() })
            pomFiles.from(pomArtifacts.map { pairs -> pairs.map { it.second } })
            overrides.set(rootProject.layout.projectDirectory.file("config/licenses/overrides.properties"))
            packageName.set(settings.packageName)
            outputDir.set(layout.buildDirectory.dir("generated/licenses/kotlin"))
        }
    }
}

/** "group:name:version" and its POM file, or null if the repositories have no POM. */
private fun Project.pomOf(module: String): Pair<String, java.io.File>? {
    val (group, name, version) = module.split(':')
    val result =
        dependencies
            .createArtifactResolutionQuery()
            .forModule(group, name, version)
            .withArtifacts(MavenModule::class.java, MavenPomArtifact::class.java)
            .execute()
    val pom =
        result.resolvedComponents
            .flatMap { it.getArtifacts(MavenPomArtifact::class.java) }
            .filterIsInstance<ResolvedArtifactResult>()
            .firstOrNull()
    return pom?.let { module to it.file }
}

/** "group:name:version" of every library in the graph below [root], sorted. */
private fun libraryModules(root: ResolvedComponentResult): List<String> {
    val seen = mutableSetOf<ComponentIdentifier>()
    val result = sortedSetOf<String>()
    val queue = ArrayDeque(listOf(root))
    while (queue.isNotEmpty()) {
        val component = queue.removeFirst()
        if (!seen.add(component.id)) continue
        val id = component.id as? ModuleComponentIdentifier
        val platform = component.variants.any { it.attributes.getAttribute(CATEGORY)?.let(::isPlatform) == true }
        if (id != null && !platform) result += "${id.group}:${id.module}:${id.version}"
        component.dependencies.filterIsInstance<ResolvedDependencyResult>().forEach { queue += it.selected }
    }
    return result.toList()
}

private val CATEGORY = Attribute.of(Category.CATEGORY_ATTRIBUTE.name, String::class.java)

private fun isPlatform(category: String): Boolean = category == Category.REGULAR_PLATFORM || category == Category.ENFORCED_PLATFORM
