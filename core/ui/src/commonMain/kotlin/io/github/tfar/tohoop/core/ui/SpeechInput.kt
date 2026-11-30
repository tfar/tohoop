package io.github.tfar.tohoop.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.ic_mic
import io.github.tfar.tohoop.core.ui.resources.speech_input
import org.jetbrains.compose.resources.stringResource

/** The system speech input (ADR-0030). It needs no permission: the system app records. */
public interface SpeechInput {
    /** A function that starts the speech input and calls [onResult] with the text, or null if there is none. */
    @Composable
    public fun rememberStart(onResult: (String) -> Unit): (() -> Unit)?
}

/** The platform's speech input, or null if there is none (desktop). */
public val LocalSpeechInput: ProvidableCompositionLocal<SpeechInput?> = staticCompositionLocalOf { null }

/** A microphone button that adds spoken text through [onResult]. Shows nothing without speech input. */
@Composable
public fun SpeechButton(onResult: (String) -> Unit) {
    val start = LocalSpeechInput.current?.rememberStart(onResult) ?: return
    IconAction(Res.drawable.ic_mic, stringResource(Res.string.speech_input), start)
}
