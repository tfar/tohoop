import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.attributes.Attribute
import org.gradle.api.attributes.Category
import org.gradle.api.artifacts.result.ResolvedArtifactResult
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
        val poms =
            configurations.create("licensePoms") {
                isCanBeConsumed = false
                isCanBeResolved = true
                isTransitive = false
                dependencies.addAllLater(modules.map { list -> list.map { project.dependencies.create("$it@pom") } })
            }
        val pomArtifacts = poms.incoming.artifacts.resolvedArtifacts
        tasks.register<GenerateLicensesTask>("generateLicenses") {
            description = "Writes the list of shipped libraries and their licenses (ADR-0026)."
            pomEntries.set(pomArtifacts.map { set -> set.mapNotNull(::pomEntry).sorted() })
            pomFiles.from(pomArtifacts.map { set -> set.map { it.file } })
            overrides.set(rootProject.layout.projectDirectory.file("config/licenses/overrides.properties"))
            packageName.set(settings.packageName)
            outputDir.set(layout.buildDirectory.dir("generated/licenses/kotlin"))
        }
    }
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

/** "group:name:version" of a library artifact, or null for a project or file. */
private fun moduleOf(artifact: ResolvedArtifactResult): String? =
    (artifact.id.componentIdentifier as? ModuleComponentIdentifier)?.let { "${it.group}:${it.module}:${it.version}" }

/** "group:name:version<TAB>file name" of a POM artifact. */
private fun pomEntry(artifact: ResolvedArtifactResult): String? =
    moduleOf(artifact)?.let { it + "\t" + artifact.file.name }
