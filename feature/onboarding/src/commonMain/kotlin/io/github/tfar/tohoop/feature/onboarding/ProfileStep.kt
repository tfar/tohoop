package io.github.tfar.tohoop.feature.onboarding

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import io.github.tfar.tohoop.core.ui.AvatarPicker
import io.github.tfar.tohoop.feature.onboarding.resources.Res
import io.github.tfar.tohoop.feature.onboarding.resources.action_finish
import io.github.tfar.tohoop.feature.onboarding.resources.nickname_optional
import io.github.tfar.tohoop.feature.onboarding.resources.nickname_optional_hint
import io.github.tfar.tohoop.feature.onboarding.resources.nickname_title_create
import io.github.tfar.tohoop.feature.onboarding.resources.nickname_title_join
import io.github.tfar.tohoop.feature.onboarding.resources.profile_text
import org.jetbrains.compose.resources.stringResource

/** The new person's avatar (required) and nickname (optional, shown on hover). */
@Composable
internal fun ProfileStep(
    state: OnboardingUiState.EnterProfile,
    events: OnboardingViewModel.ProfileEvents,
) {
    Title(if (state.createsRepository) Res.string.nickname_title_create else Res.string.nickname_title_join)
    Text(stringResource(Res.string.profile_text), style = MaterialTheme.typography.bodyLarge)
    AvatarPicker(state.emoji, state.taken, events::onEmoji, Modifier.fillMaxWidth())
    OutlinedTextField(
        value = state.nickname,
        onValueChange = events::onNicknameChange,
        label = { Text(stringResource(Res.string.nickname_optional)) },
        supportingText = { Text(stringResource(Res.string.nickname_optional_hint)) },
        singleLine = true,
        enabled = !state.busy,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { events.onFinish() }),
        modifier = Modifier.fillMaxWidth(),
    )
    ErrorText(state.error)
    if (state.busy) Busy() else Button(onClick = events::onFinish) { Text(stringResource(Res.string.action_finish)) }
}
