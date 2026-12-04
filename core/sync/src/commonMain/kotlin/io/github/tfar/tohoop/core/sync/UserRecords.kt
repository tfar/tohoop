package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.LinkCodes
import io.github.tfar.tohoop.core.model.LinkOffer
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.NotificationSettings
import io.github.tfar.tohoop.core.model.Reminder
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.User
import io.github.tfar.tohoop.core.model.UserId
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.time.Instant

/** Reads user entities: profile and per-user settings such as favorites. */
internal class UserRecords(
    private val records: Map<String, EntityRecord>,
    private val lists: Set<ListId>,
) {
    val users: Map<UserId, User> =
        records
            .map { (id, record) ->
                UserId(id) to
                    User(
                        UserId(id),
                        record.string(Fields.NICKNAME).orEmpty(),
                        record.string(Fields.AVATAR_EMOJI),
                        record.color(),
                    )
            }.toMap()

    /** Favorite lists per user. Deleted lists are left out. */
    val favorites: Map<UserId, Set<ListId>> =
        records
            .map { (id, record) ->
                UserId(id) to
                    record.sets[Fields.FAVORITES]
                        ?.elements()
                        .orEmpty()
                        .map(::ListId)
                        .filter { it in lists }
                        .toSet()
            }.filter { it.second.isNotEmpty() }
            .toMap()

    /** Notification settings per user (ADR-0013). Malformed values read as defaults. */
    val notificationSettings: Map<UserId, NotificationSettings> =
        records
            .map { (id, record) -> UserId(id) to record.notificationSettings() }
            .toMap()

    /** Personal reminders per user (ADR-0044). Malformed values are left out. */
    val reminders: Map<UserId, Map<TaskId, Reminder>> =
        records
            .map { (id, record) ->
                UserId(id) to
                    record.fields.keys
                        .filter { it.startsWith(Fields.REMIND_PREFIX) }
                        .mapNotNull { name ->
                            FeatureReader.readReminder(record.fields[name]?.value)?.let {
                                TaskId(name.removePrefix(Fields.REMIND_PREFIX)) to it
                            }
                        }.toMap()
            }.filter { it.second.isNotEmpty() }
            .toMap()

    /** Active and expired link codes per user (ADR-0015). Callers check the expiry. */
    val linkOffers: Map<UserId, LinkOffer> =
        records
            .mapNotNull { (id, record) ->
                val code = record.string(Fields.LINK_CODE)?.let(LinkCodes::normalize)
                val expires =
                    record
                        .string(
                            Fields.LINK_CODE_EXPIRES,
                        )?.let { runCatching { Instant.parse(it) }.getOrNull() }
                if (code != null && expires != null) UserId(id) to LinkOffer(code, expires) else null
            }.toMap()

    private fun EntityRecord.notificationSettings(): NotificationSettings {
        val time = string(Fields.NOTIFY_TIME)?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
        val dismissed = string(Fields.DISMISSED_SUMMARY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val overrides =
            fields.keys
                .filter { it.startsWith(Fields.NOTIFY_OVERRIDE_PREFIX) }
                .mapNotNull { name ->
                    val list = ListId(name.removePrefix(Fields.NOTIFY_OVERRIDE_PREFIX))
                    when (string(name)) {
                        ON -> list to true
                        OFF -> list to false
                        else -> null // not set, or a value from a newer app version
                    }
                }.filter { it.first in lists }
                .toMap()
        val behind = string(Fields.BEHIND_REMINDER) != OFF
        return NotificationSettings(time ?: NotificationSettings.DEFAULT_SUMMARY_TIME, overrides, dismissed, behind)
    }

    internal companion object {
        const val ON = "on"
        const val OFF = "off"
    }
}
