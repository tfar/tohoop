package io.github.tfar.tohoop.feature.lists

import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.OverviewSort
import io.github.tfar.tohoop.core.model.Recurrence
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
import kotlin.time.Duration.Companion.days

// Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.

/** The order of the list overview on this device (ADR-0039, issue #54). */
@OptIn(ExperimentalCoroutinesApi::class)
class OverviewSortTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = FakeClock()
    private var nextId = 0
    private val session = inMemorySession(FakeRemoteStore.withRepository(), clock, dispatcher, { "l${++nextId}" })
    private val commands = session.commands

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun eachOrderSortsSiblingsAndKeepsSubListsUnderTheirParent() =
        runTest(dispatcher) {
            val home = commands.lists.create(ListDraft("Home"))
            commands.lists.create(ListDraft("Kitchen"), parent = home)
            commands.lists.create(ListDraft("bath"), parent = home)
            val shop = commands.lists.create(ListDraft("Shop"))
            val garden = commands.lists.create(ListDraft("Garden"))
            repeat(3) { commands.tasks.create(shop, TaskDraft("Item $it")) }
            commands.tasks.create(garden, TaskDraft("Weeds"))
            // Garden has a weekly chore that is two weeks overdue.
            val mow = commands.tasks.create(garden, TaskDraft("Mow"))
            commands.completions.setRecurrence(mow, Recurrence.Floating(7))
            clock.advance(14.days)
            val preferences = ViewPreferences.InMemory()
            val viewModel = ListsViewModel(session, preferences, clock, { TimeZone.UTC }, flowOf(clock.now()))

            suspend fun order(sort: OverviewSort): List<String> {
                viewModel.onSort(sort)
                advanceUntilIdle()
                return viewModel.state.value.tree
                    .map { it.name }
            }
            assertEquals(listOf("Home", "Kitchen", "bath", "Shop", "Garden"), order(OverviewSort.MANUAL))
            assertEquals(listOf("Garden", "Home", "bath", "Kitchen", "Shop"), order(OverviewSort.NAME))
            assertEquals(listOf("Shop", "Garden", "Home", "Kitchen", "bath"), order(OverviewSort.MOST_OPEN))
            assertEquals(listOf("Garden", "Home", "Kitchen", "bath", "Shop"), order(OverviewSort.MOST_OVERDUE))
            assertEquals(OverviewSort.MOST_OVERDUE, viewModel.state.value.sort)
        }
}
