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

    /**
     * The number of due and overdue tasks for the app badge, 0 for none (ADR-0025). Called on
     * each refresh when the number changes. Platforms without a separate badge ignore it.
     */
    public suspend fun badge(count: Int) {}
}

/**
 * Decides whether the daily summary is visible. Call [refresh] after syncs, after local
 * changes and at the summary time. It shows the summary when it is due, updates it when the
 * tasks change, and closes it after a dismissal on any of the user's devices or when no task
 * is due any more.
 *
 * With several shared folders, one summary combines them (ADR-0017): each folder uses its own
 * settings, and list names start with the folder name.
 */
public class SummaryController(
    private val sessions: suspend () -> List<SessionState.Connected>,
    private val notifier: SummaryNotifier,
    private val clock: Clock,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    /** The summary of one folder. */
    public constructor(
        session: SessionState.Connected,
        notifier: SummaryNotifier,
        clock: Clock,
        timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    ) : this({ listOf(session) }, notifier, clock, timeZone)

    private var shown: DueSummary? = null
    private var badge: Int? = null

    public suspend fun refresh() {
        val all = sessions()
        val now = clock.now()
        val zone = timeZone()
        val due =
            all.map { session ->
                val view = session.coordinator.view.value
                val settings = session.settings()
                val summary =
                    DueSummaries.build(
                        view.lists,
                        view.tasks.values,
                        view.completions,
                        settings,
                        now,
                        zone,
                        session.account.userId,
                    )
                Triple(session, settings, summary)
            }
        // The badge counts the due tasks all day, also before the summary time and after a dismissal (ADR-0025).
        val count = due.sumOf { it.third.tasks.size }
        if (count != badge) notifier.badge(count)
        badge = count
        val parts =
            due.mapNotNull { (session, settings, summary) ->
                summary
                    .takeIf { DueSummaries.shouldShow(it, settings, now, zone) }
                    ?.let { if (all.size > 1) it.inFolder(session.account.displayName) else it }
            }
        if (parts.isEmpty()) {
            notifier.cancel()
            shown = null
        } else {
            val summary = DueSummary(parts.first().date, parts.flatMap { it.tasks }, parts.any { it.behind })
            if (summary != shown) notifier.show(summary)
            shown = summary
        }
    }

    /** When to call [refresh] next for a new summary: the earliest summary time of all folders. */
    public suspend fun nextTrigger(): Instant {
        val now = clock.now()
        val zone = timeZone()
        val settings = sessions().map { it.settings() }.ifEmpty { listOf(NotificationSettings()) }
        return settings.minOf { DueSummaries.nextTrigger(it, now, zone) }
    }

    private fun SessionState.Connected.settings(): NotificationSettings =
        coordinator.view.value.notificationSettings[account.userId] ?: NotificationSettings()

    private fun DueSummary.inFolder(folder: String): DueSummary =
        copy(tasks = tasks.map { it.copy(listName = "$folder · ${it.listName}") })
}

/** Plans the next background refresh at the summary time. Android uses WorkManager; desktop refreshes while it runs. */
public fun interface SummaryScheduler {
    public fun schedule(at: Instant)
}
