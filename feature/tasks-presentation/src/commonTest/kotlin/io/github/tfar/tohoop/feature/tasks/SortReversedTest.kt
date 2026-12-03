package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.TagDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.SortMode
import io.github.tfar.tohoop.core.model.TagKind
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
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

// Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.

/** The shared reverse order of a list (ADR-0039, issue #54). */
@OptIn(ExperimentalCoroutinesApi::class)
class SortReversedTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = FakeClock()
    private var nextId = 0
    private val session = inMemorySession(FakeRemoteStore.withRepository(), clock, dispatcher, { "id${++nextId}" })
    private val commands = session.commands

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(list: io.github.tfar.tohoop.core.model.ListId) =
        ListDetailViewModel(session, list, ViewPreferences.InMemory(), clock, { TimeZone.UTC }, flowOf(clock.now()))

    private fun ListDetailUiState.titles() = sections.map { section -> section.title to section.tasks.map { it.title } }

    @Test
    fun reversedAlphabeticalRunsZtoAAndDoneStaysLast() =
        runTest(dispatcher) {
            val list = commands.lists.create(ListDraft("Chores"))
            commands.lists.setDefaultSort(list, SortMode.ALPHABETICAL)
            listOf("Bath", "Attic", "Cellar").forEach { commands.tasks.create(list, TaskDraft(it)) }
            val done = commands.tasks.create(list, TaskDraft("Dishes"))
            commands.tasks.setDone(done, true)
            val viewModel = viewModel(list)
            viewModel.view.onSortReversed(true)
            advanceUntilIdle()
            assertEquals(
                listOf(
                    SectionTitle.None to listOf("Cellar", "Bath", "Attic"),
                    SectionTitle.Done to listOf("Dishes"),
                ),
                viewModel.state.value.titles(),
            )
            assertEquals(true, viewModel.state.value.sortReversed)
        }

    @Test
    fun reversedTagSortKeepsTheSectionsAndTurnsAroundTheirItems() =
        runTest(dispatcher) {
            val list = commands.lists.create(ListDraft("Groceries", kind = ListKind.SHOPPING))
            val bakery = commands.tags.create(TagDraft("Bakery", TagKind.SHOP))
            val market = commands.tags.create(TagDraft("Market", TagKind.SHOP))
            listOf("Bread" to bakery, "Rolls" to bakery, "Apples" to market).forEach { (title, tag) ->
                commands.tasks.setTagged(commands.tasks.create(list, TaskDraft(title)), tag, true)
            }
            commands.lists.setDefaultSort(list, SortMode.TAG)
            commands.lists.setSortReversed(list, true)
            val viewModel = viewModel(list)
            advanceUntilIdle()
            assertEquals(
                listOf(
                    SectionTitle.Tag("Bakery") to listOf("Rolls", "Bread"),
                    SectionTitle.Tag("Market") to listOf("Apples"),
                ),
                viewModel.state.value.titles(),
            )
        }

    @Test
    fun aReversedManualOrderShowsTheNewestFirstAndCannotBeReordered() =
        runTest(dispatcher) {
            val list = commands.lists.create(ListDraft("Chores"))
            listOf("First", "Second", "Third").forEach { commands.tasks.create(list, TaskDraft(it)) }
            commands.lists.setSortReversed(list, true)
            val viewModel = viewModel(list)
            advanceUntilIdle()
            assertEquals(
                listOf(SectionTitle.None to listOf("Third", "Second", "First")),
                viewModel.state.value.titles(),
            )
            assertFalse(viewModel.state.value.canReorder, "drag and move up/down need the stored order")
        }
}
