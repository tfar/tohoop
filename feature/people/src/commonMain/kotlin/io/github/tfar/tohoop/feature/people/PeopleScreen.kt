package io.github.tfar.tohoop.feature.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.ui.Avatar
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.ScreenHeader
import io.github.tfar.tohoop.core.ui.clockOffsetText
import io.github.tfar.tohoop.core.ui.resources.ic_arrow_back
import io.github.tfar.tohoop.core.ui.resources.ic_delete
import io.github.tfar.tohoop.core.ui.resources.ic_devices
import io.github.tfar.tohoop.core.ui.resources.ic_person_add
import io.github.tfar.tohoop.feature.people.resources.Res
import io.github.tfar.tohoop.feature.people.resources.action_add_device
import io.github.tfar.tohoop.feature.people.resources.action_edit_profile
import io.github.tfar.tohoop.feature.people.resources.action_remove_device
import io.github.tfar.tohoop.feature.people.resources.device_clock_wrong
import io.github.tfar.tohoop.feature.people.resources.people_me
import io.github.tfar.tohoop.feature.people.resources.people_title
import io.github.tfar.tohoop.feature.people.resources.this_device
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_back as uiBack

/** People and their devices. [onBack] is null when no back button is needed. */
@Composable
public fun PeopleScreen(
    viewModel: PeopleViewModel,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = {
            ScreenHeader(
                title = stringResource(Res.string.people_title),
                navigation = {
                    if (onBack !=
                        null
                    ) {
                        IconAction(UiRes.drawable.ic_arrow_back, stringResource(UiRes.string.uiBack), onBack)
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = viewModel::onAddDevice,
                icon = { Icon(painterResource(UiRes.drawable.ic_person_add), contentDescription = null) },
                text = { Text(stringResource(Res.string.action_add_device)) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding =
                androidx.compose.foundation.layout
                    .PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(state.people, key = { it.person.id.value }) { PersonCard(it, viewModel) }
        }
    }
    PeopleDialogs(state, viewModel)
}

@Composable
private fun PersonCard(
    person: PersonRow,
    viewModel: PeopleViewModel,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // This screen names the people, so the nickname always shows next to the avatar,
                // as in the macOS app. A touch screen has no hover to show it.
                Avatar(person.person, size = 40.dp)
                person.person.nickname?.let { nickname ->
                    Spacer(Modifier.width(12.dp))
                    Text(nickname, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.weight(1f))
                if (person.isMe) {
                    Spacer(Modifier.width(16.dp))
                    Text(stringResource(Res.string.people_me), style = MaterialTheme.typography.titleMedium)
                }
            }
            person.devices.forEach { device ->
                DeviceLine(device, removable = person.isMe && !device.isThisDevice, viewModel)
            }
            if (person.isMe) {
                TextButton(
                    onClick = viewModel::onEditProfile,
                ) { Text(stringResource(Res.string.action_edit_profile)) }
            }
        }
    }
}

@Composable
private fun DeviceLine(
    device: DeviceRow,
    removable: Boolean,
    viewModel: PeopleViewModel,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(UiRes.drawable.ic_devices), contentDescription = null)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(device.name, style = MaterialTheme.typography.bodyLarge)
            if (device.isThisDevice) {
                Text(
                    stringResource(Res.string.this_device),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (device.clockOffsetMinutes != 0) {
                // Text names the problem; the error color only supports it (ADR-0027, AGENTS.md §8.2).
                Text(
                    stringResource(Res.string.device_clock_wrong, clockOffsetText(device.clockOffsetMinutes)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        if (removable) {
            IconAction(UiRes.drawable.ic_delete, stringResource(Res.string.action_remove_device, device.name), {
                viewModel.onRemoveDevice(device)
            })
        }
    }
}
