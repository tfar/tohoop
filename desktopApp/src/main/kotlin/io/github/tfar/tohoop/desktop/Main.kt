package io.github.tfar.tohoop.desktop

import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.TrayState
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.isTraySupported
import io.github.tfar.tohoop.App
import io.github.tfar.tohoop.core.data.CoroutineUploadScheduler
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SummaryNotifier
import io.github.tfar.tohoop.core.data.SummaryScheduler
import io.github.tfar.tohoop.core.data.SyncTrigger
import io.github.tfar.tohoop.core.data.UpdateInstaller
import io.github.tfar.tohoop.core.data.UploadScheduler
import io.github.tfar.tohoop.core.data.desktopDataModule
import io.github.tfar.tohoop.core.ui.resources.ic_home
import io.github.tfar.tohoop.feature.onboarding.UrlOpener
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.app_name
import io.github.tfar.tohoop.sharedModules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.core.context.startKoin
import org.koin.dsl.module
import java.awt.Desktop
import java.net.URI
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

fun main() {
    val tray = TrayState()
    // The installer quits the app. Compose sets the real exit once the application starts.
    var quit: () -> Unit = {}
    startKoin {
        modules(
            sharedModules() + desktopDataModule() +
                module {
                    single<UrlOpener> { BrowserUrlOpener }
                    single<SummaryNotifier> { TraySummaryNotifier(tray) }
                    // The app refreshes the summary every minute while it runs (ADR-0013, option E1).
                    single<SummaryScheduler> { SummaryScheduler { } }
                    single { desktopUpdateTarget() }
                    single<UpdateInstaller> { OpenInstallerUpdateInstaller { quit() } }
                    // Local changes go up after the send delay while the app runs. Desktop has no job scheduler.
                    single<UploadScheduler> {
                        CoroutineUploadScheduler(CoroutineScope(SupervisorJob() + Dispatchers.Default)) {
                            val session = get<SessionManager>().state.value as? SessionState.Connected
                            session?.coordinator?.sync(SyncTrigger.LOCAL_CHANGES)
                        }
                    }
                },
        )
    }
    application {
        quit = ::exitApplication
        val title = stringResource(Res.string.app_name)
        if (isTraySupported) Tray(icon = painterResource(UiRes.drawable.ic_home), state = tray, tooltip = title)
        Window(onCloseRequest = ::exitApplication, title = title) {
            App()
        }
    }
}

/** Opens the login page in the default browser. Only HTTPS links come here (ServerUrl). */
private object BrowserUrlOpener : UrlOpener {
    override fun open(url: String) {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(URI(url))
        }
    }
}
