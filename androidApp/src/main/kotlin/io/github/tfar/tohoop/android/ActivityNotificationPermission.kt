package io.github.tfar.tohoop.android

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import io.github.tfar.tohoop.core.ui.NotificationPermission
import kotlinx.coroutines.CompletableDeferred

/**
 * Asks for POST_NOTIFICATIONS through the activity. Create it while the activity is created:
 * result launchers must register before the activity starts.
 */
internal class ActivityNotificationPermission(
    private val activity: ComponentActivity,
) : NotificationPermission {
    private var pending: CompletableDeferred<Boolean>? = null
    private val launcher =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            pending?.complete(granted)
            pending = null
        }

    override fun isGranted(): Boolean =
        ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    override suspend fun request(): Boolean {
        if (isGranted()) return true
        val result = CompletableDeferred<Boolean>().also { pending = it }
        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        return result.await()
    }
}
