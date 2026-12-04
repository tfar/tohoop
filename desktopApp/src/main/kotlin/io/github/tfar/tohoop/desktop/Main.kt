package io.github.tfar.tohoop.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.TrayState
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberWindowState
import io.github.tfar.tohoop.App
import io.github.tfar.tohoop.AppRequest
import io.github.tfar.tohoop.AppRequests
import io.github.tfar.tohoop.QuickAddApp
import io.github.tfar.tohoop.core.data.AttachmentPlatform
import io.github.tfar.tohoop.core.data.CoroutineFolderUploadScheduler
import io.github.tfar.tohoop.core.data.DeviceSettings
import io.github.tfar.tohoop.core.data.DueReminder
import io.github.tfar.tohoop.core.data.FolderUploadScheduler
import io.github.tfar.tohoop.core.data.ReminderNotifier
import io.github.tfar.tohoop.core.data.ReminderScheduler
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SummaryNotifier
import io.github.tfar.tohoop.core.data.SummaryScheduler
import io.github.tfar.tohoop.core.data.SyncTrigger
import io.github.tfar.tohoop.core.data.TimerNotifier
import io.github.tfar.tohoop.core.data.UpdateInstaller
import io.github.tfar.tohoop.core.data.desktopDataModule
import io.github.tfar.tohoop.core.model.LicenseCatalog
import io.github.tfar.tohoop.core.ui.LocalAttachmentSources
import io.github.tfar.tohoop.core.ui.LocalFileOpener
import io.github.tfar.tohoop.feature.onboarding.UrlOpener
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.app_name
import io.github.tfar.tohoop.resources.quick_add_window
import io.github.tfar.tohoop.resources.tray_still_running_text
import io.github.tfar.tohoop.resources.tray_still_running_title
import io.github.tfar.tohoop.resources.tray_tooltip
import io.github.tfar.tohoop.sharedModules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.skia.Image
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.dsl.module
import java.awt.Desktop
import java.awt.desktop.AppReopenedListener
import java.net.URI

fun main() {
    val tray = TrayState()
    val badge = DesktopBadge()
    // The installer quits the app. Compose sets the real exit once the application starts.
    var quit: () -> Unit = {}
    startKoin {
        modules(
            sharedModules() + desktopDataModule() +
                module {
                    single<UrlOpener> { BrowserUrlOpener }
                    single<SummaryNotifier> { TraySummaryNotifier(tray, badge) }
                    // The app refreshes the summary every minute while it runs (ADR-0013, option E1).
                    single<SummaryScheduler> { SummaryScheduler { } }
                    // Reminders show as tray notifications while the app runs (ADR-0044).
                    // Tray messages carry no actions.
                    single<ReminderNotifier> {
                        object : ReminderNotifier {
                            override suspend fun show(reminder: DueReminder): Boolean {
                                tray.sendNotification(
                                    Notification(reminder.title, reminder.listName, Notification.Type.Info),
                                )
                                return true
                            }
                        }
                    }
                    single<ReminderScheduler> { ReminderScheduler { } }
                    // The desktop shows the timer in the app's timer bar only (ADR-0053).
                    single<TimerNotifier> { TimerNotifier { } }
                    single { desktopUpdateTarget() }
                    // The libraries of this build, generated from the POMs (ADR-0026).
                    single { LicenseCatalog { GENERATED_LICENSES } }
                    // Attachments (ADR-0029): app data folder, picture scaling, file work off the UI thread.
                    single { AttachmentPlatform(get(), SkiaImageShrinker(), Dispatchers.IO) }
                    single<UpdateInstaller> { OpenInstallerUpdateInstaller { quit() } }
                    // Local changes go up after the send delay while the app runs. Desktop has no job scheduler.
                    single<FolderUploadScheduler> {
                        CoroutineFolderUploadScheduler(
                            CoroutineScope(SupervisorJob() + Dispatchers.Default),
                        ) { folder ->
                            val session =
                                get<SessionManager>().allSessions().firstOrNull {
                                    it.account.localId == folder
                                }
                            session?.coordinator?.sync(SyncTrigger.LOCAL_CHANGES)
                        }
                    }
                },
        )
    }
    application {
        quit = ::exitApplication
        DesktopApp(tray, badge)
    }
}

/**
 * The window, the menu bar and the tray (ADR-0025). Closing the window hides it while
 * "Keep running in the tray" is on: sync, summary and badge go on until Quit.
 */
@Composable
private fun ApplicationScope.DesktopApp(
    tray: TrayState,
    badge: DesktopBadge,
) {
    val koin = remember { GlobalContext.get() }
    val sessions = remember { koin.get<SessionManager>() }
    val settings = remember { koin.get<DeviceSettings>() }
    val scope = rememberCoroutineScope()
    var visible by remember { mutableStateOf(true) }
    var quickAdd by remember { mutableStateOf(false) }
    val keepInTray by settings.keepRunningInTray.collectAsState(initial = true)
    val due by badge.count.collectAsState()
    val actions =
        remember {
            MenuActions(
                requests = koin.get<AppRequests>(),
                syncNow = {
                    scope.launch {
                        sessions.allSessions().forEach {
                            it.coordinator.sync(
                                SyncTrigger.MANUAL,
                            )
                        }
                    }
                },
                undo = { scope.launch { (sessions.state.value as? SessionState.Connected)?.coordinator?.undo() } },
                redo = { scope.launch { (sessions.state.value as? SessionState.Connected)?.coordinator?.redo() } },
                show = { visible = true },
                quickAdd = { quickAdd = true },
                quit = ::exitApplication,
            )
        }
    val inTray = isTraySupported && keepInTray
    if (isTraySupported) AppTray(tray, due, actions)
    LaunchedEffect(actions) { MacAppEvents.install(actions) }
    if (quickAdd) QuickAddWindow(onClose = { quickAdd = false })
    Window(
        onCloseRequest = {
            if (inTray) {
                visible = false
                scope.launch { explainTrayOnce(tray, settings) }
            } else {
                exitApplication()
            }
        },
        visible = visible,
        title = stringResource(Res.string.app_name),
        icon = remember { resourceIcon("icons/window.png") },
        // Ctrl+Z undoes the newest change, Ctrl+Shift+Z redoes it; Cmd on macOS (ADR-0036).
        // Text fields handle both first.
        onKeyEvent = { event -> undoRedoKey(event, actions) },
    ) {
        LaunchedEffect(window) {
            badge.window = window
            badge.apply()
        }
        AppMenuBar(actions)
        DesktopContent()
    }
}

/** The tray icon with its menu (ADR-0025). A click opens the window. */
@Composable
private fun ApplicationScope.AppTray(
    tray: TrayState,
    due: Int,
    actions: MenuActions,
) {
    Tray(
        icon = remember { resourceIcon("icons/tray.png") },
        state = tray,
        tooltip = stringResource(Res.string.tray_tooltip, dueText(due)),
        onAction = actions.show,
        menu = { TrayMenu(due, actions) },
    )
}

/** A small window to add items without opening the main window (ADR-0030). */
@Composable
private fun QuickAddWindow(onClose: () -> Unit) {
    Window(
        onCloseRequest = onClose,
        title = stringResource(Res.string.quick_add_window),
        icon = remember { resourceIcon("icons/window.png") },
        state = rememberWindowState(size = DpSize(QUICK_ADD_WIDTH.dp, QUICK_ADD_HEIGHT.dp)),
        alwaysOnTop = true,
    ) {
        QuickAddApp(text = "", onClose = onClose)
    }
}

private const val QUICK_ADD_WIDTH = 440
private const val QUICK_ADD_HEIGHT = 560

/** The app with the desktop's attachment sources and file opener (ADR-0029). */
@Composable
private fun DesktopContent() {
    CompositionLocalProvider(
        LocalAttachmentSources provides DesktopAttachmentSources,
        LocalFileOpener provides DesktopFileOpener,
    ) { App() }
}

/** The first time the window closes into the tray, a message says that Tohoop still runs. */
private suspend fun explainTrayOnce(
    tray: TrayState,
    settings: DeviceSettings,
) {
    if (settings.trayNoticeShown.first()) return
    tray.sendNotification(
        Notification(getString(Res.string.tray_still_running_title), getString(Res.string.tray_still_running_text)),
    )
    settings.setTrayNoticeShown()
}

/** An icon from the app's resources (written by scripts/desktop-icons.py). */
private fun resourceIcon(path: String): Painter {
    val bytes =
        checkNotNull(Thread.currentThread().contextClassLoader.getResourceAsStream(path)) { "Missing resource $path" }
            .use { it.readBytes() }
    return BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
}

/** macOS app menu and dock: About, Settings and a click on the dock icon open the window (ADR-0025). */
private object MacAppEvents {
    fun install(actions: MenuActions) {
        if (!Desktop.isDesktopSupported()) return
        val desktop = Desktop.getDesktop()
        if (desktop.isSupported(Desktop.Action.APP_ABOUT)) {
            desktop.setAboutHandler { open(actions, AppRequest.ABOUT) }
        }
        if (desktop.isSupported(Desktop.Action.APP_PREFERENCES)) {
            desktop.setPreferencesHandler { open(actions, AppRequest.SETTINGS) }
        }
        if (desktop.isSupported(Desktop.Action.APP_EVENT_REOPENED)) {
            desktop.addAppEventListener(AppReopenedListener { actions.show() })
        }
    }

    private fun open(
        actions: MenuActions,
        request: AppRequest,
    ) {
        actions.show()
        actions.requests.send(request)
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

/** Runs undo for Ctrl+Z and redo for Ctrl+Shift+Z (Cmd on macOS). Returns true if it used [event]. */
private fun undoRedoKey(
    event: KeyEvent,
    actions: MenuActions,
): Boolean {
    val command =
        event.type == KeyEventType.KeyDown && event.key == Key.Z && (event.isMetaPressed || event.isCtrlPressed)
    if (command) (if (event.isShiftPressed) actions.redo else actions.undo)()
    return command
}
