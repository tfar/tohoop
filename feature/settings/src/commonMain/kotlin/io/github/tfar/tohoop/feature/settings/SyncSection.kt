package io.github.tfar.tohoop.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.data.SendDelay
import io.github.tfar.tohoop.core.data.SyncFrequency
import io.github.tfar.tohoop.feature.settings.resources.Res
import io.github.tfar.tohoop.feature.settings.resources.on_battery
import io.github.tfar.tohoop.feature.settings.resources.on_battery_detail
import io.github.tfar.tohoop.feature.settings.resources.send_delay
import io.github.tfar.tohoop.feature.settings.resources.send_delay_10s
import io.github.tfar.tohoop.feature.settings.resources.send_delay_1min
import io.github.tfar.tohoop.feature.settings.resources.send_delay_30s
import io.github.tfar.tohoop.feature.settings.resources.send_delay_5min
import io.github.tfar.tohoop.feature.settings.resources.send_delay_detail
import io.github.tfar.tohoop.feature.settings.resources.sync_frequency
import io.github.tfar.tohoop.feature.settings.resources.sync_manual
import io.github.tfar.tohoop.feature.settings.resources.sync_manual_detail
import io.github.tfar.tohoop.feature.settings.resources.sync_normal
import io.github.tfar.tohoop.feature.settings.resources.sync_normal_detail
import io.github.tfar.tohoop.feature.settings.resources.sync_often
import io.github.tfar.tohoop.feature.settings.resources.sync_often_detail
import io.github.tfar.tohoop.feature.settings.resources.sync_rarely
import io.github.tfar.tohoop.feature.settings.resources.sync_rarely_detail
import io.github.tfar.tohoop.feature.settings.resources.sync_smart
import io.github.tfar.tohoop.feature.settings.resources.sync_smart_detail
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val FREQUENCY_TEXT: Map<SyncFrequency, Pair<StringResource, StringResource>> =
    mapOf(
        SyncFrequency.OFTEN to (Res.string.sync_often to Res.string.sync_often_detail),
        SyncFrequency.NORMAL to (Res.string.sync_normal to Res.string.sync_normal_detail),
        SyncFrequency.RARELY to (Res.string.sync_rarely to Res.string.sync_rarely_detail),
        SyncFrequency.SMART to (Res.string.sync_smart to Res.string.sync_smart_detail),
        SyncFrequency.MANUAL to (Res.string.sync_manual to Res.string.sync_manual_detail),
    )

private val DELAY_TEXT: Map<SendDelay, StringResource> =
    mapOf(
        SendDelay.SECONDS_10 to Res.string.send_delay_10s,
        SendDelay.SECONDS_30 to Res.string.send_delay_30s,
        SendDelay.MINUTE_1 to Res.string.send_delay_1min,
        SendDelay.MINUTES_5 to Res.string.send_delay_5min,
    )

/** Sync timer, battery rule and send delay. The cleanup switch follows in the same section. */
@Composable
internal fun SyncSection(
    sync: SyncSettingsUi,
    viewModel: SettingsViewModel,
) {
    ChoiceGroup(Res.string.sync_frequency, null) {
        SyncFrequency.entries.forEach { frequency ->
            val (label, detail) = FREQUENCY_TEXT.getValue(frequency)
            ChoiceRow(label, detail, sync.frequency == frequency) { viewModel.onSyncFrequency(frequency) }
        }
    }
    SwitchRow(Res.string.on_battery, Res.string.on_battery_detail, sync.onBatteryOnlyOnDemand) {
        viewModel.onBatteryOnlyOnDemand(it)
    }
    ChoiceGroup(Res.string.send_delay, Res.string.send_delay_detail) {
        SendDelay.entries.forEach { delay ->
            ChoiceRow(DELAY_TEXT.getValue(delay), null, sync.sendDelay == delay) { viewModel.onSendDelay(delay) }
        }
    }
}

@Composable
private fun ChoiceGroup(
    title: StringResource,
    detail: StringResource?,
    content: @Composable () -> Unit,
) {
    Column {
        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
        if (detail != null) {
            Text(
                stringResource(detail),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(Modifier.selectableGroup()) { content() }
    }
}

/** A whole-row radio button, so the touch target and the label belong together (AGENTS.md §7.4). */
@Composable
private fun ChoiceRow(
    label: StringResource,
    detail: StringResource?,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // The row handles the click; the radio button only shows the state.
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.weight(1f)) {
            Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
            if (detail != null) {
                Text(
                    stringResource(detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
