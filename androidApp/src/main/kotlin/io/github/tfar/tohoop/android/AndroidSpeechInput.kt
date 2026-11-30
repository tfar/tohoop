package io.github.tfar.tohoop.android

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import io.github.tfar.tohoop.core.ui.SpeechInput

/**
 * The system speech input (ADR-0030). The system app records and recognizes the speech, so
 * Tohoop needs no microphone permission. Without a speech app there is no button.
 */
internal object AndroidSpeechInput : SpeechInput {
    @Composable
    override fun rememberStart(onResult: (String) -> Unit): (() -> Unit)? {
        val context = LocalContext.current
        val latest by rememberUpdatedState(onResult)
        val launcher =
            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                result.data
                    ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                    ?.firstOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?.let(latest)
            }
        val available =
            remember {
                context.packageManager
                    .queryIntentActivities(
                        speechIntent(),
                        PackageManager.ResolveInfoFlags.of(0),
                    ).isNotEmpty()
            }
        return if (available) {
            {
                try {
                    launcher.launch(speechIntent())
                } catch (_: ActivityNotFoundException) {
                    // The speech app was removed after the check: nothing to do.
                }
            }
        } else {
            null
        }
    }

    /** Free-form speech in the system language. */
    private fun speechIntent() =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
}
