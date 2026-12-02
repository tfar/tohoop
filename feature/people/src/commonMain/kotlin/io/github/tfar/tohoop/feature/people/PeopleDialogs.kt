package io.github.tfar.tohoop.feature.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.ui.AppAlertDialog
import io.github.tfar.tohoop.core.ui.AvatarPicker
import io.github.tfar.tohoop.core.ui.ListColor
import io.github.tfar.tohoop.core.ui.StyledQrCode
import io.github.tfar.tohoop.core.ui.formatShort
import io.github.tfar.tohoop.core.ui.shade
import io.github.tfar.tohoop.feature.people.resources.Res
import io.github.tfar.tohoop.feature.people.resources.action_close
import io.github.tfar.tohoop.feature.people.resources.action_remove
import io.github.tfar.tohoop.feature.people.resources.offer_expired
import io.github.tfar.tohoop.feature.people.resources.offer_qr_description
import io.github.tfar.tohoop.feature.people.resources.offer_text
import io.github.tfar.tohoop.feature.people.resources.offer_title
import io.github.tfar.tohoop.feature.people.resources.offer_valid_until
import io.github.tfar.tohoop.feature.people.resources.profile_color
import io.github.tfar.tohoop.feature.people.resources.profile_emoji
import io.github.tfar.tohoop.feature.people.resources.profile_nickname
import io.github.tfar.tohoop.feature.people.resources.profile_nickname_hint
import io.github.tfar.tohoop.feature.people.resources.profile_title
import io.github.tfar.tohoop.feature.people.resources.remove_text
import io.github.tfar.tohoop.feature.people.resources.remove_title
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_cancel as uiCancel
import io.github.tfar.tohoop.core.ui.resources.action_save as uiSave
import io.github.tfar.tohoop.core.ui.resources.color_none as uiColorNone

@Composable
internal fun PeopleDialogs(
    state: PeopleUiState,
    viewModel: PeopleViewModel,
) {
    state.offer?.let { OfferDialog(it, state.people.firstOrNull { p -> p.isMe }, viewModel::onCloseOffer) }
    state.profile?.let { ProfileDialog(it, viewModel) }
    state.confirmRemove?.let { device ->
        AppAlertDialog(
            onDismissRequest = viewModel::onDismissRemove,
            title = { Text(stringResource(Res.string.remove_title, device.name)) },
            text = { Text(stringResource(Res.string.remove_text)) },
            // "Remove", as the title says: the device is not deleted, it only leaves the list.
            confirmButton = {
                TextButton(
                    onClick = viewModel::onConfirmRemove,
                ) { Text(stringResource(Res.string.action_remove)) }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::onDismissRemove,
                ) { Text(stringResource(UiRes.string.uiCancel)) }
            },
        )
    }
}

@Composable
private fun OfferDialog(
    offer: OfferUi,
    me: PersonRow?,
    onClose: () -> Unit,
) {
    AppAlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(Res.string.offer_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.offer_text))
                val uri = offer.uri
                if (uri != null && !offer.expired) {
                    StyledQrCode(
                        text = uri,
                        accent = ListColor.of(me?.person?.color)?.shade() ?: MaterialTheme.colorScheme.primary,
                        centerEmoji = me?.person?.emoji,
                        description = stringResource(Res.string.offer_qr_description, me?.person?.text.orEmpty()),
                        modifier = Modifier.widthIn(max = 280.dp),
                    )
                }
                // Spaced like "K7P 2QX" so it is easy to read aloud and to type.
                Text(
                    offer.code.chunked(CODE_GROUP).joinToString(" "),
                    style = MaterialTheme.typography.displaySmall,
                    fontFamily = FontFamily.Monospace,
                )
                val until =
                    offer.expires
                        .toLocalDateTime(TimeZone.currentSystemDefault())
                        .time
                        .formatShort()
                Text(
                    if (offer.expired) {
                        stringResource(
                            Res.string.offer_expired,
                        )
                    } else {
                        stringResource(Res.string.offer_valid_until, until)
                    },
                    color =
                        if (offer.expired) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(Res.string.action_close)) } },
    )
}

@Composable
private fun ProfileDialog(
    draft: ProfileDraft,
    viewModel: PeopleViewModel,
) {
    AppAlertDialog(
        onDismissRequest = viewModel::onDismissProfile,
        title = { Text(stringResource(Res.string.profile_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.profile_emoji), style = MaterialTheme.typography.titleSmall)
                AvatarPicker(draft.emoji, draft.taken, { viewModel.onProfileChange(draft.copy(emoji = it)) })
                OutlinedTextField(
                    draft.nickname,
                    { viewModel.onProfileChange(draft.copy(nickname = it)) },
                    label = { Text(stringResource(Res.string.profile_nickname)) },
                    supportingText = { Text(stringResource(Res.string.profile_nickname_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(Res.string.profile_color), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = draft.color == null,
                        onClick = { viewModel.onProfileChange(draft.copy(color = null)) },
                        label = { Text(stringResource(UiRes.string.uiColorNone)) },
                    )
                    ListColor.entries.forEach { color ->
                        FilterChip(
                            draft.color == color.token,
                            { viewModel.onProfileChange(draft.copy(color = color.token)) },
                            { Text(stringResource(color.label)) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = viewModel::onSaveProfile, enabled = draft.emoji != null) {
                Text(stringResource(UiRes.string.uiSave))
            }
        },
        dismissButton = {
            TextButton(
                onClick = viewModel::onDismissProfile,
            ) { Text(stringResource(UiRes.string.uiCancel)) }
        },
    )
}

private const val CODE_GROUP = 3
