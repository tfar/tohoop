package io.github.tfar.tohoop.android

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.core.content.ContextCompat
import io.github.tfar.tohoop.core.ui.LocalNetworkPermission
import io.github.tfar.tohoop.core.webdav.LocalAddresses
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * Android 17 blocks connections to the local network without ACCESS_LOCAL_NETWORK (ADR-0012).
 * Earlier versions allow them with INTERNET. Create it while the activity is created: result
 * launchers must register before the activity starts.
 */
internal class ActivityLocalNetworkPermission(
    private val activity: ComponentActivity,
    private val io: CoroutineDispatcher,
) : LocalNetworkPermission {
    private var pending: CompletableDeferred<Boolean>? = null
    private val launcher =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            pending?.complete(granted)
            pending = null
        }

    override suspend fun isNeededFor(host: String): Boolean =
        hasLocalNetworkPermission() && !isGranted() && isOnLocalNetwork(host)

    override suspend fun request(): Boolean {
        if (!hasLocalNetworkPermission() || isGranted()) return true
        val result = CompletableDeferred<Boolean>().also { pending = it }
        launcher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        return result.await()
    }

    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.CINNAMON_BUN)
    private fun hasLocalNetworkPermission(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN

    private fun isGranted(): Boolean =
        hasLocalNetworkPermission() &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_LOCAL_NETWORK) ==
            PackageManager.PERMISSION_GRANTED

    /** Resolves [host]; an IP address resolves without DNS. Unknown hosts fail later in the login. */
    private suspend fun isOnLocalNetwork(host: String): Boolean {
        if (LocalAddresses.isLocalName(host)) return true
        val addresses =
            withContext(io) {
                try {
                    InetAddress.getAllByName(host).toList()
                } catch (expected: UnknownHostException) {
                    emptyList()
                }
            }
        return addresses.any { LocalAddresses.isLocal(it.address) }
    }
}
