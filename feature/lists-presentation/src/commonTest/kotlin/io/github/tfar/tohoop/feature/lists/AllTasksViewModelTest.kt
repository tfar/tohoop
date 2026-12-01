package io.github.tfar.tohoop.feature.lists

import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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

/**
 * The "All tasks" view (ADR-0035, issue #22).
 *
 * Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AllTasksViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = FakeClock()
    private var nextId = 0
    private val session = inMemorySession(FakeRemoteStore.withRepository(), clock, dispatcher, { "a${++nextId}" })
    private val ticker = MutableStateFlow(clock.now())

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = AllTasksViewModel(listOf(FolderSource(session)), clock, { TimeZone.UTC }, ticker)

    @Test
    fun tasksAreGroupedByDueDate() =
        runTest(dispatcher) {
            val home = session.commands.lists.create(ListDraft("Home"))
            val shop = session.commands.lists.create(ListDraft("Shop"))
            val tasks = session.commands.tasks
            val completions = session.commands.completions
            // Created 10 days ago, so the schedules have history.
            clock.now -= 10.days
            val dishes = tasks.create(home, TaskDraft("Dishes"))
            completions.setRecurrence(dishes, Recurrence.Floating(1))
            val windows = tasks.create(home, TaskDraft("Windows"))
            completions.setRecurrence(windows, Recurrence.Floating(30))
            val plants = tasks.create(home, TaskDraft("Plants"))
            completions.setRecurrence(plants, Recurrence.Floating(3))
            clock.now += 10.days
            completions.complete(dishes, clock.now() - 2.days) // due yesterday: overdue
            completions.complete(plants, clock.now() - 3.days) // due today
            completions.complete(windows, clock.now() - 25.days) // due in 5 days
            tasks.create(shop, TaskDraft("Milk"))
            tasks.setDone(tasks.create(shop, TaskDraft("Bread")), true)
            tasks.create(home, TaskDraft("Call plumber"))
            val parent = tasks.create(home, TaskDraft("Party"))
            session.commands.taskTree.addSubTask(parent, TaskDraft("Balloons"))

            val model = viewModel()
            advanceUntilIdle()

            assertEquals(
                listOf(
                    DueGroup.OVERDUE to listOf("Dishes"),
                    DueGroup.TODAY to listOf("Plants"),
                    DueGroup.NEXT_7_DAYS to listOf("Windows"),
                    // No date: by list name, then the list's order. Sub-tasks stay with their parent.
                    DueGroup.NO_DATE to listOf("Call plumber", "Party", "Milk"),
                ),
                model.state.value.groups
                    .map { group -> group.group to group.rows.map { it.title } },
            )
        }

    @Test
    fun repeatingTasksBeyondSevenDaysAreLeftOut() =
        runTest(dispatcher) {
            val home = session.commands.lists.create(ListDraft("Home"))
            val windows = session.commands.tasks.create(home, TaskDraft("Windows"))
            session.commands.completions.setRecurrence(windows, Recurrence.Floating(30))
            session.commands.completions.complete(windows, clock.now())
            val model = viewModel()
            advanceUntilIdle()
            assertEquals(emptyList(), model.state.value.groups)

            // 23 days later it is due in 7 days, and comes into view.
            clock.now += 23.days
            ticker.value = clock.now()
            advanceUntilIdle()
            assertEquals(
                DueGroup.NEXT_7_DAYS,
                model.state.value.groups
                    .single()
                    .group,
            )
        }

    @Test
    fun checkCompletesOneTimeAndRepeatingTasks() =
        runTest(dispatcher) {
            val home = session.commands.lists.create(ListDraft("Home"))
            val milk = session.commands.tasks.create(home, TaskDraft("Milk"))
            val plants = session.commands.tasks.create(home, TaskDraft("Plants"))
            session.commands.completions.setRecurrence(plants, Recurrence.Floating(3))
            val model = viewModel()
            advanceUntilIdle()
            model.state.value.groups
                .flatMap { it.rows }
                .forEach(model::onCheck)
            advanceUntilIdle()

            val view = session.coordinator.view.value
            assertEquals(true, view.tasks.getValue(milk).done)
            assertEquals(1, view.completions.count { it.taskId == plants })
            // Milk is done and Plants rests for 3 days, so it moves to "Next 7 days".
            assertEquals(
                listOf(DueGroup.NEXT_7_DAYS),
                model.state.value.groups
                    .map { it.group },
            )
        }
}
