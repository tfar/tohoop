package io.github.tfar.tohoop.feature.lists

import io.github.tfar.tohoop.core.ui.pluralForm
import io.github.tfar.tohoop.feature.lists.resources.Res
import io.github.tfar.tohoop.feature.lists.resources.open_tasks_one
import io.github.tfar.tohoop.feature.lists.resources.open_tasks_other
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.getString
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Regression test: count texts must resolve in Low German. `pluralStringResource` threw
 * `NoSuchElementException` for `nds` (AGENTS.md §8.1).
 */
class LowGermanCountTest {
    private lateinit var original: Locale

    @BeforeTest
    fun saveLocale() {
        original = Locale.getDefault()
    }

    @AfterTest
    fun restoreLocale() {
        Locale.setDefault(original)
    }

    private suspend fun openText(
        tag: String,
        count: Int,
    ): String {
        Locale.setDefault(Locale.forLanguageTag(tag))
        return getString(pluralForm(count, Res.string.open_tasks_one, Res.string.open_tasks_other), count)
    }

    @Test
    fun countTextsResolveInAllLanguages() =
        runTest {
            assertEquals("1 apen", openText("nds-DE", 1))
            assertEquals("3 apen", openText("nds-DE", 3))
            assertEquals("3 offen", openText("de-DE", 3))
            assertEquals("1 open", openText("en", 1))
        }
}
