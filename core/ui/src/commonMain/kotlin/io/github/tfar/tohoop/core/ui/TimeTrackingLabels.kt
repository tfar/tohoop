package io.github.tfar.tohoop.core.ui

import androidx.compose.runtime.Composable
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.time_hours
import io.github.tfar.tohoop.core.ui.resources.time_minutes
import io.github.tfar.tohoop.core.ui.resources.time_under_minute
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration

/** A tracked time in words: "45 min" or "1 h 5 min" (ADR-0053). */
@Composable
public fun durationText(duration: Duration): String {
    val minutes = duration.inWholeMinutes
    return when {
        minutes < 1 -> {
            stringResource(Res.string.time_under_minute)
        }

        minutes < MINUTES_PER_HOUR -> {
            stringResource(Res.string.time_minutes, minutes.toInt())
        }

        else -> {
            stringResource(
                Res.string.time_hours,
                (minutes / MINUTES_PER_HOUR).toInt(),
                (minutes % MINUTES_PER_HOUR).toInt(),
            )
        }
    }
}

/** A running timer as a clock: "12:34" or "1:02:03". Digits only, the same in every language. */
public fun clockText(duration: Duration): String {
    val seconds = duration.inWholeSeconds.coerceAtLeast(0)
    val h = seconds / SECONDS_PER_HOUR
    val m = (seconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
    val s = seconds % SECONDS_PER_MINUTE
    val mm = m.toString().padStart(2, '0')
    val ss = s.toString().padStart(2, '0')
    return if (h > 0) "$h:$mm:$ss" else "$m:$ss"
}

private const val MINUTES_PER_HOUR = 60
private const val SECONDS_PER_MINUTE = 60
private const val SECONDS_PER_HOUR = 3600
