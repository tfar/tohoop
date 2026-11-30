package io.github.tfar.tohoop.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.Taskbar
import java.awt.Window
import java.awt.image.BufferedImage
import javax.swing.SwingUtilities

/**
 * The due count on the app icon (ADR-0025): the dock badge on macOS, the taskbar overlay on
 * Windows. The tray tooltip and menu read [count].
 */
internal class DesktopBadge {
    private val countFlow = MutableStateFlow(0)

    /** Due and overdue tasks, 0 for none. */
    val count: StateFlow<Int> = countFlow.asStateFlow()

    /** The main window, for the Windows overlay. Set once the window exists. */
    @Volatile
    var window: Window? = null

    fun update(value: Int) {
        countFlow.value = value
        // AWT wants its calls on the event dispatch thread.
        SwingUtilities.invokeLater(::apply)
    }

    /** Shows the current count on the icon. Systems without a badge feature show nothing. */
    fun apply() {
        if (!Taskbar.isTaskbarSupported()) return
        val taskbar = Taskbar.getTaskbar()
        val value = countFlow.value
        val target = window
        when {
            taskbar.isSupported(Taskbar.Feature.ICON_BADGE_NUMBER) -> {
                taskbar.setIconBadge(value.takeIf { it > 0 }?.toString())
            }

            taskbar.isSupported(Taskbar.Feature.ICON_BADGE_IMAGE_WINDOW) && target != null -> {
                taskbar.setWindowIconBadge(target, value.takeIf { it > 0 }?.let(::badgeImage))
            }
        }
    }
}

/**
 * A round badge with the number, for the Windows taskbar overlay. This is an AWT image for
 * the operating system, not app UI, so the Material 3 error color is fixed here.
 */
private fun badgeImage(value: Int): BufferedImage {
    val image = BufferedImage(BADGE_SIZE, BADGE_SIZE, BufferedImage.TYPE_INT_ARGB)
    val graphics = image.createGraphics()
    graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    graphics.color = BADGE_RED
    graphics.fillOval(0, 0, BADGE_SIZE, BADGE_SIZE)
    graphics.color = Color.WHITE
    val text = if (value > MAX_SHOWN) "$MAX_SHOWN+" else value.toString()
    graphics.font = Font(Font.SANS_SERIF, Font.BOLD, if (text.length > 1) SMALL_FONT else LARGE_FONT)
    val metrics = graphics.fontMetrics
    val x = (BADGE_SIZE - metrics.stringWidth(text)) / 2
    val y = (BADGE_SIZE - metrics.height) / 2 + metrics.ascent
    graphics.drawString(text, x, y)
    graphics.dispose()
    return image
}

private const val BADGE_SIZE = 16
private const val MAX_SHOWN = 9
private const val SMALL_FONT = 9
private const val LARGE_FONT = 11
private val BADGE_RED = Color(0xB3, 0x26, 0x1E)
