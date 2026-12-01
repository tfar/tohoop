package io.github.tfar.tohoop.feature.lists

import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

// Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.
@OptIn(ExperimentalCoroutinesApi::class)
class ListsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = FakeClock()
    private var nextId = 0
    private val session =
        inMemorySession(FakeRemoteStore.withRepository(), clock, dispatcher, { "l${++nextId}" })

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun treeIsOrderedIndentedAndCollapsible() =
        runTest(dispatcher) {
            val home = session.commands.lists.create(ListDraft("Home"))
            session.commands.lists.create(ListDraft("Kitchen"), parent = home)
            session.commands.lists.create(ListDraft("Bath"), parent = home)
            session.commands.lists.create(ListDraft("Groceries"))
            val viewModel = ListsViewModel(session, ViewPreferences.InMemory(), clock, ticker = flowOf(clock.now()))
            advanceUntilIdle()
            assertEquals(
                listOf("Home" to 0, "Kitchen" to 1, "Bath" to 1, "Groceries" to 0),
                viewModel.state.value.tree
                    .map { it.name to it.depth },
            )
            viewModel.events.onToggleExpanded(home)
            advanceUntilIdle()
            assertEquals(
                listOf("Home", "Groceries"),
                viewModel.state.value.tree
                    .map { it.name },
            )
        }

    @Test
    fun favoritesAppearInTheirOwnSection() =
        runTest(dispatcher) {
            session.commands.lists.create(ListDraft("Home"))
            val viewModel = ListsViewModel(session, ViewPreferences.InMemory(), clock, ticker = flowOf(clock.now()))
            advanceUntilIdle()
            viewModel.events.onToggleFavorite(
                viewModel.state.value.tree
                    .single(),
            )
            advanceUntilIdle()
            assertEquals(
                listOf("Home"),
                viewModel.state.value.favorites
                    .map { it.name },
            )
            assertEquals(
                true,
                viewModel.state.value.tree
                    .single()
                    .favorite,
            )
        }

    @Test
    fun createSaveAndBlankNamesAreIgnored() =
        runTest(dispatcher) {
            val viewModel = ListsViewModel(session, ViewPreferences.InMemory(), clock, ticker = flowOf(clock.now()))
            viewModel.events.onCreate()
            viewModel.events.onSave(ListDraft("   "))
            advanceUntilIdle()
            assertIs<ListsDialog.Editor>(viewModel.state.value.dialog) // still open
            viewModel.events.onSave(ListDraft("Garden", emoji = "🌱"))
            advanceUntilIdle()
            assertNull(viewModel.state.value.dialog)
            assertEquals(
                "🌱",
                viewModel.state.value.tree
                    .single()
                    .emoji,
            )
        }

    @Test
    fun moveMarksTheCurrentPlaceAndRemembersRecentTargets() =
        runTest(dispatcher) {
            val home = session.commands.lists.create(ListDraft("Home"))
            val garden = session.commands.lists.create(ListDraft("Garden"))
            val shed = session.commands.lists.create(ListDraft("Shed"), parent = home)
            val preferences = ViewPreferences.InMemory()
            val viewModel = ListsViewModel(session, preferences, clock, ticker = flowOf(clock.now()))
            advanceUntilIdle()
            viewModel.events.onMove(shed)
            advanceUntilIdle()
            val move = assertIs<ListsDialog.Move>(viewModel.state.value.dialog)
            assertEquals(listOf(home), move.targets.filter { it.current }.map { it.id }, "Shed is in Home now")
            viewModel.events.onMoveTo(garden)
            advanceUntilIdle()
            assertEquals(listOf(garden), preferences.recentMoveTargets.value)
            viewModel.events.onMove(shed)
            advanceUntilIdle()
            assertEquals(listOf(garden), assertIs<ListsDialog.Move>(viewModel.state.value.dialog).recent)
        }

    @Test
    fun moveDialogOffersOnlyValidTargets() =
        runTest(dispatcher) {
            val home = session.commands.lists.create(ListDraft("Home"))
            val kitchen = session.commands.lists.create(ListDraft("Kitchen"), parent = home)
            session.commands.lists.create(ListDraft("Garden"))
            val viewModel = ListsViewModel(session, ViewPreferences.InMemory(), clock, ticker = flowOf(clock.now()))
            advanceUntilIdle()
            viewModel.events.onMove(home)
            advanceUntilIdle()
            val move = assertIs<ListsDialog.Move>(viewModel.state.value.dialog)
            assertEquals(listOf<ListId?>(null, ListId("l3")), move.targets.map { it.id }) // not Home, not Kitchen
            viewModel.events.onMoveTo(ListId("l3"))
            advanceUntilIdle()
            assertEquals(
                listOf("Garden" to 0, "Home" to 1, "Kitchen" to 2),
                viewModel.state.value.tree.map {
                    it.name to
                        it.depth
                },
            )
            assertEquals(
                kitchen,
                viewModel.state.value.tree
                    .last()
                    .id,
            )
        }

    @Test
    fun deleteAsksFirstWithCounts() =
        runTest(dispatcher) {
            val home = session.commands.lists.create(ListDraft("Home"))
            session.commands.lists.create(ListDraft("Kitchen"), parent = home)
            val viewModel = ListsViewModel(session, ViewPreferences.InMemory(), clock, ticker = flowOf(clock.now()))
            viewModel.events.onDelete(home)
            advanceUntilIdle()
            val confirm = assertIs<ListsDialog.ConfirmDelete>(viewModel.state.value.dialog)
            assertEquals(1, confirm.subLists)
            viewModel.events.onConfirmDelete()
            advanceUntilIdle()
            assertEquals(emptyList(), viewModel.state.value.tree)
        }
}
