package io.github.tfar.tohoop.core.data

import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

/**
 * Power save mode on desktop. macOS reports Low Power Mode through `pmset -g`. Windows and
 * Linux report "unknown" (false) for now. The result is cached for one minute.
 */
internal class DesktopPowerState(
    private val os: DesktopOs,
) : PowerState {
    private var cached: Boolean = false
    private var checkedAt: TimeSource.Monotonic.ValueTimeMark? = null

    override fun isPowerSaveMode(): Boolean {
        val last = checkedAt
        if (last == null || last.elapsedNow() > CACHE_TIME) {
            cached = if (os == DesktopOs.MAC_OS) readMacLowPowerMode() else false
            checkedAt = TimeSource.Monotonic.markNow()
        }
        return cached
    }

    private fun readMacLowPowerMode(): Boolean =
        runCatching {
            val process = ProcessBuilder("pmset", "-g").redirectErrorStream(true).start()
            val finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            val output = if (finished) process.inputStream.bufferedReader().readText() else ""
            if (!finished) process.destroy()
            LOW_POWER_ON.containsMatchIn(output)
        }.getOrDefault(false)

    private companion object {
        val CACHE_TIME = 1.minutes
        const val TIMEOUT_SECONDS = 2L
        val LOW_POWER_ON = Regex("""(?m)^\s*lowpowermode\s+1\s*$""")
    }
}
