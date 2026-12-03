package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.inMemorySession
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
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days

// Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.

/** The on-time streak on a row and the statistics in the editor (ADR-0038, issues #51, #52). */
@OptIn(ExperimentalCoroutinesApi::class)
class StreakRowTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = FakeClock()
    private var nextId = 0
    private val session = inMemorySession(FakeRemoteStore.withRepository(), clock, dispatcher, { "id${++nextId}" })
    private val commands = session.commands

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun threeOnTimeCompletionsShowAStreakAndTheEditorHasStatistics() =
        runTest(dispatcher) {
            val list = commands.lists.create(ListDraft("Home"))
            val bath = commands.tasks.create(list, TaskDraft("Bath"))
            commands.completions.setRecurrence(bath, Recurrence.Floating(7))
            repeat(3) {
                commands.completions.complete(bath, clock.now())
                clock.advance(7.days)
            }
            val viewModel =
                ListDetailViewModel(
                    session,
                    list,
                    ViewPreferences.InMemory(),
                    clock,
                    { TimeZone.UTC },
                    flowOf(clock.now()),
                )
            advanceUntilIdle()
            val row =
                viewModel.state.value.sections
                    .flatMap { it.tasks }
                    .single()
            assertEquals(3, row.streak)
            viewModel.tasks.onOpen(bath)
            advanceUntilIdle()
            val stats =
                assertNotNull(
                    viewModel.state.value.editor
                        ?.stats,
                )
            assertEquals(3, stats.total)
            assertEquals(3, stats.currentStreak)
            assertEquals(7.0, stats.plannedDays)
        }

    @Test
    fun aDatedOneTimeTaskShowsItsDueDateAndPostponeMovesIt() =
        runTest(dispatcher) {
            val list = commands.lists.create(ListDraft("Home"))
            val plumber = commands.tasks.create(list, TaskDraft("Plumber"))
            val today = clock.now().toLocalDateTime(TimeZone.UTC).date
            commands.tasks.setDue(plumber, today.minus(DatePeriod(days = 2)))
            val viewModel =
                ListDetailViewModel(
                    session,
                    list,
                    ViewPreferences.InMemory(),
                    clock,
                    { TimeZone.UTC },
                    flowOf(clock.now()),
                )
            advanceUntilIdle()

            fun row() =
                viewModel.state.value.sections
                    .flatMap { it.tasks }
                    .single()
            assertEquals(-2, row().dueInDays)
            assertNull(row().schedule, "still a one-time task: a check box, not a completion")

            viewModel.postpone.onPostpone(plumber, 1)
            advanceUntilIdle()
            assertEquals(1, row().dueInDays)
            viewModel.tasks.onOpen(plumber)
            advanceUntilIdle()
            val editor = assertNotNull(viewModel.state.value.editor)
            assertEquals(true to today.plus(DatePeriod(days = 1)), editor.canSetDue to editor.due)
            viewModel.postpone.onDueChange(plumber, null)
            advanceUntilIdle()
            assertNull(row().dueInDays)
        }
}
