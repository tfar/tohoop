package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.testing.FakeClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class HlcTest {
    @Test
    fun textFormRoundTrips() {
        val value = hlc(1_764_324_000_000, 7, "dev_a-1")
        assertEquals("0001764324000000-0007-dev_a-1", value.encode())
        assertEquals(value, Hlc.parse(value.encode()))
    }

    @Test
    fun textOrderMatchesClockOrder() {
        val values = listOf(hlc(5, 0, "b"), hlc(5, 1, "a"), hlc(40, 0, "a"), hlc(5, 0, "a"), hlc(1_000_000, 9999, "z"))
        assertEquals(values.sorted().map { it.encode() }, values.map { it.encode() }.sorted())
    }

    @Test
    fun parseRejectsMalformedInput() {
        listOf(
            "",
            "1-2-a",
            "0001764324000000-0007-",
            "0001764324000000-000x-dev",
            "0001764324000000-0007-bad/id",
            "x001764324000000-0007-dev",
        ).forEach { assertNull(Hlc.parse(it), "expected null for '$it'") }
    }

    @Test
    fun localEventsIncreaseStrictly() {
        val clock = FakeClock()
        val hlcClock = HlcClock(device("dev_a"), clock)
        val first = hlcClock.now()
        val second = hlcClock.now() // same wall time
        clock.advance()
        val third = hlcClock.now()
        assertTrue(first < second && second < third)
        assertEquals(1, second.counter)
        assertEquals(0, third.counter)
    }

    @Test
    fun clockGoingBackwardsStillIncreases() {
        val clock = FakeClock()
        val hlcClock = HlcClock(device("dev_a"), clock)
        val before = hlcClock.now()
        clock.now -= 60.seconds
        assertTrue(hlcClock.now() > before)
    }

    @Test
    fun observedRemoteTimeOrdersBeforeNextLocalEvent() {
        val clock = FakeClock()
        val hlcClock = HlcClock(device("dev_a"), clock)
        val remote = Hlc(clock.now().toEpochMilliseconds() + 60_000, 3, device("dev_z"))
        hlcClock.observe(remote)
        assertTrue(hlcClock.now() > remote)
    }

    @Test
    fun counterOverflowMovesWallTimeForward() {
        val clock = FakeClock()
        val start = Hlc(clock.now().toEpochMilliseconds(), Hlc.MAX_COUNTER, device("dev_a"))
        val next = HlcClock(device("dev_a"), clock, last = start).now()
        assertEquals(start.wallMillis + 1, next.wallMillis)
        assertEquals(0, next.counter)
    }
}
