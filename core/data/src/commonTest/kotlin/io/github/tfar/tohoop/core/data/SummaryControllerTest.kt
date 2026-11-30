package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.DueSummary
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class SummaryControllerTest {
    private class RecordingNotifier : SummaryNotifier {
        val shown = mutableListOf<DueSummary>()
        var cancels = 0

        override suspend fun show(summary: DueSummary) {
            shown += summary
        }

        override suspend fun cancel() {
            cancels++
        }

        val badges = mutableListOf<Int>()

        override suspend fun badge(count: Int) {
            badges += count
        }
    }

    // 2026-11-28 17:00 UTC is 18:00 in Berlin: the default summary time.
    private val clock = FakeClock(Instant.parse("2026-11-28T17:00:00Z"))
    private val berlin = TimeZone.of("Europe/Berlin")
    private var nextId = 0
    private val notifier = RecordingNotifier()

    private fun TestScope.session() =
        inMemorySession(FakeRemoteStore.withRepository(), clock, StandardTestDispatcher(testScheduler), {
            "id${++nextId}"
        }, UserId("anna"))

    private suspend fun SessionState.Connected.dueTask(notify: Boolean): ListId {
        val list = commands.lists.create(ListDraft("Bath", kind = ListKind.HOUSEHOLD))
        commands.notifications.setListNotify(list, notify)
        val task = commands.tasks.create(list, TaskDraft("Wipe sink"))
        commands.completions.setRecurrence(task, Recurrence.Floating(1))
        commands.completions.complete(task, clock.now - 2.days)
        return list
    }

    @Test
    fun showsOnceAtTheSummaryTimeAndNotAgainForTheSameContent() =
        runTest {
            val session = session()
            session.dueTask(notify = true)
            val controller = SummaryController(session, notifier, clock) { berlin }
            clock.now -= 1.hours // 17:00 local: too early
            controller.refresh()
            assertEquals(0, notifier.shown.size)
            clock.now += 1.hours
            controller.refresh()
            controller.refresh()
            assertEquals(
                listOf("Wipe sink"),
                notifier.shown
                    .single()
                    .tasks
                    .map { it.title },
            )
        }

    @Test
    fun severalFoldersShowOneCombinedSummary() =
        runTest {
            val family = session().let { it.copy(account = it.account.copy(repoName = "Family")) }
            val flat = session().let { it.copy(account = it.account.copy(repoName = "Flat share", localId = "flat")) }
            family.dueTask(notify = true)
            flat.dueTask(notify = true)
            flat.commands.notifications.setMySummaryTime(LocalTime(20, 0))
            val controller = SummaryController({ listOf(family, flat) }, notifier, clock) { berlin }
            controller.refresh() // 18:00: only the family summary is due
            assertEquals(
                listOf("Family · Bath"),
                notifier.shown
                    .last()
                    .tasks
                    .map { it.listName },
            )
            clock.now += 2.hours
            controller.refresh()
            assertEquals(
                listOf("Family · Bath", "Flat share · Bath"),
                notifier.shown
                    .last()
                    .tasks
                    .map { it.listName },
            )
            clock.now -= 3.hours
            assertEquals(Instant.parse("2026-11-28T17:00:00Z"), controller.nextTrigger(), "the earliest summary time")
        }

    @Test
    fun dismissalOnAnotherDeviceClosesTheSummary() =
        runTest {
            val session = session()
            session.dueTask(notify = true)
            val controller = SummaryController(session, notifier, clock) { berlin }
            controller.refresh()
            // The same user dismissed on another device; the field arrives by sync.
            session.commands.notifications.dismissSummary(LocalDate(2026, 11, 28))
            controller.refresh()
            assertTrue(notifier.cancels > 0)
            assertEquals(1, notifier.shown.size)
        }

    @Test
    fun personalOverrideAndTimeAreRespected() =
        runTest {
            val session = session()
            val list = session.dueTask(notify = false)
            val controller = SummaryController(session, notifier, clock) { berlin }
            controller.refresh()
            assertEquals(0, notifier.shown.size)
            session.commands.notifications.setMyOverride(list, true)
            session.commands.notifications.setMySummaryTime(LocalTime(19, 0))
            controller.refresh()
            assertEquals(0, notifier.shown.size) // 18:00 local is before 19:00
            assertEquals(Instant.parse("2026-11-28T18:00:00Z"), controller.nextTrigger())
            clock.now += 1.hours
            controller.refresh()
            assertEquals(1, notifier.shown.size)
        }

    @Test
    fun completingTheLastDueTaskClosesTheSummary() =
        runTest {
            val session = session()
            session.dueTask(notify = true)
            val controller = SummaryController(session, notifier, clock) { berlin }
            controller.refresh()
            val task =
                session.coordinator.view.value.tasks.keys
                    .single()
            session.commands.completions.complete(task)
            controller.refresh()
            assertTrue(notifier.cancels > 0)
        }

    @Test
    fun theBadgeCountsDueTasksAllDayAndOnlyReportsChanges() =
        runTest {
            val session = session()
            session.dueTask(notify = true)
            val controller = SummaryController(session, notifier, clock) { berlin }
            clock.now -= 3.hours // 15:00 local: before the summary time
            controller.refresh()
            controller.refresh()
            assertEquals(listOf(1), notifier.badges, "the badge shows before the summary, once")
            assertEquals(0, notifier.shown.size)

            val task =
                session.coordinator.view.value.tasks.keys
                    .single()
            session.commands.completions.complete(task)
            controller.refresh()
            assertEquals(listOf(1, 0), notifier.badges, "done: the badge goes away")
        }
}
