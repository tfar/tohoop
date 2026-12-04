package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.TimePickDialog
import io.github.tfar.tohoop.core.ui.clockText
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.ic_check
import io.github.tfar.tohoop.core.ui.resources.ic_pause
import io.github.tfar.tohoop.core.ui.resources.ic_play_arrow
import io.github.tfar.tohoop.core.ui.resources.ic_timer
import io.github.tfar.tohoop.core.ui.resources.timer_finish
import io.github.tfar.tohoop.core.ui.resources.timer_fix
import io.github.tfar.tohoop.core.ui.resources.timer_pause
import io.github.tfar.tohoop.core.ui.resources.timer_paused
import io.github.tfar.tohoop.core.ui.resources.timer_resume
import io.github.tfar.tohoop.core.ui.resources.timer_set
import io.github.tfar.tohoop.core.ui.resources.timer_still_running
import io.github.tfar.tohoop.core.ui.resources.timer_stopped_at
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * My running or paused timer at the bottom of the app (ADR-0053 rule 1): the chore, its time,
 * Pause or Resume, and Finish. After 4 hours it asks "Still at it?" with Fix time (rule 2).
 * Shows nothing without a timer. It ends above the system navigation bar.
 */
@Composable
public fun TimerBar(viewModel: TimerViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val current = state.timer ?: return
    var now by remember { mutableStateOf(Clock.System.now()) }
    // The clock counts each second while running; paused, it stands still.
    LaunchedEffect(current.runningSince) {
        while (current.runningSince != null) {
            now = Clock.System.now()
            delay(1.seconds)
        }
    }
    var fixing by remember { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, tonalElevation = 3.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                ).padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            if (current.stillRunning) StillRunning { fixing = true }
            TimerRow(current, now, viewModel)
        }
    }
    if (fixing) {
        FixDialog(current, onDismiss = { fixing = false }) {
            fixing = false
            viewModel.onStoppedAt(it)
        }
    }
}

@Composable
private fun StillRunning(onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(Res.string.timer_still_running),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onFix) { Text(stringResource(Res.string.timer_fix)) }
    }
}

@Composable
private fun TimerRow(
    current: TimerUi,
    now: Instant,
    viewModel: TimerViewModel,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(painterResource(Res.drawable.ic_timer), contentDescription = null)
        Column(Modifier.weight(1f)) {
            Text(
                current.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val time = clockText(current.elapsed(now))
            Text(
                if (current.runningSince == null) "$time · ${stringResource(Res.string.timer_paused)}" else time,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (current.runningSince != null) {
            IconAction(Res.drawable.ic_pause, stringResource(Res.string.timer_pause), viewModel::onPause)
        } else {
            IconAction(Res.drawable.ic_play_arrow, stringResource(Res.string.timer_resume), viewModel::onResume)
        }
        FilledTonalButton(onClick = viewModel::onFinish) {
            Icon(painterResource(Res.drawable.ic_check), contentDescription = null)
            Text(stringResource(Res.string.timer_finish), modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** "When did you stop?": the running stretch ends on the day it started (ADR-0053 rule 2). */
@Composable
private fun FixDialog(
    current: TimerUi,
    onDismiss: () -> Unit,
    onPick: (Instant) -> Unit,
) {
    val zone = TimeZone.currentSystemDefault()
    val since = current.runningSince ?: Clock.System.now()
    TimePickDialog(
        title = stringResource(Res.string.timer_stopped_at),
        confirm = stringResource(Res.string.timer_set),
        initial = since.toLocalDateTime(zone).time,
        onDismiss = onDismiss,
    ) { time ->
        onPick(
            since
                .toLocalDateTime(zone)
                .date
                .atTime(time)
                .toInstant(zone),
        )
    }
}
