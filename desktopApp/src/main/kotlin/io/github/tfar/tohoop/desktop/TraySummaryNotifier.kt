package io.github.tfar.tohoop.desktop

import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.TrayState
import io.github.tfar.tohoop.core.data.SummaryNotifier
import io.github.tfar.tohoop.core.model.DueSummary
import io.github.tfar.tohoop.notifications.SummaryText

/**
 * The daily summary as a tray notification while the app runs (ADR-0013, option E1). The OS
 * owns shown tray notifications, so [cancel] cannot close one.
 */
internal class TraySummaryNotifier(
    private val tray: TrayState,
    private val badge: DesktopBadge,
) : SummaryNotifier {
    override suspend fun show(summary: DueSummary) {
        val text = SummaryText.of(summary)
        tray.sendNotification(Notification(text.title, text.text, Notification.Type.Info))
    }

    override suspend fun cancel(): Unit = Unit

    /** Dock or taskbar badge and tray tooltip (ADR-0025). */
    override suspend fun badge(count: Int) {
        badge.update(count)
    }
}
