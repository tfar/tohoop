package io.github.tfar.tohoop.android

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.tfar.tohoop.core.data.SummaryNotifier
import io.github.tfar.tohoop.core.model.DueSummary
import io.github.tfar.tohoop.notifications.SummaryText
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.summary_channel_description
import io.github.tfar.tohoop.resources.summary_channel_name
import org.jetbrains.compose.resources.getString

/** The daily summary as an Android notification (ADR-0013). */
internal class AndroidSummaryNotifier(
    private val context: Context,
) : SummaryNotifier {
    private val manager = NotificationManagerCompat.from(context)

    override suspend fun show(summary: DueSummary) {
        // POST_NOTIFICATIONS is a runtime permission (Android 13+, below our minSdk 34). Without it, show nothing.
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel()
        val text = SummaryText.of(summary)
        val date = summary.date.toString()
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(text.title)
                .setContentText(text.text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text.text))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                // The launcher badge shows this number (ADR-0025). Android has no badge without a notification.
                .setNumber(summary.tasks.size)
                .setBadgeIconType(NotificationCompat.BADGE_ICON_SMALL)
                // Refreshes with the same summary must not sound again.
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(openApp(date))
                .setDeleteIntent(dismissed(date))
                .build()
        manager.notify(NOTIFICATION_ID, notification)
    }

    override suspend fun cancel() {
        manager.cancel(NOTIFICATION_ID)
    }

    private suspend fun ensureChannel() {
        val channel =
            NotificationChannelCompat
                .Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(getString(Res.string.summary_channel_name))
                .setDescription(getString(Res.string.summary_channel_description))
                .setShowBadge(true)
                .build()
        manager.createNotificationChannel(channel)
    }

    private fun openApp(date: String): PendingIntent =
        PendingIntent.getActivity(
            context,
            REQUEST_OPEN,
            Intent(
                context,
                MainActivity::class.java,
            ).putExtra(EXTRA_SUMMARY_DATE, date).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun dismissed(date: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_DISMISS,
            Intent(context, SummaryDismissReceiver::class.java).putExtra(EXTRA_SUMMARY_DATE, date),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    companion object {
        const val EXTRA_SUMMARY_DATE = "io.github.tfar.tohoop.SUMMARY_DATE"
        private const val CHANNEL_ID = "daily-summary"
        private const val NOTIFICATION_ID = 1
        private const val REQUEST_OPEN = 1
        private const val REQUEST_DISMISS = 2
    }
}
