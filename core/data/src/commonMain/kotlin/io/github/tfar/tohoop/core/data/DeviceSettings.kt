package io.github.tfar.tohoop.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.time.Instant

/** Settings of this device only. They are not shared through the repository. */
public interface DeviceSettings {
    /** "Clean up old sync files" (ADR-0016). Off by default. */
    public val cleanupOldFiles: Flow<Boolean>

    /** Look for app updates outside the Play Store (ADR-0014). On by default. */
    public val checkForUpdates: Flow<Boolean>

    /** Time of the last successful update check. Null if none. */
    public val lastUpdateCheck: Flow<Instant?>

    /** Sync timer. [SyncFrequency.NORMAL] by default. */
    public val syncFrequency: Flow<SyncFrequency>

    /** "On battery, sync only when I ask". On by default. */
    public val onBatteryOnlyOnDemand: Flow<Boolean>

    /** Wait after a local change before it is sent. 30 seconds by default. */
    public val sendDelay: Flow<SendDelay>

    /** "Reduce motion": no animations or effects on this device (ADR-0023). Off by default. */
    public val reduceMotion: Flow<Boolean>

    public suspend fun setReduceMotion(enabled: Boolean)

    /** The lists of all shared folders in one overview (ADR-0032). Off by default. */
    public val allFolders: Flow<Boolean>

    public suspend fun setAllFolders(enabled: Boolean)

    /** Desktop: closing the window keeps the app in the tray (ADR-0025). On by default. */
    public val keepRunningInTray: Flow<Boolean>

    public suspend fun setKeepRunningInTray(enabled: Boolean)

    /** Desktop: the "still running in the tray" message was shown once. */
    public val trayNoticeShown: Flow<Boolean>

    public suspend fun setTrayNoticeShown()

    /** Time of the last background sync with [SyncFrequency.SMART] (ADR-0024). Null if none. */
    public val lastBackgroundSync: Flow<Instant?>

    public suspend fun setLastBackgroundSync(at: Instant)

    public suspend fun setCleanupOldFiles(enabled: Boolean)

    public suspend fun setSyncFrequency(frequency: SyncFrequency)

    public suspend fun setOnBatteryOnlyOnDemand(enabled: Boolean)

    public suspend fun setSendDelay(delay: SendDelay)

    public suspend fun setLastUpdateCheck(at: Instant)

    public suspend fun setCheckForUpdates(enabled: Boolean)

    /** Keeps the settings in memory. For tests and previews. */
    public class InMemory(
        cleanup: Boolean = false,
        updates: Boolean = true,
    ) : DeviceSettings {
        override val cleanupOldFiles: MutableStateFlow<Boolean> = MutableStateFlow(cleanup)
        override val checkForUpdates: MutableStateFlow<Boolean> = MutableStateFlow(updates)
        override val lastUpdateCheck: MutableStateFlow<Instant?> = MutableStateFlow(null)
        override val syncFrequency: MutableStateFlow<SyncFrequency> = MutableStateFlow(SyncFrequency.NORMAL)
        override val onBatteryOnlyOnDemand: MutableStateFlow<Boolean> = MutableStateFlow(true)
        override val sendDelay: MutableStateFlow<SendDelay> = MutableStateFlow(SendDelay.SECONDS_30)
        override val reduceMotion: MutableStateFlow<Boolean> = MutableStateFlow(false)
        override val allFolders: MutableStateFlow<Boolean> = MutableStateFlow(false)

        override suspend fun setAllFolders(enabled: Boolean) {
            allFolders.value = enabled
        }

        override suspend fun setReduceMotion(enabled: Boolean) {
            reduceMotion.value = enabled
        }

        override val keepRunningInTray: MutableStateFlow<Boolean> = MutableStateFlow(true)
        override val trayNoticeShown: MutableStateFlow<Boolean> = MutableStateFlow(false)

        override suspend fun setKeepRunningInTray(enabled: Boolean) {
            keepRunningInTray.value = enabled
        }

        override suspend fun setTrayNoticeShown() {
            trayNoticeShown.value = true
        }

        override val lastBackgroundSync: MutableStateFlow<Instant?> = MutableStateFlow(null)

        override suspend fun setLastBackgroundSync(at: Instant) {
            lastBackgroundSync.value = at
        }

        override suspend fun setSyncFrequency(frequency: SyncFrequency) {
            syncFrequency.value = frequency
        }

        override suspend fun setOnBatteryOnlyOnDemand(enabled: Boolean) {
            onBatteryOnlyOnDemand.value = enabled
        }

        override suspend fun setSendDelay(delay: SendDelay) {
            sendDelay.value = delay
        }

        override suspend fun setLastUpdateCheck(at: Instant) {
            lastUpdateCheck.value = at
        }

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
    override val lastUpdateCheck: Flow<Instant?> =
        store.data.map { prefs ->
            prefs[LAST_CHECK]?.let(Instant::fromEpochMilliseconds)
        }

    override val syncFrequency: Flow<SyncFrequency> =
        store.data.map { prefs ->
            SyncFrequency.entries.firstOrNull { it.name == prefs[FREQUENCY] }
                ?: SyncFrequency.NORMAL
        }
    override val onBatteryOnlyOnDemand: Flow<Boolean> = store.data.map { it[ON_BATTERY] ?: true }
    override val sendDelay: Flow<SendDelay> =
        store.data.map { prefs ->
            SendDelay.entries.firstOrNull { it.name == prefs[SEND_DELAY] } ?: SendDelay.SECONDS_30
        }

    override val reduceMotion: Flow<Boolean> = store.data.map { it[REDUCE_MOTION] ?: false }
    override val allFolders: Flow<Boolean> = store.data.map { it[ALL_FOLDERS] ?: false }

    override suspend fun setAllFolders(enabled: Boolean) {
        store.edit { it[ALL_FOLDERS] = enabled }
    }

    override suspend fun setReduceMotion(enabled: Boolean) {
        store.edit { it[REDUCE_MOTION] = enabled }
    }

    override val keepRunningInTray: Flow<Boolean> = store.data.map { it[KEEP_IN_TRAY] ?: true }
    override val trayNoticeShown: Flow<Boolean> = store.data.map { it[TRAY_NOTICE] ?: false }

    override suspend fun setKeepRunningInTray(enabled: Boolean) {
        store.edit { it[KEEP_IN_TRAY] = enabled }
    }

    override suspend fun setTrayNoticeShown() {
        store.edit { it[TRAY_NOTICE] = true }
    }

    override val lastBackgroundSync: Flow<Instant?> =
        store.data.map { prefs -> prefs[LAST_BACKGROUND_SYNC]?.let(Instant::fromEpochMilliseconds) }

    override suspend fun setLastBackgroundSync(at: Instant) {
        store.edit { it[LAST_BACKGROUND_SYNC] = at.toEpochMilliseconds() }
    }

    override suspend fun setLastUpdateCheck(at: Instant) {
        store.edit { it[LAST_CHECK] = at.toEpochMilliseconds() }
    }

    override suspend fun setSyncFrequency(frequency: SyncFrequency) {
        store.edit { it[FREQUENCY] = frequency.name }
    }

    override suspend fun setOnBatteryOnlyOnDemand(enabled: Boolean) {
        store.edit { it[ON_BATTERY] = enabled }
    }

    override suspend fun setSendDelay(delay: SendDelay) {
        store.edit { it[SEND_DELAY] = delay.name }
    }

    override suspend fun setCleanupOldFiles(enabled: Boolean) {
        store.edit { it[CLEANUP] = enabled }
    }

    override suspend fun setCheckForUpdates(enabled: Boolean) {
        store.edit { it[UPDATES] = enabled }
    }

    private companion object {
        val CLEANUP = booleanPreferencesKey("cleanup_old_files")
        val UPDATES = booleanPreferencesKey("check_for_updates")
        val LAST_CHECK = longPreferencesKey("last_update_check")
        val FREQUENCY = stringPreferencesKey("sync_frequency")
        val ON_BATTERY = booleanPreferencesKey("on_battery_only_on_demand")
        val SEND_DELAY = stringPreferencesKey("send_delay")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val ALL_FOLDERS = booleanPreferencesKey("all_folders")
        val KEEP_IN_TRAY = booleanPreferencesKey("keep_running_in_tray")
        val TRAY_NOTICE = booleanPreferencesKey("tray_notice_shown")
        val LAST_BACKGROUND_SYNC = longPreferencesKey("last_background_sync")
    }
}

/** The current value of [DeviceSettings.cleanupOldFiles]. */
internal suspend fun DeviceSettings.cleanupEnabled(): Boolean = cleanupOldFiles.first()
