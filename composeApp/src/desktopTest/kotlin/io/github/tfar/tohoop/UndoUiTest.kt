package io.github.tfar.tohoop

import androidx.compose.material3.Text
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.main.UndoHost
import io.github.tfar.tohoop.ui.theme.TohoopTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The undo snackbar (ADR-0019). Same approved experimental test APIs as MainFlowUiTest. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class UndoUiTest {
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
    fun undoInTheSnackbarBringsADeletedItemBack() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            val c = data.session.commands
            val (list, milk) =
                runBlocking {
                    c.lists.create(ListDraft("Shop")).let {
                        it to
                            c.tasks.create(it, TaskDraft("Milk"))
                    }
                }
            setContent { TohoopTheme { UndoHost(data.session.coordinator) { Text("content") } } }
            runBlocking { c.tasks.delete(milk) }
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithTextCount("Deleted") == 1 }
            onNodeWithText("Undo").performClick()
            waitForIdle()
            assertEquals(
                "Milk",
                data.session.coordinator.view.value.tasks[milk]
                    ?.title,
            )
            assertEquals(
                list,
                data.session.coordinator.view.value.tasks[milk]
                    ?.listId,
            )
        }

    @Test
    fun theDeleteIsFinalWhenTheSnackbarTimesOut() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            val c = data.session.commands
            val milk = runBlocking { c.tasks.create(c.lists.create(ListDraft("Shop")), TaskDraft("Milk")) }
            setContent { TohoopTheme { UndoHost(data.session.coordinator) { Text("content") } } }
            runBlocking { c.tasks.delete(milk) }
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithTextCount("Deleted") == 1 }
            mainClock.advanceTimeBy(9_000)
            waitForIdle()
            assertEquals(0, onAllNodesWithTextCount("Deleted"))
            assertNull(data.session.coordinator.view.value.tasks[milk])
            // The delete left the undo history: undo now reverses the creation before it.
            assertEquals(
                io.github.tfar.tohoop.core.data.UndoKind.CHANGE,
                data.session.coordinator.undoable.value
                    ?.kind,
            )
        }

    private fun androidx.compose.ui.test.ComposeUiTest.onAllNodesWithTextCount(text: String) =
        onAllNodes(
            androidx.compose.ui.test
                .hasText(text),
        ).fetchSemanticsNodes().size
}
