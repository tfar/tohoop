package io.github.tfar.tohoop.core.data

import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

/**
 * Power state on desktop, read from OS tools and cached for one minute:
 * - macOS: Low Power Mode from `pmset -g`, battery use from `pmset -g batt`.
 * - Windows: battery use from the .NET power status in PowerShell. Power save is unknown.
 * - Linux and errors: "unknown", which counts as mains power without power save.
 */
internal class DesktopPowerState(
    private val os: DesktopOs,
    private val run: (List<String>) -> String? = ::runTool,
) : PowerState {
    private val powerSave = Cached { os == DesktopOs.MAC_OS && run(PMSET)?.let(::isLowPowerMode) == true }
    private val onBattery =
        Cached {
            when (os) {
                DesktopOs.MAC_OS -> run(PMSET_BATTERY)?.let(::isMacOnBattery) == true
                DesktopOs.WINDOWS -> run(POWERSHELL_LINE_STATUS)?.let(::isWindowsOnBattery) == true
                DesktopOs.LINUX -> false
            }
        }

    override fun isPowerSaveMode(): Boolean = powerSave.get()

    override fun isOnBattery(): Boolean = onBattery.get()

    private class Cached(
        private val read: () -> Boolean,
    ) {
        private var value = false
        private var readAt: TimeSource.Monotonic.ValueTimeMark? = null

        @Synchronized
        fun get(): Boolean {
            val last = readAt
            if (last == null || last.elapsedNow() > CACHE_TIME) {
                value = read()
                readAt = TimeSource.Monotonic.markNow()
            }
            return value
        }
    }

    companion object {
        private val CACHE_TIME = 1.minutes
        private const val TIMEOUT_SECONDS = 3L
        private val LOW_POWER_ON = Regex("""(?m)^\s*lowpowermode\s+1\s*$""")
        private val PMSET = listOf("pmset", "-g")
        private val PMSET_BATTERY = listOf("pmset", "-g", "batt")
        private val POWERSHELL_LINE_STATUS =
            listOf(
                "powershell",
                "-NoProfile",
                "-NonInteractive",
                "-Command",
                "Add-Type -AssemblyName System.Windows.Forms; " +
                    "[System.Windows.Forms.SystemInformation]::PowerStatus.PowerLineStatus",
            )

        fun isLowPowerMode(pmset: String): Boolean = LOW_POWER_ON.containsMatchIn(pmset)

        /** `pmset -g batt` starts with "Now drawing from 'Battery Power'" or "'AC Power'". */
        fun isMacOnBattery(pmsetBattery: String): Boolean = "'Battery Power'" in pmsetBattery

        /** PowerLineStatus is "Online", "Offline" or "Unknown". Offline means on battery. */
        fun isWindowsOnBattery(lineStatus: String): Boolean = lineStatus.trim() == "Offline"

        /** Runs a fixed OS tool. No user input reaches the command line. */
        private fun runTool(command: List<String>): String? =
            runCatching {
                val process = ProcessBuilder(command).redirectErrorStream(true).start()
                val finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                if (!finished) process.destroy()
                if (finished) process.inputStream.bufferedReader().readText() else null
            }.getOrNull()
    }
}
