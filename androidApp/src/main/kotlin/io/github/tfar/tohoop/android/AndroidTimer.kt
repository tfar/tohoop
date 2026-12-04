package io.github.tfar.tohoop.android

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.tfar.tohoop.core.data.ActiveTimer
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.TimerController
import io.github.tfar.tohoop.core.data.TimerNotifier
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.ui.clockText
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.timer_channel
import io.github.tfar.tohoop.core.ui.resources.timer_finish
import io.github.tfar.tohoop.core.ui.resources.timer_pause
import io.github.tfar.tohoop.core.ui.resources.timer_paused
import io.github.tfar.tohoop.core.ui.resources.timer_resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.context.GlobalContext
import org.koin.core.qualifier.named
import kotlin.time.Clock

/**
 * My running or paused timer as an ongoing notification with Pause or Resume and Finish
 * (ADR-0053 outcome). A running timer counts with the system chronometer, so the app does not
 * update it each second. Without the notification permission it shows nothing.
 */
internal class AndroidTimerNotifier(
    private val context: Context,
) : TimerNotifier {
    private val manager = NotificationManagerCompat.from(context)

    override suspend fun show(timer: ActiveTimer?) {
        if (timer == null) {
            manager.cancel(NOTIFICATION_ID)
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        manager.createNotificationChannel(
            NotificationChannelCompat
                .Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(Res.string.timer_channel))
                .build(),
        )
        val since = timer.runningSince
        val builder =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(timer.title)
                .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open())
        if (since != null) {
            builder
                .setUsesChronometer(true)
                .setShowWhen(true)
                .setWhen((since - timer.before).toEpochMilliseconds())
                .addAction(0, getString(Res.string.timer_pause), action(TimerActionReceiver.PAUSE, timer))
        } else {
            builder
                .setShowWhen(false)
                .setContentText("${clockText(timer.before)} · ${getString(Res.string.timer_paused)}")
                .addAction(0, getString(Res.string.timer_resume), action(TimerActionReceiver.RESUME, timer))
        }
        builder.addAction(0, getString(Res.string.timer_finish), action(TimerActionReceiver.FINISH, timer))
        manager.notify(NOTIFICATION_ID, builder.build())
    }

    private fun open(): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun action(
        kind: String,
        timer: ActiveTimer,
    ): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            kind.hashCode(),
            Intent(context, TimerActionReceiver::class.java)
                .setAction(kind)
                .putExtra(EXTRA_FOLDER, timer.folder)
                .putExtra(EXTRA_TASK, timer.task.value),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    companion object {
        const val EXTRA_FOLDER = "io.github.tfar.tohoop.TIMER_FOLDER"
        const val EXTRA_TASK = "io.github.tfar.tohoop.TIMER_TASK"
        private const val CHANNEL_ID = "timer"
        private const val NOTIFICATION_ID = 0x7133
    }
}

/** Pause, Resume or Finish from the timer notification. Only our own PendingIntents reach it. */
internal class TimerActionReceiver :
    BroadcastReceiver(),
    KoinComponent {
    private val scope: CoroutineScope by inject(named(APP_SCOPE))

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val folder = intent.getStringExtra(AndroidTimerNotifier.EXTRA_FOLDER) ?: return
        val task = intent.getStringExtra(AndroidTimerNotifier.EXTRA_TASK)?.let(::TaskId) ?: return
        val pending = goAsync()
        scope.launch {
            try {
                val koin = GlobalContext.get()
                val controller = TimerController(koin.get<SessionManager>()::allSessions, koin.get(), koin.get<Clock>())
                when (intent.action) {
                    PAUSE -> controller.pause(folder)
                    RESUME -> controller.resume(folder, task)
                    FINISH -> controller.finish(folder, task)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val PAUSE = "io.github.tfar.tohoop.TIMER_PAUSE"
        const val RESUME = "io.github.tfar.tohoop.TIMER_RESUME"
        const val FINISH = "io.github.tfar.tohoop.TIMER_FINISH"
    }
}
