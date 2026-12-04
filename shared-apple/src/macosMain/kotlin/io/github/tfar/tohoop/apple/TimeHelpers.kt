package io.github.tfar.tohoop.apple

/** Seconds since 1970 of an instant, for SwiftUI dates (ADR-0053). */
public fun instantSeconds(instant: kotlin.time.Instant): Long = instant.epochSeconds

/** The instant of [seconds] since 1970. */
public fun instantOf(seconds: Long): kotlin.time.Instant = kotlin.time.Instant.fromEpochSeconds(seconds)

/** The length of a timed stretch in whole minutes, up to now while it runs (ADR-0053). */
public fun timeEntryMinutes(entry: io.github.tfar.tohoop.core.model.TimeEntry): Long =
    entry
        .length(
            kotlin.time.Clock.System
                .now(),
        ).inWholeMinutes

/** The color key of a person's avatar, for SwiftUI. */
public fun personColorName(person: io.github.tfar.tohoop.core.model.PersonLabel): String? = person.color?.key
