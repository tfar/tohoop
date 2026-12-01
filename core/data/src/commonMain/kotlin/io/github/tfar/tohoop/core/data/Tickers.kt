package io.github.tfar.tohoop.core.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Emits [clock]'s time now and then once a minute. Screens use it to update what depends on
 * the time, for example when a repeating task becomes due.
 */
public fun minuteTicker(clock: Clock): Flow<Instant> =
    flow {
        while (true) {
            emit(clock.now())
            delay(1.minutes)
        }
    }
