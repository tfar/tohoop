package io.github.tfar.tohoop.core.ui

import androidx.compose.runtime.Composable
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.clock_ahead
import io.github.tfar.tohoop.core.ui.resources.clock_behind
import io.github.tfar.tohoop.core.ui.resources.clock_hours_one
import io.github.tfar.tohoop.core.ui.resources.clock_hours_other
import io.github.tfar.tohoop.core.ui.resources.clock_minutes_one
import io.github.tfar.tohoop.core.ui.resources.clock_minutes_other
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs

/** "about 3 hours ahead" or "about 25 minutes behind" for a clock offset (ADR-0027). */
@Composable
public fun clockOffsetText(minutes: Int): String {
    val size = abs(minutes)
    val amount =
        if (size >= MINUTES_PER_HOUR) {
            countText(
                (size + MINUTES_PER_HOUR / 2) / MINUTES_PER_HOUR,
                Res.string.clock_hours_one,
                Res.string.clock_hours_other,
            )
        } else {
            countText(size, Res.string.clock_minutes_one, Res.string.clock_minutes_other)
        }
    return stringResource(if (minutes > 0) Res.string.clock_ahead else Res.string.clock_behind, amount)
}

private const val MINUTES_PER_HOUR = 60
