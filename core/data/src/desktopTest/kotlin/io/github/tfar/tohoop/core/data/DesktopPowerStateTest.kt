package io.github.tfar.tohoop.core.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopPowerStateTest {
    private val macBattery =
        "Now drawing from 'Battery Power'\n" +
            " -InternalBattery-0 (id=1234)\t81%; discharging; 5:12 remaining present: true\n"
    private val macCharger =
        "Now drawing from 'AC Power'\n -InternalBattery-0 (id=1234)\t100%; charged; 0:00 remaining\n"

    @Test
    fun readsMacBatteryState() {
        assertTrue(DesktopPowerState.isMacOnBattery(macBattery))
        assertFalse(DesktopPowerState.isMacOnBattery(macCharger))
        assertFalse(DesktopPowerState.isMacOnBattery("No batteries available.\n"))
    }

    @Test
    fun readsWindowsLineStatus() {
        assertTrue(DesktopPowerState.isWindowsOnBattery("Offline\r\n"))
        assertFalse(DesktopPowerState.isWindowsOnBattery("Online\r\n"))
        assertFalse(DesktopPowerState.isWindowsOnBattery("Unknown\r\n"))
    }

    @Test
    fun readsMacLowPowerMode() {
        assertTrue(DesktopPowerState.isLowPowerMode("System-wide power settings:\n lowpowermode         1\n"))
        assertFalse(DesktopPowerState.isLowPowerMode(" lowpowermode         0\n"))
    }

    @Test
    fun usesTheToolPerSystemAndCachesTheResult() {
        val commands = mutableListOf<List<String>>()
        val mac =
            DesktopPowerState(DesktopOs.MAC_OS) { command ->
                commands += command
                if (command.last() == "batt") macBattery else ""
            }
        assertTrue(mac.isOnBattery())
        assertTrue(mac.isOnBattery())
        assertEquals(listOf(listOf("pmset", "-g", "batt")), commands)

        val failing = DesktopPowerState(DesktopOs.WINDOWS) { null }
        assertFalse(failing.isOnBattery(), "an error counts as mains power")
        assertFalse(DesktopPowerState(DesktopOs.LINUX) { error("not called") }.isOnBattery())
    }
}
