package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant

/**
 * The milestone burst plays only when a check finishes the list or a parent's sub-tasks
 * (ADR-0023 rule 3).
 *
 * Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CelebrationTest {
    private val dispatcher = StandardTestDispatcher()
    private var nextId = 0
    private val clock = FakeClock(Instant.parse("2026-11-30T10:00:00Z"))
    private val session = inMemorySession(FakeRemoteStore.withRepository(), clock, dispatcher, { "id${++nextId}" })
    private val commands = session.commands

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(list: ListId): ListDetailViewModel =
        ListDetailViewModel(session, list, ViewPreferences.InMemory(), clock, { TimeZone.UTC }, flowOf(clock.now))
            .also { advanceUntilIdle() }

    private fun ListDetailViewModel.row(title: String) =
        state.value.sections.flatMap { it.tasks }.first {
            it.title ==
                title
        }

    private fun TestScope.check(
        vm: ListDetailViewModel,
        title: String,
    ) {
        vm.tasks.onToggleDone(vm.row(title))
        advanceUntilIdle()
    }

    @Test
    fun onlyTheLastOpenTaskOfTheListCelebrates() =
        runTest(dispatcher) {
            val shop = commands.lists.create(ListDraft("Shop"))
            commands.tasks.create(shop, TaskDraft("Milk"))
            val bread = commands.tasks.create(shop, TaskDraft("Bread"))
            val vm = viewModel(shop)

            check(vm, "Milk")
            assertNull(vm.state.value.celebration, "Bread is still open")

            check(vm, "Bread")
            val burst = assertNotNull(vm.state.value.celebration)
            assertEquals(Milestone.LIST, burst.milestone)
            assertEquals(bread, burst.anchor)

            vm.view.onCelebrated()
            advanceUntilIdle()
            assertNull(vm.state.value.celebration, "played once")

            check(vm, "Bread") // reopen: no burst
            assertNull(vm.state.value.celebration)
        }

    @Test
    fun aCheckedRowKeepsItsPlaceForAMomentThenMovesToDone() =
        runTest(dispatcher) {
            val shop = commands.lists.create(ListDraft("Shop"))
            commands.tasks.create(shop, TaskDraft("Milk"))
            commands.tasks.create(shop, TaskDraft("Bread"))
            val vm = viewModel(shop)
            vm.tasks.onToggleDone(vm.row("Milk"))
            runCurrent()
            val titles = {
                vm.state.value.sections
                    .map { s -> s.title to s.tasks.map { it.title } }
            }
            assertEquals(listOf(SectionTitle.None to listOf("Milk", "Bread")), titles(), "still in place")
            assertEquals(true, vm.row("Milk").done, "but already checked")

            advanceTimeBy(LINGER)
            runCurrent()
            assertEquals(listOf(SectionTitle.None to listOf("Bread"), SectionTitle.Done to listOf("Milk")), titles())
        }

    @Test
    fun theLastSubTaskCelebratesAtItsParent() =
        runTest(dispatcher) {
            val home = commands.lists.create(ListDraft("Home"))
            val bath = commands.tasks.create(home, TaskDraft("Bath"))
            commands.taskTree.addSubTask(bath, TaskDraft("Sink"))
            commands.taskTree.addSubTask(bath, TaskDraft("Floor"))
            val vm = viewModel(home)

            check(vm, "Sink")
            assertNull(vm.state.value.celebration)
            check(vm, "Floor")
            val burst = assertNotNull(vm.state.value.celebration)
            assertEquals(Milestone.SUB_TASKS, burst.milestone, "Bath itself is still open")
            assertEquals(bath, burst.anchor)
        }

    @Test
    fun aDueRepeatingTaskCountsAsOpenAndANewBurstGetsANewId() =
        runTest(dispatcher) {
            val home = commands.lists.create(ListDraft("Home"))
            val bins = commands.tasks.create(home, TaskDraft("Bins"))
            commands.completions.setRecurrence(bins, Recurrence.Floating(7))
            val vm = viewModel(home)

            check(vm, "Bins")
            val first = assertNotNull(vm.state.value.celebration, "it was due; now nothing is open")

            check(vm, "Bins")
            assertEquals(first, vm.state.value.celebration, "done early: the list was already clear, no new burst")

            commands.tasks.create(home, TaskDraft("Mop"))
            advanceUntilIdle()
            check(vm, "Mop")
            val second = assertNotNull(vm.state.value.celebration)
            assertEquals(first.id + 1, second.id)
        }
}
