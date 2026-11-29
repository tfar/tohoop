package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.DeviceId
import kotlin.time.Clock

/**
 * Hybrid logical clock timestamp (ADR-0002). The triple gives a total order over all
 * operations of all devices.
 *
 * The text form `<16-digit wall millis>-<4-digit counter>-<device id>` sorts in the same
 * order as [compareTo].
 */
public data class Hlc(
    val wallMillis: Long,
    val counter: Int,
    val node: DeviceId,
) : Comparable<Hlc> {
    init {
        require(wallMillis in 0..MAX_WALL_MILLIS) { "Wall time out of range: $wallMillis" }
        require(counter in 0..MAX_COUNTER) { "Counter out of range: $counter" }
        require(node.isValid) { "Invalid device id: '${node.value}'" }
    }

    override fun compareTo(other: Hlc): Int =
        compareValuesBy(this, other, {
            it.wallMillis
        }, { it.counter }, { it.node.value })

    public fun encode(): String =
        wallMillis.toString().padStart(
            WALL_DIGITS,
            '0',
        ) + SEPARATOR + counter.toString().padStart(COUNTER_DIGITS, '0') +
            SEPARATOR + node.value

    override fun toString(): String = encode()

    public companion object {
        private const val WALL_DIGITS = 16
        private const val COUNTER_DIGITS = 4
        private const val SEPARATOR = '-'
        private const val PART_COUNT = 3
        internal const val MAX_WALL_MILLIS = 9_999_999_999_999_999L
        internal const val MAX_COUNTER = 9_999

        /** Parses the text form. Returns null for malformed input; remote data is untrusted. */
        public fun parse(text: String): Hlc? {
            val parts = text.split(SEPARATOR, limit = PART_COUNT)
            val wellFormed =
                parts.size == PART_COUNT &&
                    parts[0].length == WALL_DIGITS &&
                    parts[1].length == COUNTER_DIGITS &&
                    parts[0].all(Char::isDigit) &&
                    parts[1].all(Char::isDigit) &&
                    DeviceId(parts[2]).isValid
            return if (wellFormed) Hlc(parts[0].toLong(), parts[1].toInt(), DeviceId(parts[2])) else null
        }
    }
}

/**
 * Issues strictly increasing [Hlc]s for one device. Not thread-safe: confine it to one
 * coroutine or thread.
 */
public class HlcClock(
    private val node: DeviceId,
    private val wallClock: Clock,
    last: Hlc? = null,
) {
    private var last: Hlc = last ?: Hlc(0, 0, node)

    /** The newest timestamp this clock issued or observed. Persist it to survive restarts. */
    public val latest: Hlc get() = last

    /** Returns a new timestamp for a local event. */
    public fun now(): Hlc {
        val wall = wallClock.now().toEpochMilliseconds()
        last =
            when {
                wall > last.wallMillis -> Hlc(wall, 0, node)

                last.counter < Hlc.MAX_COUNTER -> Hlc(last.wallMillis, last.counter + 1, node)

                // Counter overflow within one millisecond: move the logical wall time forward.
                else -> Hlc(last.wallMillis + 1, 0, node)
            }
        return last
    }

    /** Moves the clock past [remote], so that the next local event orders after it. */
    public fun observe(remote: Hlc) {
        val remoteIsNewer =
            remote.wallMillis > last.wallMillis ||
                (remote.wallMillis == last.wallMillis && remote.counter > last.counter)
        if (remoteIsNewer) last = Hlc(remote.wallMillis, remote.counter, node)
    }
}
