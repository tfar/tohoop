package io.github.tfar.tohoop.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tfar.tohoop.core.data.AvailableUpdate
import io.github.tfar.tohoop.core.data.DeviceSettings
import io.github.tfar.tohoop.core.data.SendDelay
import io.github.tfar.tohoop.core.data.SyncFrequency
import io.github.tfar.tohoop.core.data.UpdateCheck
import io.github.tfar.tohoop.core.data.UpdateChecker
import io.github.tfar.tohoop.core.data.UpdateDownload
import io.github.tfar.tohoop.core.data.UpdateInstaller
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the update section shows. */
public sealed interface UpdateStatus {
    public data object Idle : UpdateStatus

    public data object Checking : UpdateStatus

    public data object UpToDate : UpdateStatus

    public data object NotSupported : UpdateStatus

    public data class Available(
        val update: AvailableUpdate,
    ) : UpdateStatus

    public data class Downloading(
        val update: AvailableUpdate,
        val progress: Float,
    ) : UpdateStatus

    /** The installer is open. */
    public data object Installing : UpdateStatus

    /** A signature or hash did not match. Nothing was installed. */
    public data object Untrusted : UpdateStatus

    public data object Failed : UpdateStatus
}

public data class SettingsUiState(
    val version: String = "",
    val checkForUpdates: Boolean = true,
    val cleanupOldFiles: Boolean = false,
    val update: UpdateStatus = UpdateStatus.Idle,
    val sync: SyncSettingsUi = SyncSettingsUi(),
    /** No animations or effects on this device (ADR-0023). */
    val reduceMotion: Boolean = false,
)

/** The on/off settings of this device. */
private data class Toggles(
    val checkForUpdates: Boolean,
    val cleanupOldFiles: Boolean,
    val reduceMotion: Boolean,
)

/** The sync settings of this device. */
public data class SyncSettingsUi(
    val frequency: SyncFrequency = SyncFrequency.NORMAL,
    val onBatteryOnlyOnDemand: Boolean = true,
    val sendDelay: SendDelay = SendDelay.SECONDS_30,
)

/** Settings of this device (ADR-0014, ADR-0016). */
public class SettingsViewModel(
    private val settings: DeviceSettings,
    private val updates: UpdateChecker,
    private val installer: UpdateInstaller,
) : ViewModel() {
    private val status = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)

    private val syncSettings =
        combine(settings.syncFrequency, settings.onBatteryOnlyOnDemand, settings.sendDelay, ::SyncSettingsUi)

    private val toggles =
        combine(settings.checkForUpdates, settings.cleanupOldFiles, settings.reduceMotion, ::Toggles)

    public val state: StateFlow<SettingsUiState> =
        combine(
            toggles,
            status,
            updates.available,
            syncSettings,
        ) { toggles, current, available, sync ->
            val shown =
                if (current == UpdateStatus.Idle &&
                    available != null
                ) {
                    UpdateStatus.Available(available)
                } else {
                    current
                }
            SettingsUiState(
                updates.currentVersion.toString(),
                toggles.checkForUpdates,
                toggles.cleanupOldFiles,
                shown,
                sync,
                toggles.reduceMotion,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, SettingsUiState(version = updates.currentVersion.toString()))

    public fun onCheckForUpdates(enabled: Boolean) {
        viewModelScope.launch { settings.setCheckForUpdates(enabled) }
    }

    public fun onCleanupOldFiles(enabled: Boolean) {
        viewModelScope.launch { settings.setCleanupOldFiles(enabled) }
    }

    public fun onReduceMotion(enabled: Boolean) {
        viewModelScope.launch { settings.setReduceMotion(enabled) }
    }

    public fun onSyncFrequency(frequency: SyncFrequency) {
        viewModelScope.launch { settings.setSyncFrequency(frequency) }
    }

    public fun onBatteryOnlyOnDemand(enabled: Boolean) {
        viewModelScope.launch { settings.setOnBatteryOnlyOnDemand(enabled) }
    }

    public fun onSendDelay(delay: SendDelay) {
        viewModelScope.launch { settings.setSendDelay(delay) }
    }

    public fun onCheckNow() {
        status.value = UpdateStatus.Checking
        viewModelScope.launch {
            status.value =
                when (val result = updates.check(force = true)) {
                    is UpdateCheck.Available -> UpdateStatus.Available(result.update)
                    UpdateCheck.UpToDate -> UpdateStatus.UpToDate
                    UpdateCheck.NotSupported -> UpdateStatus.NotSupported
                    UpdateCheck.Untrusted -> UpdateStatus.Untrusted
                    is UpdateCheck.Failed, UpdateCheck.Disabled, UpdateCheck.NotDue -> UpdateStatus.Failed
                }
        }
    }

    public fun onInstall(update: AvailableUpdate) {
        status.value = UpdateStatus.Downloading(update, 0f)
        viewModelScope.launch {
            val result =
                updates.download(
                    update,
                ) { progress -> status.update { UpdateStatus.Downloading(update, progress) } }
            status.value =
                when (result) {
                    is UpdateDownload.Verified -> {
                        installer.install(result.path)
                        UpdateStatus.Installing
                    }

                    UpdateDownload.Untrusted -> {
                        UpdateStatus.Untrusted
                    }

                    is UpdateDownload.Failed -> {
                        UpdateStatus.Failed
                    }
                }
        }
    }
}
