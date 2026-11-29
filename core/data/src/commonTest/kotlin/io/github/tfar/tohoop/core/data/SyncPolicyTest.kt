package io.github.tfar.tohoop.core.data

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SyncPolicyTest {
    private val settings = DeviceSettings.InMemory()

    private fun policy(
        powerSave: Boolean = false,
        onBattery: Boolean = false,
    ) = SyncPolicy(
        object : PowerState {
            override fun isPowerSaveMode() = powerSave

            override fun isOnBattery() = onBattery
        },
        settings,
    )

    private suspend fun SyncPolicy.skips() = SyncTrigger.entries.associateWith { skip(it) }

    @Test
    fun onMainsPowerEverythingRuns() =
        runTest {
            assertEquals(SyncTrigger.entries.associateWith { null }, policy().skips())
        }

    @Test
    fun onBatteryOnlyTheTimerWaits() =
        runTest {
            val skips = policy(onBattery = true).skips()
            assertEquals(SyncOutcome.SkippedOnBattery, skips[SyncTrigger.TIMER])
            assertEquals(listOf(SyncTrigger.TIMER), skips.filterValues { it != null }.keys.toList())
        }

    @Test
    fun onBatteryWithTheSettingOffTheTimerRuns() =
        runTest {
            settings.setOnBatteryOnlyOnDemand(false)
            assertEquals(null, policy(onBattery = true).skip(SyncTrigger.TIMER))
        }

    @Test
    fun manualOnlyStopsTheTimerOnly() =
        runTest {
            settings.setSyncFrequency(SyncFrequency.MANUAL)
            val skips = policy().skips()
            assertEquals(SyncOutcome.SkippedManualOnly, skips[SyncTrigger.TIMER])
            assertEquals(listOf(SyncTrigger.TIMER), skips.filterValues { it != null }.keys.toList())
        }

    @Test
    fun powerSaveStillSendsLocalChangesAndManualSyncs() =
        runTest {
            val skips = policy(powerSave = true, onBattery = true).skips()
            assertEquals(null, skips[SyncTrigger.MANUAL])
            assertEquals(null, skips[SyncTrigger.LOCAL_CHANGES])
            listOf(SyncTrigger.APP_START, SyncTrigger.TIMER, SyncTrigger.DAILY_SUMMARY)
                .forEach { assertEquals(SyncOutcome.SkippedPowerSave, skips[it], it.name) }
        }
}
