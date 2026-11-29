package io.github.tfar.tohoop.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SyncTrigger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.qualifier.named

/**
 * Records a dismissal of the summary, so it closes on the user's other devices with their next
 * sync (ADR-0013). Swipe-away sends a broadcast here; a tap opens the app (see MainActivity).
 */
internal class SummaryDismissReceiver :
    BroadcastReceiver(),
    KoinComponent {
    private val sessions: SessionManager by inject()
    private val scope: CoroutineScope by inject(named(APP_SCOPE))

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val date = intent.summaryDate() ?: return
        val pending = goAsync()
        scope.launch {
            try {
                dismissSummary(sessions, date)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Dismisses the summary of [date] for the current user and uploads the change. */
internal suspend fun dismissSummary(
    sessions: SessionManager,
    date: LocalDate,
) {
    val session = sessions.open() as? SessionState.Connected ?: return
    session.commands.notifications.dismissSummary(date)
    session.coordinator.sync(SyncTrigger.LOCAL_CHANGES)
}

/** The summary date in an intent. Intents are external input: invalid values read as null. */
internal fun Intent.summaryDate(): LocalDate? =
    getStringExtra(AndroidSummaryNotifier.EXTRA_SUMMARY_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

/** Koin name of the application-wide coroutine scope for short background work. */
internal const val APP_SCOPE = "appScope"
