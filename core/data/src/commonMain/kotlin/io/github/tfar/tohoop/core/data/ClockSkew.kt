package io.github.tfar.tohoop.core.data

import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** Rules for the clock check against the server (ADR-0027). Pure. */
internal object ClockSkew {
    /** Offsets up to this count as a right clock. */
    val LIMIT: Duration = 10.minutes

    /** The value to store for [offset]: 0 for a right clock, otherwise whole minutes. */
    fun report(offset: Duration): Int = if (offset.absoluteValue <= LIMIT) 0 else offset.inWholeMinutes.toInt()

    /** Write only when the clock turns wrong or right, or the offset moves by more than [LIMIT]. */
    fun shouldWrite(
        stored: Int,
        report: Int,
    ): Boolean = (stored == 0) != (report == 0) || abs(stored - report) > LIMIT.inWholeMinutes
}
