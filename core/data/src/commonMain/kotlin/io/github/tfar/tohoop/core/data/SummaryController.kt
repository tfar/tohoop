package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.DueSummaries
import io.github.tfar.tohoop.core.model.DueSummary
import io.github.tfar.tohoop.core.model.NotificationSettings
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.Instant

/** Shows and closes the daily summary on one platform (ADR-0013). */
public interface SummaryNotifier {
    /** Shows or updates the summary. Calls with the same content must not alert again. */
    public suspend fun show(summary: DueSummary)

    /** Closes a shown summary. Does nothing if none is shown. */
    public suspend fun cancel()
}

/**
 * Decides whether the daily summary is visible. Call [refresh] after syncs, after local
 * changes and at the summary time. It shows the summary when it is due, updates it when the
 * tasks change, and closes it after a dismissal on any of the user's devices or when no task
 * is due any more.
 */
public class SummaryController(
    private val session: SessionState.Connected,
    private val notifier: SummaryNotifier,
    private val clock: Clock,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    private var shown: DueSummary? = null

    public val settings: NotificationSettings
        get() = session.coordinator.view.value.notificationSettings[session.account.userId] ?: NotificationSettings()

    public suspend fun refresh() {
        val view = session.coordinator.view.value
        val now = clock.now()
        val zone = timeZone()
        val summary = DueSummaries.build(view.lists, view.tasks.values, view.completions, settings, now, zone)
        if (DueSummaries.shouldShow(summary, settings, now, zone)) {
            if (summary != shown) notifier.show(summary)
            shown = summary
        } else {
            notifier.cancel()
            shown = null
        }
    }

    /** When to call [refresh] next for a new summary: the next summary time. */
    public fun nextTrigger(): Instant = DueSummaries.nextTrigger(settings, clock.now(), timeZone())
}

/** Plans the next background refresh at the summary time. Android uses WorkManager; desktop refreshes while it runs. */
public fun interface SummaryScheduler {
    public fun schedule(at: Instant)
}
