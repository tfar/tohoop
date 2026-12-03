package io.github.tfar.tohoop.feature.stats

import io.github.tfar.tohoop.core.data.FolderFileStats
import io.github.tfar.tohoop.core.data.FolderFiles
import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.Profile
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.Award
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.StatsPeriod
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

// Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.
@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    // Saturday, 2026-11-28, 10:00 UTC.
    private val clock = FakeClock()
    private var nextId = 0
    private val anna = UserId("anna")
    private val session =
        inMemorySession(
            FakeRemoteStore.withRepository(),
            clock,
            dispatcher,
            { "id${++nextId}" },
            anna,
            DeviceId("phone"),
        )

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun countsPerPersonListAndTaskForThePeriod() =
        runTest(dispatcher) {
            val c = session.commands
            c.members.register(anna, DeviceId("phone"), Profile("Anna", "🌻"), "Android")
            val kitchen = c.lists.create(ListDraft("Kitchen"))
            val dishes = c.tasks.create(kitchen, TaskDraft("Dishes"))
            val trash = c.tasks.create(kitchen, TaskDraft("Trash"))
            c.completions.complete(dishes, clock.now - 1.days)
            c.completions.complete(dishes, clock.now)
            c.completions.complete(trash, clock.now)
            // Earlier this month, before this week (week starts Monday, 2026-11-23).
            c.completions.complete(trash, clock.now - 10.days)

            val viewModel = StatsViewModel(session, clock, TimeZone.UTC)
            advanceUntilIdle()
            val week = viewModel.state.value
            assertEquals(listOf("Anna" to 3), week.people.map { it.name to it.count })
            assertEquals(listOf("Kitchen" to 3), week.lists.map { it.name to it.count })
            assertEquals(listOf("Dishes" to 2, "Trash" to 1), week.tasks.map { it.title to it.count })
            assertEquals(
                listOf("Anna"),
                week.tasks
                    .first()
                    .people
                    .map { it.text },
            )
            assertEquals(
                "🌻",
                week.people
                    .first()
                    .person
                    ?.emoji,
            )

            viewModel.onPeriod(StatsPeriod.MONTH)
            advanceUntilIdle()
            assertEquals(
                listOf("Anna" to 4),
                viewModel.state.value.people
                    .map { it.name to it.count },
            )
            assertEquals(StatsPeriod.MONTH, viewModel.state.value.period)

            val heat = checkNotNull(viewModel.state.value.heatMap)
            assertEquals(4, heat.total)
            assertEquals(3, heat.activeDays)
            assertEquals(2, checkNotNull(heat.busiest).count)
        }

    @Test
    fun emptyRepositoryHasNoBars() =
        runTest(dispatcher) {
            val viewModel = StatsViewModel(session, clock, TimeZone.UTC)
            advanceUntilIdle()
            assertTrue(
                viewModel.state.value.people
                    .isEmpty(),
            )
            assertEquals(0, checkNotNull(viewModel.state.value.heatMap).total)
            assertEquals(null, checkNotNull(viewModel.state.value.heatMap).busiest)
        }

    @Test
    fun sharedFolderFactsAndServerFilesAreShown() =
        runTest(dispatcher) {
            val home = session.commands.lists.create(ListDraft("Home"))
            session.commands.tasks.create(home, TaskDraft("Milk"))
            val offline = StatsViewModel(session, clock, TimeZone.UTC)
            val online =
                StatsViewModel(
                    session.copy(files = FolderFiles { FolderFileStats(files = 5, bytes = 2048) }),
                    clock,
                    TimeZone.UTC,
                )
            advanceUntilIdle()
            assertEquals(
                1,
                offline.state.value.facts
                    ?.lists,
            )
            assertEquals(
                1,
                offline.state.value.facts
                    ?.open,
            )
            assertEquals(ServerFiles.Unknown, offline.state.value.files)
            assertEquals(ServerFiles.Known(FolderFileStats(5, 2048)), online.state.value.files)
        }

    @Test
    fun awardsShowOnceAsNewAndTheTaskDetailHasItsStatistics() =
        runTest(dispatcher) {
            val c = session.commands
            val home = c.lists.create(ListDraft("Home"))
            val bath = c.tasks.create(home, TaskDraft("Bath"))
            c.completions.setRecurrence(bath, Recurrence.Floating(7))
            c.completions.complete(bath, clock.now)
            val preferences = ViewPreferences.InMemory()

            val first = StatsViewModel(session, clock, TimeZone.UTC, preferences)
            advanceUntilIdle()
            assertEquals(
                listOf(Award.FIRST_TOGETHER),
                first.state.value.awards
                    .map { it.award },
            )
            assertEquals(
                listOf(Award.FIRST_COMPLETION),
                first.state.value.myAwards
                    .map { it.award },
            )
            val shown = assertNotNull(first.state.value.newAward, "a new award plays the burst")
            first.onCelebrated(shown)
            advanceUntilIdle()
            assertNotNull(first.state.value.newAward, "the second new award gets its own burst")
            first.onCelebrated(requireNotNull(first.state.value.newAward))
            advanceUntilIdle()
            assertNull(first.state.value.newAward)

            val again = StatsViewModel(session, clock, TimeZone.UTC, preferences)
            advanceUntilIdle()
            assertNull(again.state.value.newAward, "this device has shown them")
            assertEquals(2, again.state.value.awards.size + again.state.value.myAwards.size)

            again.onOpenTask(bath)
            advanceUntilIdle()
            val detail = assertNotNull(again.state.value.task)
            assertEquals("Bath", detail.title)
            assertEquals(1, detail.stats.total)
            assertEquals(1, detail.stats.streak.current)
            again.onCloseTask()
            advanceUntilIdle()
            assertNull(again.state.value.task)
        }
}
