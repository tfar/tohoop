package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.TimeTracking
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** Start, pause, resume, finish and fix of the chore time tracker (ADR-0053). */
class TimeCommandsTest {
    private val clock = FakeClock()
    private var nextId = 0

    private fun TestScope.session() =
        inMemorySession(
            FakeRemoteStore.withRepository(),
            clock,
            StandardTestDispatcher(testScheduler),
            { "id${++nextId}" },
        )

    private fun SessionState.Connected.view() = coordinator.view.value

    private fun SessionState.Connected.timer() =
        TimeTracking.timer(view().tasks.values, view().completions, account.userId, clock.now())

    @Test
    fun pauseResumeAndFinishTimeAChoreAndCompleteIt() =
        runTest {
            val session = session()
            val home = session.commands.lists.create(ListDraft("Home"))
            val dishes = session.commands.tasks.create(home, TaskDraft("Dishes"))
            session.commands.completions.setRecurrence(dishes, Recurrence.Floating(1))
            val time = session.commands.time
            time.start(dishes, clock.now())
            clock.advance(10.minutes)
            time.pause(clock.now())
            clock.advance(30.minutes)
            assertEquals(10.minutes, session.timer()?.elapsed, "a paused timer keeps its time")
            assertNull(session.timer()?.running)
            time.start(dishes, clock.now())
            clock.advance(5.minutes)
            assertEquals(15.minutes, session.timer()?.elapsed)
            time.finish(dishes, clock.now())
            val log =
                session
                    .view()
                    .tasks
                    .getValue(dishes)
                    .timeLog
            assertEquals(listOf(10.minutes, 5.minutes), log.map { it.length(clock.now()) })
            assertEquals(1, session.view().completions.count { it.taskId == dishes })
            assertNull(session.timer(), "a finished chore has no timer")
        }

    @Test
    fun startingAnotherTaskStopsTheFirstAndFinishingAOneTimeTaskChecksIt() =
        runTest {
            val session = session()
            val home = session.commands.lists.create(ListDraft("Home"))
            val dishes = session.commands.tasks.create(home, TaskDraft("Dishes"))
            val windows = session.commands.tasks.create(home, TaskDraft("Windows"))
            session.commands.time.start(dishes, clock.now())
            clock.advance(7.minutes)
            session.commands.time.start(windows, clock.now())
            assertTrue(
                session
                    .view()
                    .tasks
                    .getValue(dishes)
                    .timeLog
                    .all { it.end != null },
            )
            assertEquals(windows, session.timer()?.task?.id)
            clock.advance(3.minutes)
            session.commands.time.finish(windows, clock.now())
            assertTrue(
                session
                    .view()
                    .tasks
                    .getValue(windows)
                    .done,
            )
        }

    @Test
    fun aFixedStretchReplacesTheOldOneAndCanBeDeleted() =
        runTest {
            val session = session()
            val home = session.commands.lists.create(ListDraft("Home"))
            val dishes = session.commands.tasks.create(home, TaskDraft("Dishes"))
            val start = clock.now()
            session.commands.time.start(dishes, start)
            clock.advance(300.minutes)
            assertTrue(session.timer()?.stillRunning == true, "over 4 hours: maybe forgotten")
            val entry =
                session
                    .view()
                    .tasks
                    .getValue(dishes)
                    .timeLog
                    .single()
            session.commands.time.fix(dishes, entry, start, start + 20.minutes)
            val fixed =
                session
                    .view()
                    .tasks
                    .getValue(dishes)
                    .timeLog
                    .single()
            assertEquals(20.minutes, fixed.length(clock.now()))
            session.commands.time.delete(dishes, fixed)
            assertTrue(
                session
                    .view()
                    .tasks
                    .getValue(dishes)
                    .timeLog
                    .isEmpty(),
            )
        }

    @Test
    fun compareTimeIsSharedAndTheBehindReminderIsPersonal() =
        runTest {
            val session = session()
            val home = session.commands.lists.create(ListDraft("Home"))
            val shop = session.commands.lists.create(ListDraft("Shop"))
            session.commands.time.setCompareTime(true)
            assertTrue(
                listOf(home, shop).all {
                    session
                        .view()
                        .lists
                        .getValue(it)
                        .compareTime
                },
            )
            assertTrue(session.view().notificationSettings[session.account.userId]?.behindReminder ?: true)
            session.commands.time.setBehindReminder(false)
            assertFalse(
                session
                    .view()
                    .notificationSettings
                    .getValue(session.account.userId)
                    .behindReminder,
            )
        }
}
