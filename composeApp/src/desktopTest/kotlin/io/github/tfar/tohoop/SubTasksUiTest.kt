package io.github.tfar.tohoop

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.TaskId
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
import kotlin.test.assertNull

/**
 * Every hierarchy change works without drag: screen reader actions and keyboard shortcuts
 * (ADR-0022, AGENTS.md §7.4). Same approved experimental test APIs as MainFlowUiTest.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class SubTasksUiTest {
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

    /** A new list with the tasks Alpha and Beta, in manual order. */
    private fun SampleData.chores(): Pair<ListId, Map<String, TaskId>> =
        runBlocking {
            val list = session.commands.lists.create(ListDraft("Chores"))
            list to listOf("Alpha", "Beta").associateWith { session.commands.tasks.create(list, TaskDraft(it)) }
        }

    private fun SampleData.screen(list: ListId) =
        ListDetailViewModel(session, list, preferences, clock, { TimeZone.of("Europe/Berlin") }, flowOf(clock.now))

    private fun SampleData.parentOf(id: TaskId) =
        session.coordinator.view.value.tasks[id]
            ?.parentId

    private fun SampleData.order(list: ListId) =
        session.coordinator.view.value.tasks.values
            .filter { it.listId == list && it.parentId == null }
            .sortedBy { it.sortKey }
            .map { it.title }

    /** The row with the screen reader actions: the swipe container around the task text. */
    private fun rowWithActions(title: String) =
        hasAnyDescendant(hasText(title)) and SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)

    @Test
    fun screenReaderActionsNestAndUnnest() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            val (list, ids) = data.chores()
            setContent { TohoopTheme { ListDetailScreen(data.screen(list), onBack = {}, onOpenList = {}) } }

            onNode(rowWithActions("Beta")).performCustomAccessibilityActionWithLabel("Make sub-task of Alpha")
            waitForIdle()
            assertEquals(ids["Alpha"], data.parentOf(ids.getValue("Beta")))
            onNodeWithText("0/1", useUnmergedTree = true).assertIsDisplayed()

            onNode(rowWithActions("Beta")).performCustomAccessibilityActionWithLabel("Move out of Alpha")
            waitForIdle()
            assertNull(data.parentOf(ids.getValue("Beta")))
        }

    @Test
    fun keyboardShortcutsNestUnnestMoveAndOpenMoveTo() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            val (list, ids) = data.chores()
            setContent { TohoopTheme { ListDetailScreen(data.screen(list), onBack = {}, onOpenList = {}) } }

            val beta = onNodeWithText("Beta")
            beta.requestFocus()
            beta.performKeyInput { withKeyDown(Key.AltLeft) { pressKey(Key.DirectionRight) } }
            waitForIdle()
            assertEquals(ids["Alpha"], data.parentOf(ids.getValue("Beta")), "Alt+Right: make sub-task")

            onNodeWithText("Beta").requestFocus()
            onNodeWithText("Beta").performKeyInput { withKeyDown(Key.AltLeft) { pressKey(Key.DirectionLeft) } }
            waitForIdle()
            assertNull(data.parentOf(ids.getValue("Beta")), "Alt+Left: move out")

            onNodeWithText("Beta").requestFocus()
            onNodeWithText("Beta").performKeyInput { withKeyDown(Key.AltLeft) { pressKey(Key.DirectionUp) } }
            waitForIdle()
            assertEquals(listOf("Beta", "Alpha"), data.order(list), "Alt+Up: move up")

            onNodeWithText("Beta").requestFocus()
            onNodeWithText("Beta").performKeyInput {
                withKeyDown(Key.CtrlLeft) { withKeyDown(Key.ShiftLeft) { pressKey(Key.M) } }
            }
            waitForIdle()
            onNodeWithText("Move Beta to").assertIsDisplayed()
        }
}
