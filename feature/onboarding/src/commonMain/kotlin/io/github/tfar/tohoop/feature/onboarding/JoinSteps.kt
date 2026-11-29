package io.github.tfar.tohoop.feature.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.tfar.tohoop.core.ui.LocalQrScanner
import io.github.tfar.tohoop.core.ui.PersonName
import io.github.tfar.tohoop.feature.onboarding.resources.Res
import io.github.tfar.tohoop.feature.onboarding.resources.action_existing_person
import io.github.tfar.tohoop.feature.onboarding.resources.action_find
import io.github.tfar.tohoop.feature.onboarding.resources.action_join
import io.github.tfar.tohoop.feature.onboarding.resources.action_new_person
import io.github.tfar.tohoop.feature.onboarding.resources.action_scan
import io.github.tfar.tohoop.feature.onboarding.resources.choose_text
import io.github.tfar.tohoop.feature.onboarding.resources.choose_title
import io.github.tfar.tohoop.feature.onboarding.resources.join_code_label
import io.github.tfar.tohoop.feature.onboarding.resources.join_found
import io.github.tfar.tohoop.feature.onboarding.resources.join_text
import io.github.tfar.tohoop.feature.onboarding.resources.join_title
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ChoosePersonStep(events: OnboardingViewModel.JoinEvents) {
    Title(Res.string.choose_title)
    Text(stringResource(Res.string.choose_text), style = MaterialTheme.typography.bodyLarge)
    Button(onClick = events::onNewPerson, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(Res.string.action_new_person))
    }
    OutlinedButton(onClick = events::onExistingPerson, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(Res.string.action_existing_person))
    }
}

@Composable
internal fun JoinPersonStep(
    state: OnboardingUiState.JoinPerson,
    events: OnboardingViewModel.JoinEvents,
) {
    val scanner = LocalQrScanner.current
    Title(Res.string.join_title)
    Text(stringResource(Res.string.join_text), style = MaterialTheme.typography.bodyLarge)
    OutlinedTextField(
        value = state.code,
        onValueChange = events::onCodeChange,
        label = { Text(stringResource(Res.string.join_code_label)) },
        singleLine = true,
        enabled = !state.busy,
        isError = state.error != null,
        textStyle = MaterialTheme.typography.headlineSmall,
        keyboardOptions =
            KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                imeAction = ImeAction.Search,
            ),
        keyboardActions = KeyboardActions(onSearch = { events.onFind() }),
        modifier = Modifier.fillMaxWidth(),
    )
    ErrorText(state.error)
    val found = state.found
    when {
        state.busy -> {
            Busy()
        }

        found != null -> {
            Text(stringResource(Res.string.join_found), style = MaterialTheme.typography.titleMedium)
            PersonName(found.person, size = 48.dp)
            Button(onClick = events::onConfirm) { Text(stringResource(Res.string.action_join)) }
        }

        else -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = events::onFind) { Text(stringResource(Res.string.action_find)) }
                if (scanner !=
                    null
                ) {
                    OutlinedButton(onClick = events::onStartScan) { Text(stringResource(Res.string.action_scan)) }
                }
            }
        }
    }
    if (scanner != null && state.scanning) {
        Dialog(
            onDismissRequest = events::onCancelScan,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            scanner.Content(onResult = events::onScanned, onCancel = events::onCancelScan)
        }
    }
}
