package io.github.tfar.tohoop.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import io.github.tfar.tohoop.QuickAddApp
import io.github.tfar.tohoop.core.ui.LocalSpeechInput

/**
 * Adds text that another app shares as items (ADR-0030); the quick add widget opens it with no
 * text. The shared text is untrusted: it is only shown, and items are made only after "Add".
 */
class ShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val text = sharedText(intent)
        // The "Add by voice" shortcut (ADR-0049).
        val voice = intent.action == ACTION_ADD_BY_VOICE
        setContent {
            CompositionLocalProvider(LocalSpeechInput provides AndroidSpeechInput) {
                QuickAddApp(text, onClose = ::finish, startVoice = voice)
            }
        }
    }

    companion object {
        /** Quick add from the tile and the shortcut (ADR-0049). */
        const val ACTION_QUICK_ADD = "io.github.tfar.tohoop.QUICK_ADD"
        const val ACTION_ADD_BY_VOICE = "io.github.tfar.tohoop.ADD_BY_VOICE"
    }
}

/**
 * The shared text. A shared web page often has its title as subject and only the address as
 * text: then both go on one line.
 */
internal fun sharedText(intent: Intent): String {
    if (intent.action != Intent.ACTION_SEND) return ""
    val text =
        intent
            .getCharSequenceExtra(Intent.EXTRA_TEXT)
            ?.toString()
            .orEmpty()
            .trim()
    val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
    val combined = if (subject.isNotEmpty() && text.lines().size == 1 && subject !in text) "$subject $text" else text
    return combined.take(MAX_SHARED_LENGTH)
}

/** More text is no list anyway; the limit keeps the screen fast. */
private const val MAX_SHARED_LENGTH = 10_000
