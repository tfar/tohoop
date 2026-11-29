package io.github.tfar.tohoop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.tfar.tohoop.core.model.SortMode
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

/** Swipe and drag gestures on task rows. Same approved experimental test APIs as MainFlowUiTest. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class GesturesUiTest {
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

    private fun shoppingScreen(data: SampleData) =
        ListDetailViewModel(
            data.session,
            data.shopping,
            data.preferences,
            data.clock,
            { TimeZone.of("Europe/Berlin") },
            flowOf(data.clock.now),
        )

    private fun SampleData.task(title: String) =
        session.coordinator.view.value.tasks.values
            .first { it.title == title }

    /** Both swipes in a row: a done swipe once flipped "done" forever and never let the UI rest. */
    @Test
    fun swipeRightMarksDoneThenSwipeLeftDeletes() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking { data.fill() }
            setContent { TohoopTheme { ListDetailScreen(shoppingScreen(data), onBack = {}, onOpenList = {}) } }
            onNodeWithText("Salz").performTouchInput { swipeRight() }
            waitForIdle()
            assertTrue(data.task("Salz").done)
            // The row snapped back in its new section: its text is on screen again.
            onNodeWithText("Salz").assertIsDisplayed()

            val brot = data.task("Brot").id
            onNodeWithText("Brot").performTouchInput { swipeLeft() }
            waitUntil(timeoutMillis = 5_000) { brot !in data.session.coordinator.view.value.tasks }
            runBlocking { data.session.coordinator.undo() }
            waitForIdle()
            // The row came back with its saved swipe state; that must not delete it again.
            assertTrue(brot in data.session.coordinator.view.value.tasks, "undo brings it back")
            onNodeWithText("Brot").assertIsDisplayed()
            assertEquals(
                null,
                data.session.coordinator.undoable.value?.takeIf {
                    it.kind ==
                        io.github.tfar.tohoop.core.data.UndoKind.DELETE
                },
            )
            assertTrue(data.task("Salz").done, "the done swipe happened once")
        }

    @Test
    fun longPressAndDragReordersTheManualOrder() =
        runComposeUiTest {
            val data = SampleData(dispatcher)
            runBlocking {
                data.fill()
                data.session.commands.lists
                    .setDefaultSort(data.shopping, SortMode.MANUAL)
            }
            setContent { TohoopTheme { ListDetailScreen(shoppingScreen(data), onBack = {}, onOpenList = {}) } }
            val rowHeight =
                onNodeWithText("Brot")
                    .fetchSemanticsNode()
                    .size.height
                    .toFloat()
            onNodeWithText("Brot").performTouchInput {
                down(center)
                advanceEventTime(1_000)
                moveBy(
                    androidx.compose.ui.geometry
                        .Offset(0f, rowHeight * 1.6f),
                )
                up()
            }
            waitUntil(timeoutMillis = 5_000) { data.task("Brot").sortKey > data.task("Salz").sortKey }
            val open =
                data.session.coordinator.view.value.tasks.values
                    .filter { it.listId == data.shopping && !it.done }
                    .sortedWith(compareBy({ it.sortKey }, { it.id.value }))
                    .map { it.title }
            assertEquals(listOf("Salz", "Brot"), open)
        }
}
