import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class StringCatalogTest {
    private fun module(
        en: Map<String, String>,
        de: Map<String, String> = en,
        nds: Map<String, String> = en,
    ) = mapOf("en" to en, "de" to de, "nds" to nds)

    @Test
    fun placeholdersBecomeAppleSpecifiers() {
        assertEquals("%1\$@ has %2\$lld open", StringCatalog.toApple("%1\$s has %2\$d open"))
        assertEquals("100 %% done", StringCatalog.toApple("100 %% done"))
    }

    @Test
    fun androidEscapesAreRemoved() {
        assertEquals("It's \"new\"\nline \\", StringCatalog.unescape("It\\'s \\\"new\\\"\\nline \\\\"))
    }

    @Test
    fun keysCarryTheModulePrefixSoRepeatedNamesStayApart() {
        val entries =
            StringCatalog.entries(
                mapOf(
                    "tasks" to module(mapOf("action_cancel" to "Cancel")),
                    "lists" to module(mapOf("action_cancel" to "Cancel")),
                ),
            )
        assertEquals(listOf("lists.action_cancel", "tasks.action_cancel"), entries.map { it.key })
    }

    @Test
    fun aMissingTranslationFailsTheBuild() {
        val error =
            assertFailsWith<IllegalArgumentException> {
                StringCatalog.entries(mapOf("tasks" to module(en = mapOf("a" to "A", "b" to "B"), nds = mapOf("a" to "A"))))
            }
        assertTrue("nds lacks [b]" in error.message.orEmpty())
    }

    @Test
    fun catalogHasEveryLanguageWithAppleSpecifiers() {
        val entries =
            StringCatalog.entries(
                mapOf("lists" to module(en = mapOf("n" to "%1\$d open"), de = mapOf("n" to "%1\$d offen"), nds = mapOf("n" to "%1\$d apen"))),
            )
        val json = StringCatalog.catalog(entries)
        assertTrue("\"lists.n\"" in json)
        listOf("%1\$lld open", "%1\$lld offen", "%1\$lld apen").forEach { assertTrue(it in json, it) }
        assertTrue("\"sourceLanguage\" : \"en\"" in json)
    }

    @Test
    fun swiftAccessorsAreTypedByPlaceholder() {
        val entries =
            StringCatalog.entries(
                mapOf(
                    "people" to
                        module(
                            mapOf(
                                "title" to "People",
                                "device_of" to "%1\$s on %2\$d devices",
                                "default" to "Default",
                            ),
                        ),
                ),
            )
        val swift = StringCatalog.swift(entries)
        assertTrue("enum People {" in swift)
        assertTrue("static var title: String { tr(\"people.title\") }" in swift)
        assertTrue("static func deviceOf(_ p1: String, _ p2: Int) -> String {" in swift)
        assertTrue("static var `default`: String" in swift)
    }
}
