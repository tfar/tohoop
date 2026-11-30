package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Smart sync learns from the changes of other devices (ADR-0024). */
class SmartSyncTest {
    // Monday 2026-11-30 20:30 UTC: a weekday evening.
    private val clock = FakeClock(Instant.parse("2026-11-30T20:30:00Z"))
    private val remote = FakeRemoteStore.withRepository()
    private var nextId = 0

    private fun TestScope.device(name: String) =
        inMemorySession(
            remote,
            clock,
            StandardTestDispatcher(testScheduler),
            { "id${++nextId}" },
            UserId("user-$name"),
            DeviceId("dev-$name"),
        )

    /** [session] adds 12 tasks between 20:00 and 21:00 on each of the last 21 evenings. */
    private suspend fun busyEvenings(session: SessionState.Connected) {
        val end = clock.now
        clock.now = end - 22.days
        val list = session.commands.lists.create(ListDraft("Shop"))
        // Oldest first: the hybrid logical clock never goes back in time.
        for (daysAgo in 21 downTo 1) {
            repeat(CHANGES_PER_EVENING) { slot ->
                clock.now = end - daysAgo.days - 30.minutes + (slot * 5).minutes
                session.commands.tasks.create(list, TaskDraft("Item $daysAgo-$slot"))
            }
        }
        clock.now = end
        session.coordinator.sync(SyncTrigger.MANUAL)
    }

    @Test
    fun onlyChangesOfOtherDevicesCount() =
        runTest {
            val mine = device("a")
            busyEvenings(mine)
            val smart = SmartSync({ listOf(mine) }, DeviceSettings.InMemory(), clock) { TimeZone.UTC }
            assertFalse(smart.profile().hasEnoughHistory, "my own changes do not count")
            assertEquals(SyncFrequency.NORMAL.whileOpen, smart.foregroundInterval())
        }

    @Test
    fun busyTimesOfOthersShortenTheInterval() =
        runTest {
            val other = device("b")
            busyEvenings(other)
            val mine = device("a")
            mine.coordinator.sync(SyncTrigger.MANUAL)
            val smart = SmartSync({ listOf(mine) }, DeviceSettings.InMemory(), clock) { TimeZone.UTC }
            val profile = smart.profile()
            assertTrue(profile.hasEnoughHistory)
            assertTrue(smart.foregroundInterval() < 15.minutes, "was ${smart.foregroundInterval()}")

            clock.now += 8.hours // 04:30: nobody works then
            assertEquals(15.minutes, smart.foregroundInterval())
        }

    @Test
    fun backgroundSyncRunsWhenTheIntervalHasPassed() =
        runTest {
            val mine = device("a")
            val settings = DeviceSettings.InMemory()
            val smart = SmartSync({ listOf(mine) }, settings, clock) { TimeZone.UTC }
            assertTrue(smart.backgroundSyncDue(), "never synced in the background")
            smart.markBackgroundSync()
            clock.now += 15.minutes
            assertFalse(smart.backgroundSyncDue(), "no history: the Normal preset, 30 minutes")
            clock.now += 15.minutes
            assertTrue(smart.backgroundSyncDue())
        }

    private companion object {
        /** About 2 changes per hour in the 20–24 day part: busy enough for a short interval. */
        const val CHANGES_PER_EVENING = 12
    }
}
