package io.github.tfar.tohoop.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import io.github.tfar.tohoop.core.model.ListId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * View settings of this device only. They never sync. Example: the flat view override of a
 * list, on top of the shared default (design §4).
 */
public interface ViewPreferences {
    /** Flat view overrides of this device, by list. A missing entry means "use the shared default". */
    public val flatOverrides: Flow<Map<ListId, Boolean>>

    /** Sets the override for [list]. Null removes it. */
    public suspend fun setFlatOverride(
        list: ListId,
        flat: Boolean?,
    )
}

internal class DataStoreViewPreferences(
    private val store: DataStore<Preferences>,
) : ViewPreferences {
    override val flatOverrides: Flow<Map<ListId, Boolean>> =
        store.data.map { prefs ->
            prefs
                .asMap()
                .mapNotNull { (key, value) ->
                    val id = key.name.removePrefix(FLAT_PREFIX).takeIf { key.name.startsWith(FLAT_PREFIX) }
                    if (id != null && value is Boolean) ListId(id) to value else null
                }.toMap()
        }

    override suspend fun setFlatOverride(
        list: ListId,
        flat: Boolean?,
    ) {
        store.edit { prefs ->
            val key = booleanPreferencesKey(FLAT_PREFIX + list.value)
            if (flat == null) prefs.remove(key) else prefs[key] = flat
        }
    }

    private companion object {
        const val FLAT_PREFIX = "flat."
    }
}
