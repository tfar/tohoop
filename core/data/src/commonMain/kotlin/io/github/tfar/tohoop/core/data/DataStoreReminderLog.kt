package io.github.tfar.tohoop.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.first
import kotlin.time.Instant

/** The reminder log in the view preferences file of this device (ADR-0044 rule 4). */
internal class DataStoreReminderLog(
    private val store: DataStore<Preferences>,
) : ReminderLog {
    override suspend fun shown(): Set<String> = store.data.first()[SHOWN].orEmpty()

    override suspend fun markShown(key: String) {
        store.edit { it[SHOWN] = it[SHOWN].orEmpty() + key }
    }

    override suspend fun snoozes(): Map<String, Instant> =
        store.data
            .first()[SNOOZED]
            .orEmpty()
            .mapNotNull { entry ->
                val key = entry.substringBeforeLast(SEPARATOR)
                runCatching { Instant.parse(entry.substringAfterLast(SEPARATOR)) }.getOrNull()?.let { key to it }
            }.toMap()

    override suspend fun snooze(
        key: String,
        until: Instant?,
    ) {
        store.edit { prefs ->
            val others = prefs[SNOOZED].orEmpty().filterNot { it.substringBeforeLast(SEPARATOR) == key }.toSet()
            prefs[SNOOZED] = if (until == null) others else others + "$key$SEPARATOR$until"
        }
    }

    override suspend fun forget(before: Instant) {
        store.edit { prefs ->
            prefs[SHOWN] =
                prefs[SHOWN].orEmpty().filterNot { key -> instantOf(key)?.let { it < before } == true }.toSet()
        }
    }

    private companion object {
        val SHOWN = stringSetPreferencesKey("reminders.shown")
        val SNOOZED = stringSetPreferencesKey("reminders.snoozed")
        const val SEPARATOR = '|'
    }
}
