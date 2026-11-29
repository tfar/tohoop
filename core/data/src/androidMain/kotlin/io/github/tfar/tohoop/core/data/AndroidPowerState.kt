package io.github.tfar.tohoop.core.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager

/** Battery saver from PowerManager. Battery use from the last battery broadcast (sticky). */
internal class AndroidPowerState(
    private val context: Context,
) : PowerState {
    private val powerManager = context.getSystemService(PowerManager::class.java)

    override fun isPowerSaveMode(): Boolean = powerManager?.isPowerSaveMode == true

    // EXTRA_PLUGGED, not "is charging": a full or charge-limited phone on a charger is not on battery.
    override fun isOnBattery(): Boolean {
        val status =
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), Context.RECEIVER_NOT_EXPORTED)
                ?: return false
        return status.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) == 0
    }
}
