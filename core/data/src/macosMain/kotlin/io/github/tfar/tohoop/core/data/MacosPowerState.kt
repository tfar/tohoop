package io.github.tfar.tohoop.core.data

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.toKString
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringGetCString
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.Foundation.NSProcessInfo
import platform.Foundation.lowPowerModeEnabled
import platform.IOKit.IOPSCopyPowerSourcesInfo
import platform.IOKit.IOPSGetProvidingPowerSourceType

/**
 * Power state on macOS from the system APIs (ADR-0033): Low Power Mode from
 * `NSProcessInfo`, battery use from IOKit. The calls are cheap, so there is no cache.
 *
 * IOKit is a C API, and Kotlin/Native marks all C interop as experimental.
 */
@OptIn(ExperimentalForeignApi::class)
internal class MacosPowerState : PowerState {
    override fun isPowerSaveMode(): Boolean = NSProcessInfo.processInfo.lowPowerModeEnabled

    override fun isOnBattery(): Boolean {
        val info = IOPSCopyPowerSourcesInfo() ?: return false
        try {
            val type = IOPSGetProvidingPowerSourceType(info)
            return type != null &&
                memScoped {
                    val buffer = allocArray<ByteVar>(BUFFER_SIZE)
                    CFStringGetCString(type, buffer, BUFFER_SIZE.toLong(), kCFStringEncodingUTF8) &&
                        buffer.toKString() == BATTERY_POWER
                }
        } finally {
            CFRelease(info)
        }
    }

    private companion object {
        /** `kIOPMBatteryPowerKey` in IOPMKeys.h. */
        const val BATTERY_POWER = "Battery Power"
        const val BUFFER_SIZE = 64
    }
}
