package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.ReminderAlert
import io.github.tfar.tohoop.core.model.Reminders
import io.github.tfar.tohoop.core.model.TaskId
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** A reminder to show now (ADR-0044). [key] names the occurrence; [folder] is the shared folder's local id. */
public data class DueReminder(
    val key: String,
    val folder: String,
    val task: TaskId,
    val title: String,
    val listName: String,
)

/** Shows personal reminders. Android and macOS add Done and Snooze actions (ADR-0044 rule 3). */
public interface ReminderNotifier {
    /** Shows [reminder]; false if the system did not show it, for example without permission. */
    public suspend fun show(reminder: DueReminder): Boolean
}

/** Plans the next [ReminderController.refresh]; null: nothing planned. */
public fun interface ReminderScheduler {
    public fun schedule(at: Instant?)
}

/** What this device has shown and snoozed (ADR-0044 rule 4). Local; never synced. */
public interface ReminderLog {
    public suspend fun shown(): Set<String>

    public suspend fun markShown(key: String)

    public suspend fun snoozes(): Map<String, Instant>

    /** Snoozes [key] until [until]; null ends the snooze. */
    public suspend fun snooze(
        key: String,
        until: Instant?,
    )

    /** Keeps the log small: forgets keys of reminders older than [before]. */
    public suspend fun forget(before: Instant)

    /** In memory, for tests and previews. */
    public class InMemory : ReminderLog {
        private val shownKeys = mutableSetOf<String>()
        private val snoozed = mutableMapOf<String, Instant>()

        override suspend fun shown(): Set<String> = shownKeys.toSet()

        override suspend fun markShown(key: String) {
            shownKeys += key
        }

        override suspend fun snoozes(): Map<String, Instant> = snoozed.toMap()

        override suspend fun snooze(
            key: String,
            until: Instant?,
        ) {
            if (until == null) snoozed -= key else snoozed[key] = until
        }

        override suspend fun forget(before: Instant) {
            shownKeys.removeAll { key -> instantOf(key)?.let { it < before } == true }
        }
    }
}

/** The instant in a reminder key "taskId@instant". */
internal fun instantOf(key: String): Instant? = runCatching { Instant.parse(key.substringAfterLast('@')) }.getOrNull()

/**
 * Shows the personal reminders of this device's user in all shared folders (ADR-0044) and plans
 * the next check. Each occurrence shows once per device; a snoozed one shows again later.
 */
public class ReminderController(
    private val sessions: suspend () -> List<SessionState.Connected>,
    private val notifier: ReminderNotifier,
    private val log: ReminderLog,
    private val scheduler: ReminderScheduler,
    private val clock: Clock,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    /** Shows what is due, then plans the next check. */
    public suspend fun refresh() {
        val now = clock.now()
        val alerts = alerts(now)
        val shown = log.shown()
        val snoozes = log.snoozes()
        alerts
            .filter { (alert, _) -> alert.at <= now && alert.key !in shown && alert.key !in snoozes }
            .forEach { (alert, reminder) ->
                // Not shown, for example without permission: it comes again once it can.
                if (notifier.show(reminder)) log.markShown(alert.key)
            }
        snoozes.filterValues { it <= now }.keys.forEach { key ->
            alerts.firstOrNull { it.first.key == key }?.let { notifier.show(it.second) }
            log.snooze(key, null)
        }
        log.forget(now - KEEP)
        val next = (alerts.map { it.first.at }.filter { it > now } + log.snoozes().values).minOrNull()
        scheduler.schedule(next)
    }

    /** "Snooze": the same reminder again in an hour, on this device only. */
    public suspend fun snooze(key: String) {
        log.snooze(key, clock.now() + SNOOZE)
        refresh()
    }

    /** "Done" from the notification: a completion or "done", as the check in the list does. */
    public suspend fun done(
        folder: String,
        task: TaskId,
    ) {
        val session = sessions().firstOrNull { it.account.localId == folder } ?: return
        val found = session.coordinator.view.value.tasks[task] ?: return
        if (found.recurrence != null) {
            session.commands.completions.complete(task)
        } else {
            session.commands.tasks.setDone(task, true)
        }
        refresh()
    }

    private suspend fun alerts(now: Instant): List<Pair<ReminderAlert, DueReminder>> =
        sessions().flatMap { session ->
            val view = session.coordinator.view.value
            val mine = view.reminders[session.account.userId].orEmpty()
            Reminders.alerts(mine, view.tasks, view.completions, now, timeZone()).mapNotNull { alert ->
                val task = view.tasks[alert.task] ?: return@mapNotNull null
                val list = view.lists[task.listId]?.name.orEmpty()
                alert to DueReminder(alert.key, session.account.localId, task.id, task.title, list)
            }
        }

    private companion object {
        val SNOOZE = 1.hours
        val KEEP = 60.days
    }
}
