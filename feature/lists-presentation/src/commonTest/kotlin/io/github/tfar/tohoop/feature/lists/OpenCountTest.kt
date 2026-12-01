package io.github.tfar.tohoop.feature.lists

import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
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
 * Issue #23: the overview counts one-time tasks that are not done, and repeating tasks that
 * are due today or overdue (Scheduler.isOpen, the rule of lists and widgets).
 *
 * Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OpenCountTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = FakeClock()
    private var nextId = 0
    private val session = inMemorySession(FakeRemoteStore.withRepository(), clock, dispatcher, { "c${++nextId}" })
    private val ticker = MutableStateFlow(clock.now())

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun repeatingTasksCountOnlyWhenDue() =
        runTest(dispatcher) {
            val home = session.commands.lists.create(ListDraft("Home"))
            val tasks = session.commands.tasks
            val completions = session.commands.completions
            tasks.create(home, TaskDraft("Milk"))
            tasks.setDone(tasks.create(home, TaskDraft("Bread")), true)
            // Done today, repeats after 7 days: not due yet.
            val vacuum = tasks.create(home, TaskDraft("Vacuum"))
            completions.setRecurrence(vacuum, Recurrence.Floating(7))
            completions.complete(vacuum, clock.now())
            // Never done: due from the start.
            completions.setRecurrence(tasks.create(home, TaskDraft("Plants")), Recurrence.Floating(3))
            val viewModel = ListsViewModel(session, ViewPreferences.InMemory(), clock, { TimeZone.UTC }, ticker)
            advanceUntilIdle()
            assertEquals(
                2,
                viewModel.state.value.tree
                    .single()
                    .openTasks,
            )

            // A week later the vacuuming is due again, and the count follows the clock.
            clock.advance(7.days)
            ticker.value = clock.now()
            advanceUntilIdle()
            assertEquals(
                3,
                viewModel.state.value.tree
                    .single()
                    .openTasks,
            )
        }
}
