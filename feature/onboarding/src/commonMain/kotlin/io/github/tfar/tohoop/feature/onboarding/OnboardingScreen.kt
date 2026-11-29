package io.github.tfar.tohoop.feature.onboarding

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.feature.onboarding.resources.Res
import io.github.tfar.tohoop.feature.onboarding.resources.action_cancel
import io.github.tfar.tohoop.feature.onboarding.resources.action_continue
import io.github.tfar.tohoop.feature.onboarding.resources.action_create_folder
import io.github.tfar.tohoop.feature.onboarding.resources.action_finish
import io.github.tfar.tohoop.feature.onboarding.resources.action_open_login_again
import io.github.tfar.tohoop.feature.onboarding.resources.action_use_folder
import io.github.tfar.tohoop.feature.onboarding.resources.error_code_expired
import io.github.tfar.tohoop.feature.onboarding.resources.error_code_invalid
import io.github.tfar.tohoop.feature.onboarding.resources.error_code_not_found
import io.github.tfar.tohoop.feature.onboarding.resources.error_code_other_folder
import io.github.tfar.tohoop.feature.onboarding.resources.error_folder_newer
import io.github.tfar.tohoop.feature.onboarding.resources.error_folder_unavailable
import io.github.tfar.tohoop.feature.onboarding.resources.error_local_network_denied
import io.github.tfar.tohoop.feature.onboarding.resources.error_login_timeout
import io.github.tfar.tohoop.feature.onboarding.resources.error_network
import io.github.tfar.tohoop.feature.onboarding.resources.error_nickname_empty
import io.github.tfar.tohoop.feature.onboarding.resources.error_server_credentials
import io.github.tfar.tohoop.feature.onboarding.resources.error_server_empty
import io.github.tfar.tohoop.feature.onboarding.resources.error_server_malformed
import io.github.tfar.tohoop.feature.onboarding.resources.error_server_not_https
import io.github.tfar.tohoop.feature.onboarding.resources.error_server_rejected
import io.github.tfar.tohoop.feature.onboarding.resources.error_setup_failed
import io.github.tfar.tohoop.feature.onboarding.resources.folder_empty
import io.github.tfar.tohoop.feature.onboarding.resources.folder_open
import io.github.tfar.tohoop.feature.onboarding.resources.folder_root
import io.github.tfar.tohoop.feature.onboarding.resources.folder_text
import io.github.tfar.tohoop.feature.onboarding.resources.folder_title
import io.github.tfar.tohoop.feature.onboarding.resources.folder_up
import io.github.tfar.tohoop.feature.onboarding.resources.login_text
import io.github.tfar.tohoop.feature.onboarding.resources.login_title
import io.github.tfar.tohoop.feature.onboarding.resources.new_folder_label
import io.github.tfar.tohoop.feature.onboarding.resources.nickname_label
import io.github.tfar.tohoop.feature.onboarding.resources.nickname_text
import io.github.tfar.tohoop.feature.onboarding.resources.nickname_title_create
import io.github.tfar.tohoop.feature.onboarding.resources.nickname_title_join
import io.github.tfar.tohoop.feature.onboarding.resources.onboarding_title
import io.github.tfar.tohoop.feature.onboarding.resources.progress
import io.github.tfar.tohoop.feature.onboarding.resources.server_hint
import io.github.tfar.tohoop.feature.onboarding.resources.server_label
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** The onboarding flow. It finishes when the session becomes connected. */
@Composable
public fun OnboardingScreen(viewModel: OnboardingViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                // Readable line length on large screens; the content scrolls at large font scales.
                modifier =
                    Modifier
                        .widthIn(
                            max = 560.dp,
                        ).fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (val s = state) {
                    is OnboardingUiState.EnterServer ->
                        LocalNetworkGate(viewModel.server) { onSubmit ->
                            ServerStep(s, viewModel.server::onInputChange, onSubmit)
                        }
                    is OnboardingUiState.WaitingForLogin ->
                        LoginStep(
                            s,
                            viewModel.server::onOpenLoginPageAgain,
                            viewModel.server::onCancelLogin,
                        )
                    is OnboardingUiState.PickFolder -> FolderStep(s, viewModel.folder)
                    is OnboardingUiState.ChoosePerson -> ChoosePersonStep(viewModel.join)
                    is OnboardingUiState.JoinPerson -> JoinPersonStep(s, viewModel.join)
                    is OnboardingUiState.EnterNickname ->
                        NicknameStep(
                            s,
                            viewModel.nickname::onChange,
                            viewModel.nickname::onFinish,
                        )
                }
            }
        }
    }
}

@Composable
internal fun Title(text: StringResource) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
internal fun ErrorText(error: OnboardingError?) {
    if (error == null) return
    Text(
        stringResource(error.message()),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
internal fun Busy() {
    val label = stringResource(Res.string.progress)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Text(label)
    }
}

@Composable
private fun ServerStep(
    state: OnboardingUiState.EnterServer,
    onInput: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    Title(Res.string.onboarding_title)
    OutlinedTextField(
        value = state.input,
        onValueChange = onInput,
        label = { Text(stringResource(Res.string.server_label)) },
        supportingText = { Text(stringResource(Res.string.server_hint)) },
        isError = state.error != null,
        singleLine = true,
        enabled = !state.busy,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onSubmit() }),
        modifier = Modifier.fillMaxWidth(),
    )
    ErrorText(state.error)
    if (state.busy) Busy() else Button(onClick = onSubmit) { Text(stringResource(Res.string.action_continue)) }
}

@Composable
private fun LoginStep(
    state: OnboardingUiState.WaitingForLogin,
    onOpenAgain: () -> Unit,
    onCancel: () -> Unit,
) {
    Title(Res.string.login_title)
    Text(stringResource(Res.string.login_text), style = MaterialTheme.typography.bodyLarge)
    ErrorText(state.error)
    Busy()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onOpenAgain) { Text(stringResource(Res.string.action_open_login_again)) }
        TextButton(onClick = onCancel) { Text(stringResource(Res.string.action_cancel)) }
    }
}

@Composable
private fun FolderStep(
    state: OnboardingUiState.PickFolder,
    actions: OnboardingViewModel.FolderEvents,
) {
    Title(Res.string.folder_title)
    Text(stringResource(Res.string.folder_text), style = MaterialTheme.typography.bodyLarge)
    Text(
        if (state.path.isEmpty()) stringResource(Res.string.folder_root) else state.path,
        style = MaterialTheme.typography.titleMedium,
    )
    if (state.path.isNotEmpty()) TextButton(onClick = actions::onUp) { Text(stringResource(Res.string.folder_up)) }
    HorizontalDivider()
    if (state.folders.isEmpty() && !state.busy) Text(stringResource(Res.string.folder_empty))
    state.folders.forEach { name ->
        val description = stringResource(Res.string.folder_open, name)
        Text(
            name,
            style = MaterialTheme.typography.bodyLarge,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(enabled = !state.busy, onClickLabel = description) { actions.onOpen(name) }
                    .padding(vertical = 12.dp),
        )
    }
    HorizontalDivider()
    OutlinedTextField(
        value = state.newFolderName,
        onValueChange = actions::onNewNameChange,
        label = { Text(stringResource(Res.string.new_folder_label)) },
        singleLine = true,
        enabled = !state.busy,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedButton(onClick = actions::onCreate, enabled = !state.busy && state.newFolderName.isNotBlank()) {
        Text(stringResource(Res.string.action_create_folder))
    }
    ErrorText(state.error)
    if (state.busy) Busy() else Button(onClick = actions::onUse) { Text(stringResource(Res.string.action_use_folder)) }
}

@Composable
private fun NicknameStep(
    state: OnboardingUiState.EnterNickname,
    onInput: (String) -> Unit,
    onFinish: () -> Unit,
) {
    Title(if (state.createsRepository) Res.string.nickname_title_create else Res.string.nickname_title_join)
    Text(stringResource(Res.string.nickname_text), style = MaterialTheme.typography.bodyLarge)
    OutlinedTextField(
        value = state.nickname,
        onValueChange = onInput,
        label = { Text(stringResource(Res.string.nickname_label)) },
        isError = state.error != null,
        singleLine = true,
        enabled = !state.busy,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onFinish() }),
        modifier = Modifier.fillMaxWidth(),
    )
    ErrorText(state.error)
    if (state.busy) Busy() else Button(onClick = onFinish) { Text(stringResource(Res.string.action_finish)) }
}

internal fun OnboardingError.message(): StringResource = ERROR_MESSAGES.getValue(this)

/** Message per error. OnboardingErrorMessagesTest checks that every error has one. */
internal val ERROR_MESSAGES: Map<OnboardingError, StringResource> =
    mapOf(
        OnboardingError.SERVER_EMPTY to Res.string.error_server_empty,
        OnboardingError.SERVER_MALFORMED to Res.string.error_server_malformed,
        OnboardingError.SERVER_NOT_HTTPS to Res.string.error_server_not_https,
        OnboardingError.SERVER_CONTAINS_CREDENTIALS to Res.string.error_server_credentials,
        OnboardingError.NETWORK to Res.string.error_network,
        OnboardingError.LOCAL_NETWORK_DENIED to Res.string.error_local_network_denied,
        OnboardingError.SERVER_REJECTED to Res.string.error_server_rejected,
        OnboardingError.LOGIN_TIMEOUT to Res.string.error_login_timeout,
        OnboardingError.FOLDER_UNAVAILABLE to Res.string.error_folder_unavailable,
        OnboardingError.FOLDER_NEWER_FORMAT to Res.string.error_folder_newer,
        OnboardingError.NICKNAME_EMPTY to Res.string.error_nickname_empty,
        OnboardingError.SETUP_FAILED to Res.string.error_setup_failed,
        OnboardingError.CODE_INVALID to Res.string.error_code_invalid,
        OnboardingError.CODE_NOT_FOUND to Res.string.error_code_not_found,
        OnboardingError.CODE_EXPIRED to Res.string.error_code_expired,
        OnboardingError.CODE_OTHER_FOLDER to Res.string.error_code_other_folder,
    )
