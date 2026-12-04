package io.github.tfar.tohoop.android

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.tfar.tohoop.core.data.DueReminder
import io.github.tfar.tohoop.core.data.ReminderController
import io.github.tfar.tohoop.core.data.ReminderNotifier
import io.github.tfar.tohoop.core.data.ReminderScheduler
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.ui.resources.Res
import io.github.tfar.tohoop.core.ui.resources.plan_done
import io.github.tfar.tohoop.core.ui.resources.reminder_channel
import io.github.tfar.tohoop.core.ui.resources.reminder_snooze
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.context.GlobalContext
import org.koin.core.qualifier.named
import kotlin.time.Instant

/** Personal reminders as notifications with Done and Snooze (ADR-0044). */
internal class AndroidReminderNotifier(
    private val context: Context,
) : ReminderNotifier {
    private val manager = NotificationManagerCompat.from(context)

    override suspend fun show(reminder: DueReminder): Boolean {
        // Without the notification permission, show nothing; the reminder comes again later.
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        manager.createNotificationChannel(
            NotificationChannelCompat
                .Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(getString(Res.string.reminder_channel))
                .build(),
        )
        val id = reminder.key.hashCode()
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(reminder.title)
                .setContentText(reminder.listName)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(open())
                .addAction(0, getString(Res.string.plan_done), action(ReminderActionReceiver.DONE, reminder, id))
                .addAction(
                    0,
                    getString(Res.string.reminder_snooze),
                    action(ReminderActionReceiver.SNOOZE, reminder, id),
                ).build()
        manager.notify(id, notification)
        return true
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
        reminder: DueReminder,
        id: Int,
    ): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            "$kind${reminder.key}".hashCode(),
            Intent(context, ReminderActionReceiver::class.java)
                .setAction(kind)
                .putExtra(EXTRA_KEY, reminder.key)
                .putExtra(EXTRA_FOLDER, reminder.folder)
                .putExtra(EXTRA_TASK, reminder.task.value)
                .putExtra(EXTRA_NOTIFICATION, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    companion object {
        const val EXTRA_KEY = "io.github.tfar.tohoop.REMINDER_KEY"
        const val EXTRA_FOLDER = "io.github.tfar.tohoop.REMINDER_FOLDER"
        const val EXTRA_TASK = "io.github.tfar.tohoop.REMINDER_TASK"
        const val EXTRA_NOTIFICATION = "io.github.tfar.tohoop.REMINDER_NOTIFICATION"
        private const val CHANNEL_ID = "reminders"
    }
}

/**
 * Wakes the app for the next reminder with an inexact alarm: it needs no "Alarms & reminders"
 * permission and may be some minutes late in deep sleep (ADR-0044 rule 5).
 */
internal class AlarmReminderScheduler(
    private val context: Context,
) : ReminderScheduler {
    override fun schedule(at: Instant?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, ReminderAlarmReceiver::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        if (at == null) {
            alarms.cancel(intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilliseconds(), intent)
        }
    }
}

/** The reminder controller of the app, built from Koin. */
internal fun reminderController(): ReminderController {
    val koin = GlobalContext.get()
    val sessions = koin.get<SessionManager>()
    return ReminderController(sessions::allSessions, koin.get(), koin.get(), koin.get(), koin.get())
}

/** The alarm for the next reminder went off: show what is due and plan the next one. */
internal class ReminderAlarmReceiver :
    BroadcastReceiver(),
    KoinComponent {
    private val scope: CoroutineScope by inject(named(APP_SCOPE))

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val pending = goAsync()
        scope.launch {
            try {
                reminderController().refresh()
            } finally {
                pending.finish()
            }
        }
    }
}

/** Done or Snooze from a reminder notification. Only our own PendingIntents reach it. */
internal class ReminderActionReceiver :
    BroadcastReceiver(),
    KoinComponent {
    private val scope: CoroutineScope by inject(named(APP_SCOPE))

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val key = intent.getStringExtra(AndroidReminderNotifier.EXTRA_KEY) ?: return
        NotificationManagerCompat
            .from(
                context,
            ).cancel(intent.getIntExtra(AndroidReminderNotifier.EXTRA_NOTIFICATION, 0))
        val pending = goAsync()
        scope.launch {
            try {
                val controller = reminderController()
                when (intent.action) {
                    DONE -> {
                        val folder = intent.getStringExtra(AndroidReminderNotifier.EXTRA_FOLDER)
                        val task = intent.getStringExtra(AndroidReminderNotifier.EXTRA_TASK)
                        if (folder != null && task != null) controller.done(folder, TaskId(task))
                    }

                    SNOOZE -> {
                        controller.snooze(key)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val DONE = "io.github.tfar.tohoop.REMINDER_DONE"
        const val SNOOZE = "io.github.tfar.tohoop.REMINDER_SNOOZE"
    }
}
