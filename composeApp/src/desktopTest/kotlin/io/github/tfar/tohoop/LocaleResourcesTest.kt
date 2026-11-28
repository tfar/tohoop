package io.github.tfar.tohoop

import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.app_tagline
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.getString
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Proves that each app language resolves to its own strings (AGENTS.md §8.1).
 * `nds` is a three-letter code, so this test guards against a silent English fallback.
 * On desktop, resource lookup uses the JVM default locale.
 */
class LocaleResourcesTest {
    private lateinit var originalLocale: Locale

    @BeforeTest
    fun saveLocale() {
        originalLocale = Locale.getDefault()
    }

    @AfterTest
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    private suspend fun taglineFor(languageTag: String): String {
        Locale.setDefault(Locale.forLanguageTag(languageTag))
        return getString(Res.string.app_tagline)
    }

    @Test
    fun englishIsTheDefault() =
        runTest {
            assertEquals("Shared lists for your household", taglineFor("en"))
        }

    @Test
    fun germanResolves() =
        runTest {
            assertEquals("Gemeinsame Listen für deinen Haushalt", taglineFor("de-DE"))
        }

    @Test
    fun lowGermanResolves() =
        runTest {
            assertEquals("Gemeensame Listen för dien Huushoolt", taglineFor("nds-DE"))
        }

    @Test
    fun unknownLanguageFallsBackToEnglish() =
        runTest {
            assertEquals("Shared lists for your household", taglineFor("fr"))
        }
}
