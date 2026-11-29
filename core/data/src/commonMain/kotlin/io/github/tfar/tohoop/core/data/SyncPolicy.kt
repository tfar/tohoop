package io.github.tfar.tohoop.core.data

/** Decides if a sync runs now. One place for the power rules of all sync triggers. */
internal class SyncPolicy(
    private val power: PowerState,
) {
    /** Null if a sync started by [trigger] runs now, otherwise the outcome that explains the skip. */
    fun skip(trigger: SyncTrigger): SyncOutcome? =
        if (trigger == SyncTrigger.AUTOMATIC && power.isPowerSaveMode()) SyncOutcome.SkippedPowerSave else null
}
