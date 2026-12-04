package io.github.tfar.tohoop.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.ScreenHeader
import io.github.tfar.tohoop.core.ui.resources.ic_arrow_back
import io.github.tfar.tohoop.feature.settings.resources.Res
import io.github.tfar.tohoop.feature.settings.resources.about_entry
import io.github.tfar.tohoop.feature.settings.resources.about_entry_detail
import io.github.tfar.tohoop.feature.settings.resources.action_check_now
import io.github.tfar.tohoop.feature.settings.resources.action_install
import io.github.tfar.tohoop.feature.settings.resources.check_updates
import io.github.tfar.tohoop.feature.settings.resources.check_updates_detail
import io.github.tfar.tohoop.feature.settings.resources.cleanup
import io.github.tfar.tohoop.feature.settings.resources.cleanup_detail
import io.github.tfar.tohoop.feature.settings.resources.keep_in_tray
import io.github.tfar.tohoop.feature.settings.resources.keep_in_tray_detail
import io.github.tfar.tohoop.feature.settings.resources.reduce_motion
import io.github.tfar.tohoop.feature.settings.resources.reduce_motion_detail
import io.github.tfar.tohoop.feature.settings.resources.section_display
import io.github.tfar.tohoop.feature.settings.resources.section_notifications
import io.github.tfar.tohoop.feature.settings.resources.section_sync
import io.github.tfar.tohoop.feature.settings.resources.section_updates
import io.github.tfar.tohoop.feature.settings.resources.settings_title
import io.github.tfar.tohoop.feature.settings.resources.update_available
import io.github.tfar.tohoop.feature.settings.resources.update_downloading
import io.github.tfar.tohoop.feature.settings.resources.update_failed
import io.github.tfar.tohoop.feature.settings.resources.update_installing
import io.github.tfar.tohoop.feature.settings.resources.update_not_supported
import io.github.tfar.tohoop.feature.settings.resources.update_untrusted
import io.github.tfar.tohoop.feature.settings.resources.update_up_to_date
import io.github.tfar.tohoop.feature.settings.resources.version
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_back as uiBack

/**
 * Settings: my notifications in each shared folder, then the device settings: updates, sync
 * timer and battery rule, sync cleanup. [onBack] is null when no back button is needed.
 */
@Composable
public fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** Opens "About Tohoop" (ADR-0026). Null hides the entry. */
    onOpenAbout: (() -> Unit)? = null,
    /** My notifications of each shared folder. Null hides the section, for example before setup. */
    notifications: NotificationSettingsViewModel? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = {
            ScreenHeader(
                title = stringResource(Res.string.settings_title),
                navigation = {
                    if (onBack !=
                        null
                    ) {
                        IconAction(UiRes.drawable.ic_arrow_back, stringResource(UiRes.string.uiBack), onBack)
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            notifications?.let {
                SectionTitle(Res.string.section_notifications)
                NotificationSection(it)
            }
            SectionTitle(Res.string.section_updates)
            SwitchRow(
                Res.string.check_updates,
                Res.string.check_updates_detail,
                state.checkForUpdates,
                viewModel::onCheckForUpdates,
            )
            Text(stringResource(Res.string.version, state.version), style = MaterialTheme.typography.bodyMedium)
            UpdateSection(state.update, viewModel)
            SectionTitle(Res.string.section_sync)
            SyncSection(state.sync, viewModel)
            SwitchRow(
                Res.string.cleanup,
                Res.string.cleanup_detail,
                state.cleanupOldFiles,
                viewModel::onCleanupOldFiles,
            )
            SectionTitle(Res.string.section_display)
            SwitchRow(
                Res.string.reduce_motion,
                Res.string.reduce_motion_detail,
                state.reduceMotion,
                viewModel::onReduceMotion,
            )
            state.keepRunningInTray?.let { keep ->
                SwitchRow(Res.string.keep_in_tray, Res.string.keep_in_tray_detail, keep, viewModel::onKeepRunningInTray)
            }
            onOpenAbout?.let { AboutEntry(it) }
        }
    }
}

@Composable
private fun SectionTitle(text: StringResource) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
    )
}

/** A whole-row switch, so the touch target and the label belong together (AGENTS.md §7.4). */
@Composable
internal fun SwitchRow(
    title: StringResource,
    detail: StringResource,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(detail),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // The row handles the toggle; the switch only shows the state.
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun UpdateSection(
    status: UpdateStatus,
    viewModel: SettingsViewModel,
) {
    val message = statusText(status)
    if (message != null) {
        Text(
            message,
            color =
                if (status == UpdateStatus.Untrusted ||
                    status == UpdateStatus.Failed
                ) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    when (status) {
        is UpdateStatus.Available -> {
            Button(onClick = {
                viewModel.onInstall(status.update)
            }) { Text(stringResource(Res.string.action_install)) }
        }

        is UpdateStatus.Downloading -> {
            LinearProgressIndicator(progress = {
                status.progress
            }, modifier = Modifier.fillMaxWidth())
        }

        UpdateStatus.Checking -> {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        else -> {
            OutlinedButton(onClick = viewModel::onCheckNow) { Text(stringResource(Res.string.action_check_now)) }
        }
    }
}

@Composable
private fun statusText(status: UpdateStatus): String? =
    when (status) {
        UpdateStatus.Idle, UpdateStatus.Checking -> null
        UpdateStatus.UpToDate -> stringResource(Res.string.update_up_to_date)
        UpdateStatus.NotSupported -> stringResource(Res.string.update_not_supported)
        is UpdateStatus.Available -> stringResource(Res.string.update_available, status.update.version.toString())
        is UpdateStatus.Downloading -> stringResource(Res.string.update_downloading)
        UpdateStatus.Installing -> stringResource(Res.string.update_installing)
        UpdateStatus.Untrusted -> stringResource(Res.string.update_untrusted)
        UpdateStatus.Failed -> stringResource(Res.string.update_failed)
    }

/** The row that opens "About Tohoop". */
@Composable
private fun AboutEntry(onOpen: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onOpen)
            .padding(vertical = 12.dp),
    ) {
        Text(stringResource(Res.string.about_entry), style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(Res.string.about_entry_detail),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
