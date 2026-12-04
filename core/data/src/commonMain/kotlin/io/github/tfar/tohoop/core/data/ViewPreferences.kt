package io.github.tfar.tohoop.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.tfar.tohoop.core.model.Award
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.OverviewSort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate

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

    /** All tasks and Plan the day show only quick tasks on this device (ADR-0051). */
    public val quickOnly: Flow<Boolean>

    public suspend fun setQuickOnly(quick: Boolean)

    /**
     * Awards this device has shown for [folder], with the day earned (ADR-0038 rule 3). They
     * stay after the history that earned them is compacted (ADR-0003).
     */
    public fun awards(folder: String): Flow<Map<Award, LocalDate>>

    /** Adds [awards] to the remembered awards of [folder]; known ones keep their day. */
    public suspend fun rememberAwards(
        folder: String,
        awards: Map<Award, LocalDate>,
    )

    /** Keeps the preferences in memory, for tests and previews. */
    public class InMemory : ViewPreferences {
        private val remembered = MutableStateFlow<Map<String, Map<Award, LocalDate>>>(emptyMap())

        override fun awards(folder: String): Flow<Map<Award, LocalDate>> = remembered.map { it[folder].orEmpty() }

        override suspend fun rememberAwards(
            folder: String,
            awards: Map<Award, LocalDate>,
        ) {
            remembered.update { all -> all + (folder to (awards + all[folder].orEmpty())) }
        }

        override val overviewSort: MutableStateFlow<OverviewSort> = MutableStateFlow(OverviewSort.MANUAL)
        override val quickOnly: MutableStateFlow<Boolean> = MutableStateFlow(false)

        override suspend fun setQuickOnly(quick: Boolean) {
            quickOnly.value = quick
        }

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
    /** The reminder log shares this file: one DataStore per file (ADR-0044). */
    val reminderLog: ReminderLog = DataStoreReminderLog(store)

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

    override val quickOnly: Flow<Boolean> = store.data.map { it[QUICK_ONLY_KEY] ?: false }

    override suspend fun setQuickOnly(quick: Boolean) {
        store.edit { prefs -> prefs[QUICK_ONLY_KEY] = quick }
    }

    override fun awards(folder: String): Flow<Map<Award, LocalDate>> =
        store.data.map { prefs ->
            val prefix = "$AWARD_PREFIX$folder."
            Award.entries
                .mapNotNull { award ->
                    prefs[stringPreferencesKey(prefix + award.name)]
                        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                        ?.let { award to it }
                }.toMap()
        }

    override suspend fun rememberAwards(
        folder: String,
        awards: Map<Award, LocalDate>,
    ) {
        store.edit { prefs ->
            awards.forEach { (award, day) ->
                val key = stringPreferencesKey("$AWARD_PREFIX$folder.${award.name}")
                if (key !in prefs) prefs[key] = day.toString()
            }
        }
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
        const val AWARD_PREFIX = "award."
        const val SEPARATOR = ","
        val RECENT_KEY = stringPreferencesKey("recent_move_targets")
        val OVERVIEW_SORT_KEY = stringPreferencesKey("overview_sort")
        val QUICK_ONLY_KEY = booleanPreferencesKey("quick_only")
    }
}
