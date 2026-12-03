package io.github.tfar.tohoop.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.lifecycleScope
import io.github.tfar.tohoop.App
import io.github.tfar.tohoop.AppRequest
import io.github.tfar.tohoop.AppRequests
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.ui.LocalAttachmentSources
import io.github.tfar.tohoop.core.ui.LocalFileOpener
import io.github.tfar.tohoop.core.ui.LocalLocalNetworkPermission
import io.github.tfar.tohoop.core.ui.LocalNotificationPermission
import io.github.tfar.tohoop.core.ui.LocalQrScanner
import io.github.tfar.tohoop.core.ui.LocalSpeechInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
    private val permission = ActivityNotificationPermission(this)
    private val localNetwork = ActivityLocalNetworkPermission(this, Dispatchers.IO)
    private val sessions: SessionManager by inject()
    private val requests: AppRequests by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleSummaryTap(intent)
        handleListLink(intent)
        setContent {
            CompositionLocalProvider(
                LocalNotificationPermission provides permission,
                LocalLocalNetworkPermission provides localNetwork,
                LocalQrScanner provides CameraQrScanner,
                LocalAttachmentSources provides AndroidAttachmentSources,
                LocalFileOpener provides AndroidFileOpener(this),
                LocalSpeechInput provides AndroidSpeechInput,
            ) { App() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleSummaryTap(intent)
        handleListLink(intent)
    }

    /** A widget or shortcut opens a list (ADR-0030). Only once: not again after a rotation. */
    private fun handleListLink(intent: Intent) {
        val link = ListLinks.read(intent) ?: return
        intent.action = null
        requests.openList(link.folder, link.list, link.focusAdd)
    }

    /**
     * Opening the app from the summary counts as a dismissal on all of the user's devices
     * (ADR-0013). It opens "Plan the day" in All tasks (ADR-0040 rule 5).
     */
    private fun handleSummaryTap(intent: Intent) {
        val date = intent.summaryDate() ?: return
        intent.removeExtra(AndroidSummaryNotifier.EXTRA_SUMMARY_DATE)
        requests.send(AppRequest.PLAN_THE_DAY)
        lifecycleScope.launch { dismissSummary(sessions, date) }
    }
}
