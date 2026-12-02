package io.github.tfar.tohoop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.feature.tasks.ListDetailScreen
import io.github.tfar.tohoop.feature.tasks.ListDetailViewModel
import io.github.tfar.tohoop.ui.theme.TohoopTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Undo and redo in the list header (ADR-0036). Same approved experimental test APIs as MainFlowUiTest. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class RedoUiTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var originalLocale: Locale

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
    }

    @AfterTest
    fun tearDown() {
        Locale.setDefault(originalLocale)
        Dispatchers.resetMain()
    }

    @Test
    fun redoInTheHeaderAppliesAnUndoneChangeAgain() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            val c = data.session.commands
            val list =
                runBlocking {
                    c.lists.create(ListDraft("Shop")).also { c.lists.update(it, ListDraft("Groceries")) }
                }
            val viewModel =
                ListDetailViewModel(
                    data.session,
                    list,
                    data.preferences,
                    data.clock,
                    { TimeZone.UTC },
                    flowOf(data.clock.now),
                )
            setContent { TohoopTheme { ListDetailScreen(viewModel, onBack = {}, onOpenList = {}) } }
            assertEquals(0, redoButtons(), "no redo before an undo")

            onNodeWithContentDescription(UNDO).performClick()
            waitUntil(timeoutMillis = 5_000) { redoButtons() == 1 }
            assertEquals("Shop", name(data, list))

            onNodeWithContentDescription(REDO).performClick()
            waitUntil(timeoutMillis = 5_000) { redoButtons() == 0 }
            assertEquals("Groceries", name(data, list))
        }

    private fun androidx.compose.ui.test.ComposeUiTest.redoButtons() =
        onAllNodes(hasContentDescription(REDO)).fetchSemanticsNodes().size

    private fun name(
        data: SampleData,
        list: io.github.tfar.tohoop.core.model.ListId,
    ) = data.session.coordinator.view.value.lists
        .getValue(list)
        .name

    private companion object {
        const val UNDO = "Undo the last change"
        const val REDO = "Redo the undone change"
    }
}
