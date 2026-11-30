package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.sync.ServerClock
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** ADR-0027: each device measures its clock against the server and stores the offset. */
class ClockSkewTest {
    @Test
    fun smallOffsetsCountAsRight() {
        assertEquals(0, ClockSkew.report(9.minutes))
        assertEquals(0, ClockSkew.report(-10.minutes))
        assertEquals(180, ClockSkew.report(3.hours))
        assertEquals(-25, ClockSkew.report(-25.minutes))
    }

    @Test
    fun writesOnlyOnRealChanges() {
        assertTrue(ClockSkew.shouldWrite(stored = 0, report = 180), "turns wrong")
        assertTrue(ClockSkew.shouldWrite(stored = 180, report = 0), "turns right")
        assertFalse(ClockSkew.shouldWrite(stored = 180, report = 185), "the same offset, a bit later")
        assertTrue(ClockSkew.shouldWrite(stored = 180, report = 240))
        assertFalse(ClockSkew.shouldWrite(stored = 0, report = 0))
    }

    @Test
    fun aSyncStoresTheOffsetInTheDeviceRecordAndClearsIt() =
        runTest {
            val clock = FakeClock()
            val remote = FakeRemoteStore.withRepository()
            val session =
                inMemorySession(
                    remote,
                    clock,
                    StandardTestDispatcher(testScheduler),
                    { "x" },
                    device = DeviceId("dev-a"),
                )

            fun offset() =
                session.coordinator.view.value.devices[DeviceId("dev-a")]
                    ?.clockOffsetMinutes

            remote.serverClock = ServerClock(server = clock.now - 3.hours, receivedAt = clock.now)
            session.coordinator.sync(SyncTrigger.MANUAL)
            assertEquals(180, offset(), "this clock is 3 hours ahead of the server")

            session.coordinator.sync(SyncTrigger.MANUAL)
            assertEquals(180, offset())
            assertTrue(session.coordinator.undoable.value == null, "no undo for the clock check")

            remote.serverClock = ServerClock(server = clock.now, receivedAt = clock.now)
            session.coordinator.sync(SyncTrigger.MANUAL)
            assertEquals(0, offset(), "fixed: the warning goes away")
        }
}
