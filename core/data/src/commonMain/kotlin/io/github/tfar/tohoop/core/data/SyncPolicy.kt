package io.github.tfar.tohoop.core.data

import kotlinx.coroutines.flow.first

/**
 * Decides if a sync runs now. One place for the power and setting rules of all triggers.
 *
 * | Trigger | Power save | On battery, only on demand | Manual only |
 * |---|---|---|---|
 * | MANUAL, LOCAL_CHANGES | runs | runs | runs |
 * | APP_START, DAILY_SUMMARY | skipped | runs | runs |
 * | TIMER | skipped | skipped | skipped |
 */
internal class SyncPolicy(
    private val power: PowerState,
    private val settings: DeviceSettings,
) {
    /** Null if a sync started by [trigger] runs now, otherwise the outcome that explains the skip. */
    suspend fun skip(trigger: SyncTrigger): SyncOutcome? =
        when (trigger) {
            SyncTrigger.MANUAL, SyncTrigger.LOCAL_CHANGES -> {
                null
            }

            SyncTrigger.APP_START, SyncTrigger.DAILY_SUMMARY -> {
                SyncOutcome.SkippedPowerSave.takeIf { power.isPowerSaveMode() }
            }

            SyncTrigger.TIMER -> {
                skipTimer()
            }
        }

    private suspend fun skipTimer(): SyncOutcome? =
        when {
            power.isPowerSaveMode() -> SyncOutcome.SkippedPowerSave
            settings.syncFrequency.first() == SyncFrequency.MANUAL -> SyncOutcome.SkippedManualOnly
            settings.onBatteryOnlyOnDemand.first() && power.isOnBattery() -> SyncOutcome.SkippedOnBattery
            else -> null
        }
}
