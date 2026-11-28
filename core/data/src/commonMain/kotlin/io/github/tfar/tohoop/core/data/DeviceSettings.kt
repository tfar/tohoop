package io.github.tfar.tohoop.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Settings of this device only. They are not shared through the repository. */
public interface DeviceSettings {
    /** "Clean up old sync files" (ADR-0016). Off by default. */
    public val cleanupOldFiles: Flow<Boolean>

    /** Look for app updates outside the Play Store (ADR-0014). On by default. */
    public val checkForUpdates: Flow<Boolean>

    public suspend fun setCleanupOldFiles(enabled: Boolean)

    public suspend fun setCheckForUpdates(enabled: Boolean)

    /** Keeps the settings in memory. For tests and previews. */
    public class InMemory(
        cleanup: Boolean = false,
        updates: Boolean = true,
    ) : DeviceSettings {
        override val cleanupOldFiles: MutableStateFlow<Boolean> = MutableStateFlow(cleanup)
        override val checkForUpdates: MutableStateFlow<Boolean> = MutableStateFlow(updates)

        override suspend fun setCleanupOldFiles(enabled: Boolean) {
            cleanupOldFiles.value = enabled
        }

        override suspend fun setCheckForUpdates(enabled: Boolean) {
            checkForUpdates.value = enabled
        }
    }
}

internal class DataStoreDeviceSettings(
    private val store: DataStore<Preferences>,
) : DeviceSettings {
    override val cleanupOldFiles: Flow<Boolean> = store.data.map { it[CLEANUP] ?: false }
    override val checkForUpdates: Flow<Boolean> = store.data.map { it[UPDATES] ?: true }

    override suspend fun setCleanupOldFiles(enabled: Boolean) {
        store.edit { it[CLEANUP] = enabled }
    }

    override suspend fun setCheckForUpdates(enabled: Boolean) {
        store.edit { it[UPDATES] = enabled }
    }

    private companion object {
        val CLEANUP = booleanPreferencesKey("cleanup_old_files")
        val UPDATES = booleanPreferencesKey("check_for_updates")
    }
}

/** The current value of [DeviceSettings.cleanupOldFiles]. */
internal suspend fun DeviceSettings.cleanupEnabled(): Boolean = cleanupOldFiles.first()
