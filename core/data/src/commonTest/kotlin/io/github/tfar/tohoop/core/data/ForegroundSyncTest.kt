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
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

// Virtual time (advanceTimeBy, runCurrent) tests timers without waiting; the APIs are still experimental.
@OptIn(ExperimentalCoroutinesApi::class)
class ForegroundSyncTest {
    private val clock = FakeClock()
    private val remote = FakeRemoteStore.withRepository()

    @Test
    fun syncsAtStartAndThenEveryInterval() =
        runTest {
            val coordinator =
                SyncCoordinator(
                    Replica(DeviceId("dev-a"), UserId("alice"), clock),
                    SyncEngine(remote, Compressor.None),
                    StandardTestDispatcher(testScheduler),
                    PowerState { false },
                    clock,
                )
            val job = launch { ForegroundSync(coordinator, 5.minutes).runWhileVisible() }
            runCurrent()
            val afterStart = remote.requestCount
            assertEquals(true, afterStart > 0, "syncs at once")
            advanceTimeBy(5.minutes - 1.seconds)
            assertEquals(afterStart, remote.requestCount, "no sync before the interval ends")
            advanceTimeBy(2.seconds)
            runCurrent()
            assertEquals(true, remote.requestCount > afterStart, "syncs after the interval")
            job.cancel()
        }
}
