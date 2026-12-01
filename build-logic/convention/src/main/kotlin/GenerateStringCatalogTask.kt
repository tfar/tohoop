import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Writes the strings of the Compose resources for the SwiftUI app (ADR-0033):
 * - `Localizable.xcstrings`: an Xcode String Catalog in English, German and Low German.
 * - `Strings.swift`: one typed accessor per string, so Swift cannot use a missing key.
 *
 * The `strings.xml` files stay the single source. Keys are `<prefix>.<name>`, because names
 * repeat across modules (for example `action_cancel`).
 */
@CacheableTask
abstract class GenerateStringCatalogTask : DefaultTask() {
    /** Key prefix to the `composeResources` folder of a module, for example "tasks". */
    @get:Input
    abstract val prefixes: MapProperty<String, String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    val resourceFiles: List<File>
        get() = prefixes.get().values.flatMap { dir -> StringCatalog.LANGUAGES.map { File(dir, "${it.folder}/strings.xml") } }

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val modules =
            prefixes.get().toSortedMap().mapValues { (_, dir) ->
                StringCatalog.LANGUAGES.associate { it.code to readStrings(File(dir, "${it.folder}/strings.xml")) }
            }
        val entries =
            try {
                StringCatalog.entries(modules)
            } catch (e: IllegalArgumentException) {
                throw GradleException(e.message.orEmpty(), e)
            }
        val out = outputDir.get().asFile.apply { mkdirs() }
        File(out, "Localizable.xcstrings").writeText(StringCatalog.catalog(entries))
        File(out, "Strings.swift").writeText(StringCatalog.swift(entries))
    }

    private fun readStrings(file: File): Map<String, String> {
        if (!file.isFile) throw GradleException("Missing $file")
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val nodes = root.getElementsByTagName("string")
        return (0 until nodes.length).associate { i ->
            val element = nodes.item(i) as Element
            element.getAttribute("name") to StringCatalog.unescape(element.textContent)
        }
    }
}

/** Pure functions of [GenerateStringCatalogTask], kept apart for unit tests. */
internal object StringCatalog {
    data class Entry(
        val prefix: String,
        val name: String,
        val values: Map<String, String>,
    ) {
        val key: String get() = "$prefix.$name"
    }

    data class Language(
        val code: String,
        val folder: String,
    )

    val LANGUAGES = listOf(Language("en", "values"), Language("de", "values-de"), Language("nds", "values-nds"))

    /** `%1$s` and `%1$d` of Android resources. */
    val PLACEHOLDER = Regex("""%(\d+)\$([sd])""")

    /** The backslash escapes of Android string resources. */
    fun unescape(text: String): String =
        text.replace("\\n", "\n").replace("\\'", "'").replace("\\\"", "\"").replace("\\\\", "\\")

    /** Apple format specifiers: strings are objects (`@`), numbers are 64-bit (`lld`). */
    fun toApple(text: String): String =
        PLACEHOLDER.replace(text) { m ->
            val (index, type) = m.destructured
            if (type == "s") "%$index\$@" else "%$index\$lld"
        }

    fun catalog(entries: List<Entry>): String =
        buildString {
            append("{\n  \"sourceLanguage\" : \"en\",\n  \"strings\" : {\n")
            entries.forEachIndexed { i, entry ->
                append("    ").append(json(entry.key)).append(" : {\n")
                append("      \"extractionState\" : \"manual\",\n      \"localizations\" : {\n")
                LANGUAGES.forEachIndexed { j, language ->
                    val value = toApple(entry.values.getValue(language.code))
                    append("        ").append(json(language.code)).append(" : {\n")
                    append("          \"stringUnit\" : {\n")
                    append("            \"state\" : \"translated\",\n")
                    append("            \"value\" : ").append(json(value)).append('\n')
                    append("          }\n        }").append(if (j < LANGUAGES.lastIndex) ",\n" else "\n")
                }
                append("      }\n    }").append(if (i < entries.lastIndex) ",\n" else "\n")
            }
            append("  },\n  \"version\" : \"1.0\"\n}\n")
        }

    fun json(text: String): String =
        buildString {
            append('"')
            text.forEach { c ->
                when {
                    c == '"' -> append("\\\"")
                    c == '\\' -> append("\\\\")
                    c == '\n' -> append("\\n")
                    c < ' ' -> append("\\u%04x".format(c.code))
                    else -> append(c)
                }
            }
            append('"')
        }

    fun swift(entries: List<Entry>): String =
        buildString {
            append("// Generated by GenerateStringCatalogTask from the Compose resources. Do not edit.\n")
            append("// Source: composeResources/values*/strings.xml (ADR-0033).\n\n")
            append("import Foundation\n\n")
            append("enum L10n {\n")
            entries.groupBy { it.prefix }.forEach { (prefix, group) ->
                append("    enum ").append(typeName(prefix)).append(" {\n")
                group.forEach { entry ->
                    val args = PLACEHOLDER.findAll(entry.values.getValue("en"))
                        .map { it.groupValues[1].toInt() to it.groupValues[2] }
                        .distinct()
                        .sortedBy { it.first }
                        .toList()
                    val name = memberName(entry.name)
                    val key = json(entry.key)
                    if (args.isEmpty()) {
                        append("        static var ").append(name).append(": String { tr(").append(key).append(") }\n")
                    } else {
                        val params = args.joinToString(", ") { (i, t) -> "_ p$i: ${if (t == "s") "String" else "Int"}" }
                        val values = args.joinToString(", ") { (i, _) -> "p$i" }
                        append("        static func ").append(name).append('(').append(params).append(") -> String {\n")
                        append("            tr(").append(key).append(", ").append(values).append(")\n        }\n")
                    }
                }
                append("    }\n\n")
            }
            append(
                """
                |    /// Looks up [key] in the String Catalog and fills the placeholders for the current locale.
                |    private static func tr(_ key: String, _ args: CVarArg...) -> String {
                |        let format = Bundle.main.localizedString(forKey: key, value: nil, table: nil)
                |        return args.isEmpty ? format : String(format: format, locale: Locale.current, arguments: args)
                |    }
                |}
                |""".trimMargin(),
            )
        }

    fun typeName(prefix: String): String = prefix.split('-', '_').joinToString("") { it.replaceFirstChar(Char::uppercase) }

    /** `open_tasks_one` becomes `openTasksOne`. Swift keywords get backticks. */
    fun memberName(name: String): String {
        val parts = name.split('_')
        val camel = parts.first() + parts.drop(1).joinToString("") { it.replaceFirstChar(Char::uppercase) }
        return if (camel in SWIFT_KEYWORDS) "`$camel`" else camel
    }

    val SWIFT_KEYWORDS = setOf("default", "repeat", "return", "in", "is", "as", "self", "case", "switch", "where")

    /**
     * Joins the strings of each module (prefix to language code to name to text). English
     * names the keys; German and Low German must have every one (AGENTS.md §8.1).
     */
    fun entries(modules: Map<String, Map<String, Map<String, String>>>): List<Entry> =
        modules.toSortedMap().flatMap { (prefix, byLanguage) ->
            val english = byLanguage.getValue("en")
            LANGUAGES.drop(1).forEach { language ->
                val missing = english.keys - byLanguage[language.code].orEmpty().keys
                require(missing.isEmpty()) { "$prefix: ${language.code} lacks ${missing.sorted()}" }
            }
            english.keys.sorted().map { name ->
                Entry(prefix, name, LANGUAGES.associate { it.code to byLanguage.getValue(it.code).getValue(name) })
            }
        }
}
