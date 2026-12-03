package io.github.tfar.tohoop.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.OverviewSort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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

    /** Lists this device moved lists or tasks to, newest first, at most [MAX_RECENT] (ADR-0022). */
    public val recentMoveTargets: Flow<List<ListId>>

    /** Puts [list] first in [recentMoveTargets]. */
    public suspend fun addRecentMoveTarget(list: ListId)

    /** The order of the list overview on this device (ADR-0039). */
    public val overviewSort: Flow<OverviewSort>

    public suspend fun setOverviewSort(sort: OverviewSort)

    /** Keeps the preferences in memory, for tests and previews. */
    public class InMemory : ViewPreferences {
        override val overviewSort: MutableStateFlow<OverviewSort> = MutableStateFlow(OverviewSort.MANUAL)

        override suspend fun setOverviewSort(sort: OverviewSort) {
            overviewSort.value = sort
        }

        override val flatOverrides: MutableStateFlow<Map<ListId, Boolean>> = MutableStateFlow(emptyMap())
        override val recentMoveTargets: MutableStateFlow<List<ListId>> = MutableStateFlow(emptyList())

        override suspend fun setFlatOverride(
            list: ListId,
            flat: Boolean?,
        ) {
            flatOverrides.value = if (flat == null) flatOverrides.value - list else flatOverrides.value + (list to flat)
        }

        override suspend fun addRecentMoveTarget(list: ListId) {
            recentMoveTargets.value = withRecent(recentMoveTargets.value, list)
        }
    }

    public companion object {
        public const val MAX_RECENT: Int = 3
    }
}

/** [list] first, without duplicates, at most [ViewPreferences.MAX_RECENT] entries. */
internal fun withRecent(
    recent: List<ListId>,
    list: ListId,
): List<ListId> = (listOf(list) + (recent - list)).take(ViewPreferences.MAX_RECENT)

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

    override val overviewSort: Flow<OverviewSort> =
        store.data.map { prefs ->
            prefs[OVERVIEW_SORT_KEY]?.let { name -> OverviewSort.entries.firstOrNull { it.name == name } }
                ?: OverviewSort.MANUAL
        }

    override suspend fun setOverviewSort(sort: OverviewSort) {
        store.edit { prefs -> prefs[OVERVIEW_SORT_KEY] = sort.name }
    }

    override val recentMoveTargets: Flow<List<ListId>> =
        store.data.map { prefs ->
            prefs[RECENT_KEY]
                ?.split(SEPARATOR)
                ?.filter { it.isNotEmpty() }
                ?.map(::ListId)
                .orEmpty()
        }

    override suspend fun addRecentMoveTarget(list: ListId) {
        store.edit { prefs ->
            val recent =
                prefs[RECENT_KEY]
                    ?.split(SEPARATOR)
                    ?.filter { it.isNotEmpty() }
                    ?.map(::ListId)
                    .orEmpty()
            prefs[RECENT_KEY] = withRecent(recent, list).joinToString(SEPARATOR) { it.value }
        }
    }

    private companion object {
        const val FLAT_PREFIX = "flat."
        const val SEPARATOR = ","
        val RECENT_KEY = stringPreferencesKey("recent_move_targets")
        val OVERVIEW_SORT_KEY = stringPreferencesKey("overview_sort")
    }
}
