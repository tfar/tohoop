package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.Compressor
import io.github.tfar.tohoop.core.sync.Replica
import io.github.tfar.tohoop.core.sync.SyncEngine
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

// Virtual time (advanceTimeBy, runCurrent) tests timers without waiting; the APIs are still experimental.
@OptIn(ExperimentalCoroutinesApi::class)
class ForegroundSyncTest {
    private val clock = FakeClock()
    private val remote = FakeRemoteStore.withRepository()
    private val settings = DeviceSettings.InMemory()
    private var onBattery = false

    private fun TestScope.coordinator() =
        SyncCoordinator(
            Replica(DeviceId("dev-a"), UserId("alice"), clock),
            SyncEngine(remote, Compressor.None),
            StandardTestDispatcher(testScheduler),
            object : PowerState {
                override fun isPowerSaveMode() = false

                override fun isOnBattery() = onBattery
            },
            clock,
            settings = settings,
        )

    @Test
    fun syncsAtStartAndThenOnTheTimerOfTheSetting() =
        runTest {
            val job = launch { ForegroundSync(coordinator(), settings).runWhileVisible() }
            runCurrent()
            val afterStart = remote.requestCount
            assertTrue(afterStart > 0, "syncs at once")
            advanceTimeBy(5.minutes - 1.seconds)
            assertEquals(afterStart, remote.requestCount, "no sync before NORMAL's 5 minutes end")
            advanceTimeBy(2.seconds)
            runCurrent()
            assertTrue(remote.requestCount > afterStart, "syncs after the interval")
            job.cancel()
        }

    @Test
    fun aChangedFrequencyTakesEffectAtOnce() =
        runTest {
            val job = launch { ForegroundSync(coordinator(), settings).runWhileVisible() }
            runCurrent()
            settings.setSyncFrequency(SyncFrequency.OFTEN)
            runCurrent()
            val before = remote.requestCount
            advanceTimeBy(1.minutes + 1.seconds)
            runCurrent()
            assertTrue(remote.requestCount > before, "OFTEN syncs every minute")
            settings.setSyncFrequency(SyncFrequency.MANUAL)
            runCurrent()
            val manual = remote.requestCount
            advanceTimeBy(5.hours)
            assertEquals(manual, remote.requestCount, "MANUAL has no timer")
            job.cancel()
        }

    @Test
    fun appStartSyncsOnBatteryButTheTimerWaitsForTheCharger() =
        runTest {
            onBattery = true
            val coordinator = coordinator()
            val job = launch { ForegroundSync(coordinator, settings).runWhileVisible() }
            runCurrent()
            val afterStart = remote.requestCount
            assertTrue(afterStart > 0, "app start runs on battery")
            advanceTimeBy(5.minutes + 1.seconds)
            runCurrent()
            assertEquals(afterStart, remote.requestCount)
            assertEquals(SyncOutcome.SkippedOnBattery, coordinator.lastOutcome.value)
            onBattery = false
            advanceTimeBy(5.minutes)
            runCurrent()
            assertTrue(remote.requestCount > afterStart, "the timer runs again on the charger")
            job.cancel()
        }
}
