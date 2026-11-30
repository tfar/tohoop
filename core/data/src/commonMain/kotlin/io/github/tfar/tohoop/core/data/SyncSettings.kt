package io.github.tfar.tohoop.core.data

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * How often the app syncs on its own. A device setting. Android runs background work at
 * most every 15 minutes. Null means no timer.
 */
public enum class SyncFrequency(
    public val whileOpen: Duration?,
    public val inBackground: Duration?,
) {
    OFTEN(1.minutes, 15.minutes),
    NORMAL(5.minutes, 30.minutes),
    RARELY(15.minutes, 4.hours),

    /**
     * Learns when the household is busy (ADR-0024). [whileOpen] is the start value before a
     * profile exists; [inBackground] is the period of the Android worker, which syncs only when
     * the learned interval has passed. See [SmartSync].
     */
    SMART(5.minutes, 15.minutes),

    /** Only app start, "Sync now" and local changes. */
    MANUAL(null, null),
}

/** How long the app waits after a local change before it sends it. Changes in this time go up together. */
public enum class SendDelay(
    public val duration: Duration,
) {
    SECONDS_10(10.seconds),
    SECONDS_30(30.seconds),
    MINUTE_1(1.minutes),
    MINUTES_5(5.minutes),
}
