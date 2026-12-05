package io.github.tfar.tohoop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.feature.lists.ListsScreen
import io.github.tfar.tohoop.feature.lists.ListsViewModel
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
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * Main interactions with real screens and in-memory data. Experimental APIs, approved for test
 * code only on 2026-11-28: runComposeUiTest (ExperimentalTestApi) and Dispatchers.setMain.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class MainFlowUiTest {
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
    fun createAList() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            setContent {
                TohoopTheme {
                    ListsScreen(
                        ListsViewModel(data.session, data.preferences, data.clock, {
                            TimeZone.UTC
                        }, flowOf(data.clock.now)),
                        onOpenList = {},
                    )
                }
            }
            onNodeWithText("New list", useUnmergedTree = true).performClick()
            onNodeWithText("Name").performTextInput("Garten")
            onNodeWithText("Save").performClick()
            onNodeWithText("Garten").assertIsDisplayed()
        }

    @Test
    fun theHeaderDoesNotRepeatTheSyncStatusLine() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            setContent {
                TohoopTheme {
                    ListsScreen(
                        ListsViewModel(data.session, data.preferences, data.clock, {
                            TimeZone.UTC
                        }, flowOf(data.clock.now)),
                        onOpenList = {},
                    )
                }
            }
            // Only the status line says it (ADR-0050); the subtitle stays for other states.
            onAllNodesWithText("Not synced yet", substring = true).assertCountEquals(1)
        }

    @Test
    fun addAndCheckOffAShoppingItem() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            // runBlocking is fine in tests; it only sets up in-memory data.
            val list =
                runBlocking {
                    data.session.commands.lists
                        .create(ListDraft("Einkauf", kind = ListKind.SHOPPING))
                }
            val viewModel = detail(data, list)
            setContent { TohoopTheme { ListDetailScreen(viewModel, onBack = {}, onOpenList = {}) } }
            onNodeWithText("Add an item").performTextInput("Brot")
            onNodeWithContentDescription("Add").performClick()
            onNodeWithContentDescription("Mark Brot as done").performClick()
            // The checked row keeps its place for a moment (ADR-0023), then moves to "Done".
            onNodeWithContentDescription("Mark Brot as not done").assertIsDisplayed()
            onAllNodesWithText("Done").assertCountEquals(0)
            dispatcher.scheduler.advanceTimeBy(LINGER_AND_MORE)
            dispatcher.scheduler.runCurrent()
            waitForIdle()
            onNodeWithText("Done").assertIsDisplayed()
            onNodeWithContentDescription("Mark Brot as not done").assertIsDisplayed()
        }

    @Test
    fun cancelClosesTheTaskEditorWithoutDeleting() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            setContent { TohoopTheme { ListDetailScreen(detail(data, data.household), onBack = {}, onOpenList = {}) } }
            onNodeWithText("Spüle putzen").performClick()
            onNodeWithText("Edit task").assertIsDisplayed()
            // The close button of the editor's header cancels.
            onNodeWithContentDescription("Cancel").performClick()
            waitForIdle()
            assertEquals(0, onAllNodes(hasText("Edit task")).fetchSemanticsNodes().size, "the editor is closed")
            onNodeWithText("Spüle putzen").assertIsDisplayed()
        }

    @Test
    fun theEditorMenuDeletesAndTheActivityOpensAsATimeline() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            setContent { TohoopTheme { ListDetailScreen(detail(data, data.household), onBack = {}, onOpenList = {}) } }
            onNodeWithText("Spüle putzen").performClick()
            // The activity is closed at first: its changes are not shown.
            onNodeWithText("Activity").performScrollTo().assertIsDisplayed()
            assertEquals(0, onAllNodes(hasText("Changes")).fetchSemanticsNodes().size)
            onNodeWithText("Activity").performClick()
            onNodeWithText("Changes").performScrollTo().assertIsDisplayed()
            onNodeWithText("Today").assertExists()
            onNodeWithContentDescription("Task options").performClick()
            onNodeWithText("Delete").performClick()
            waitForIdle()
            assertEquals(0, onAllNodes(hasText("Spüle putzen")).fetchSemanticsNodes().size, "the task is deleted")
        }

    @Test
    fun trackedTimeHasItsOwnGroupAndItsDialogShowsTheLength() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking {
                data.fill()
                val sink =
                    data.session.coordinator.view.value.tasks.values
                        .single { it.title == "Spüle putzen" }
                        .id
                data.session.commands.time
                    .start(sink, data.clock.now - 25.minutes)
                data.session.commands.time
                    .pause(data.clock.now)
            }
            setContent { TohoopTheme { ListDetailScreen(detail(data, data.household), onBack = {}, onOpenList = {}) } }
            onNodeWithText("Spüle putzen").performClick()
            // Shown without opening "Activity".
            onNodeWithText("Tracked time").performScrollTo().assertIsDisplayed()
            onNode(
                hasContentDescription("25 min", substring = true) and hasClickAction(),
            ).performScrollTo().performClick()
            onNodeWithText("Length: 25 min").assertIsDisplayed()
            onNodeWithText("Day: ", substring = true).assertIsDisplayed()
        }

    @Test
    fun completeARepeatingTask() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            setContent { TohoopTheme { ListDetailScreen(detail(data, data.household), onBack = {}, onOpenList = {}) } }
            onNodeWithText("2 days overdue").assertIsDisplayed()
            onNodeWithContentDescription("Mark Spüle putzen as done").performClick()
            onNodeWithText("Due in 2 days").assertIsDisplayed()
            // The avatar names the person (nickname for screen readers); the text names the time.
            onNode(hasText("Last done today") and hasContentDescription("Anna")).assertIsDisplayed()
        }

    @Test
    fun turnOnTheDailySummaryForAList() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            setContent { TohoopTheme { ListDetailScreen(detail(data, data.household), onBack = {}, onOpenList = {}) } }
            onNodeWithContentDescription("More options").performClick()
            onNodeWithText("Notifications").performClick()
            onNodeWithText("Include this list for everyone").performClick()
            waitForIdle()
            assertTrue(
                data.session.coordinator.view.value.lists
                    .getValue(data.household)
                    .notify,
            )
        }

    private fun detail(
        data: SampleData,
        list: io.github.tfar.tohoop.core.model.ListId,
    ) = ListDetailViewModel(data.session, list, data.preferences, data.clock, {
        TimeZone.of("Europe/Berlin")
    }, flowOf(data.clock.now))

    private companion object {
        /** A bit more than LINGER in ListDetailViewModel. */
        const val LINGER_AND_MORE = 900L
    }
}
