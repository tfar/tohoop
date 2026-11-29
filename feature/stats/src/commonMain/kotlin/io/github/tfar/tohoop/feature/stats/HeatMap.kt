package io.github.tfar.tohoop.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.github.tfar.tohoop.core.model.HeatMapDay
import io.github.tfar.tohoop.core.model.Statistics
import io.github.tfar.tohoop.core.ui.formatMedium
import io.github.tfar.tohoop.core.ui.shortName
import io.github.tfar.tohoop.feature.stats.resources.Res
import io.github.tfar.tohoop.feature.stats.resources.heat_busiest
import io.github.tfar.tohoop.feature.stats.resources.heat_less
import io.github.tfar.tohoop.feature.stats.resources.heat_more
import io.github.tfar.tohoop.feature.stats.resources.heat_summary
import org.jetbrains.compose.resources.stringResource

/**
 * Days as a grid: one column per week, one row per weekday, the newest week on the right.
 * The text summary carries the numbers, so color is never the only carrier (AGENTS.md §8.2).
 */
@Composable
internal fun HeatMap(heatMap: HeatMapUi) {
    val summary =
        stringResource(
            Res.string.heat_summary,
            heatMap.total,
            heatMap.activeDays,
            heatMap.days.count {
                it.date <=
                    heatMap.today
            },
        )
    val busiest = heatMap.busiest?.let { stringResource(Res.string.heat_busiest, it.date.formatMedium(), it.count) }
    val description = listOfNotNull(summary, busiest).joinToString(" ")
    val max = heatMap.days.maxOf { it.count }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(Modifier.clearAndSetSemantics { contentDescription = description }) {
            val cell = min((maxWidth - LABEL_WIDTH) / Statistics.HEAT_MAP_WEEKS - GAP, MAX_CELL)
            Grid(heatMap, max, cell)
        }
        Text(summary, style = MaterialTheme.typography.bodyMedium)
        if (busiest != null) Text(busiest, style = MaterialTheme.typography.bodyMedium)
        Legend()
    }
}

@Composable
private fun Grid(
    heatMap: HeatMapUi,
    max: Int,
    cell: Dp,
) {
    val weeks = heatMap.days.chunked(DAYS_PER_WEEK)
    Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
        // Month names above the first week of each month.
        Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
            Box(Modifier.width(LABEL_WIDTH))
            weeks.forEachIndexed { index, week ->
                val month = week.first().date.month
                // The first column gets a label only if its month also fills the next week, so labels never overlap.
                val starts =
                    if (index ==
                        0
                    ) {
                        weeks
                            .getOrNull(1)
                            ?.first()
                            ?.date
                            ?.month == month
                    } else {
                        weeks[index - 1].first().date.month !=
                            month
                    }
                Box(Modifier.width(cell)) {
                    if (starts) {
                        Text(
                            month.shortName(),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Visible,
                        )
                    }
                }
            }
        }
        for (row in 0 until DAYS_PER_WEEK) {
            Row(horizontalArrangement = Arrangement.spacedBy(GAP), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(LABEL_WIDTH)) {
                    // Every second weekday label keeps the column readable at large font scales.
                    if (row % 2 ==
                        0
                    ) {
                        Text(
                            weeks
                                .first()[row]
                                .date.dayOfWeek
                                .shortName(),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    }
                }
                weeks.forEach { week -> Cell(week[row], heatMap, max, cell) }
            }
        }
    }
}

@Composable
private fun Cell(
    day: HeatMapDay,
    heatMap: HeatMapUi,
    max: Int,
    size: Dp,
) {
    val shape = RoundedCornerShape(3.dp)
    val modifier = Modifier.size(size)
    when {
        day.date > heatMap.today -> {
            Box(modifier)
        }

        day.date == heatMap.today -> {
            Box(
                modifier
                    .background(
                        levelColor(level(day.count, max)),
                        shape,
                    ).border(1.dp, MaterialTheme.colorScheme.onSurface, shape),
            )
        }

        else -> {
            Box(modifier.background(levelColor(level(day.count, max)), shape))
        }
    }
}

@Composable
private fun Legend() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(Res.string.heat_less), style = MaterialTheme.typography.labelSmall)
        for (level in 0..LEVELS) {
            Box(Modifier.size(12.dp).background(levelColor(level), RoundedCornerShape(3.dp)))
        }
        Text(stringResource(Res.string.heat_more), style = MaterialTheme.typography.labelSmall)
    }
}

/** 0 for no occurrence, else 1 to [LEVELS], relative to the busiest day. */
internal fun level(
    count: Int,
    max: Int,
): Int =
    when {
        count <= 0 || max <= 0 -> 0
        else -> ((count * LEVELS + max - 1) / max).coerceIn(1, LEVELS)
    }

@Composable
private fun levelColor(level: Int): Color =
    if (level == 0) {
        MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = level.toFloat() / LEVELS)
    }

private const val LEVELS = 4
private const val DAYS_PER_WEEK = 7
private val GAP = 3.dp
private val LABEL_WIDTH = 32.dp
private val MAX_CELL = 28.dp
