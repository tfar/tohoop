package io.github.tfar.tohoop.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.MenuScope
import io.github.tfar.tohoop.AppRequest
import io.github.tfar.tohoop.AppRequests
import io.github.tfar.tohoop.core.ui.countText
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.menu_about
import io.github.tfar.tohoop.resources.menu_all_tasks
import io.github.tfar.tohoop.resources.menu_edit
import io.github.tfar.tohoop.resources.menu_file
import io.github.tfar.tohoop.resources.menu_help
import io.github.tfar.tohoop.resources.menu_lists
import io.github.tfar.tohoop.resources.menu_new_list
import io.github.tfar.tohoop.resources.menu_people
import io.github.tfar.tohoop.resources.menu_quit
import io.github.tfar.tohoop.resources.menu_settings
import io.github.tfar.tohoop.resources.menu_stats
import io.github.tfar.tohoop.resources.menu_view
import io.github.tfar.tohoop.resources.tray_due_one
import io.github.tfar.tohoop.resources.tray_due_other
import io.github.tfar.tohoop.resources.tray_nothing_due
import io.github.tfar.tohoop.resources.tray_open
import io.github.tfar.tohoop.resources.tray_quick_add
import io.github.tfar.tohoop.resources.tray_quit
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes
import io.github.tfar.tohoop.core.ui.resources.action_sync_now as uiSyncNow
import io.github.tfar.tohoop.core.ui.resources.redo_action as uiRedo
import io.github.tfar.tohoop.core.ui.resources.undo_action as uiUndo

/** What the menus do. The window and tray code in Main.kt provide it. */
internal class MenuActions(
    val requests: AppRequests,
    val syncNow: () -> Unit,
    val undo: () -> Unit,
    val redo: () -> Unit,
    val show: () -> Unit,
    /** Opens the quick add window (ADR-0030). */
    val quickAdd: () -> Unit,
    val quit: () -> Unit,
)

/**
 * The menu bar (ADR-0025): the system menu bar on macOS, the window menu on Windows.
 * Shortcuts use Cmd on macOS and Ctrl elsewhere. Undo and redo have no menu shortcuts: text fields must
 * get Ctrl+Z first, so the window handles that key.
 */
@Composable
internal fun FrameWindowScope.AppMenuBar(actions: MenuActions) {
    val requests = actions.requests
    MenuBar {
        Menu(stringResource(Res.string.menu_file), mnemonic = 'F') {
            Item(stringResource(Res.string.menu_new_list), shortcut = shortcut(Key.N)) {
                requests.send(AppRequest.NEW_LIST)
            }
            Item(stringResource(UiRes.string.uiSyncNow), shortcut = shortcut(Key.R), onClick = actions.syncNow)
            Item(stringResource(Res.string.menu_settings), shortcut = shortcut(Key.Comma)) {
                requests.send(AppRequest.SETTINGS)
            }
            // macOS has Quit in the app menu (Cmd+Q).
            if (!DesktopPlatform.isMac) {
                Separator()
                Item(stringResource(Res.string.menu_quit), shortcut = shortcut(Key.Q), onClick = actions.quit)
            }
        }
        Menu(stringResource(Res.string.menu_edit), mnemonic = 'E') {
            Item(stringResource(UiRes.string.uiUndo), onClick = actions.undo)
            Item(stringResource(UiRes.string.uiRedo), onClick = actions.redo)
        }
        Menu(stringResource(Res.string.menu_view), mnemonic = 'V') {
            Item(
                stringResource(Res.string.menu_lists),
                shortcut = shortcut(Key.One),
            ) { requests.send(AppRequest.LISTS) }
            Item(stringResource(Res.string.menu_people), shortcut = shortcut(Key.Two)) {
                requests.send(AppRequest.PEOPLE)
            }
            Item(stringResource(Res.string.menu_stats), shortcut = shortcut(Key.Three)) {
                requests.send(AppRequest.STATISTICS)
            }
            Item(stringResource(Res.string.menu_all_tasks), shortcut = shortcut(Key.Four)) {
                requests.send(AppRequest.ALL_TASKS)
            }
        }
        Menu(stringResource(Res.string.menu_help), mnemonic = 'H') {
            Item(stringResource(Res.string.menu_about)) { requests.send(AppRequest.ABOUT) }
        }
    }
}

/** The tray menu: open, quick add (ADR-0030), the due count, sync now and quit (ADR-0025). */
@Composable
internal fun MenuScope.TrayMenu(
    due: Int,
    actions: MenuActions,
) {
    Item(stringResource(Res.string.tray_open), onClick = actions.show)
    Item(stringResource(Res.string.tray_quick_add), onClick = actions.quickAdd)
    Item(dueText(due), enabled = false, onClick = {})
    Item(stringResource(UiRes.string.uiSyncNow), onClick = actions.syncNow)
    Separator()
    Item(stringResource(Res.string.tray_quit), onClick = actions.quit)
}

/** "3 tasks due" or "Nothing due". */
@Composable
internal fun dueText(due: Int): String =
    if (due >
        0
    ) {
        countText(due, Res.string.tray_due_one, Res.string.tray_due_other)
    } else {
        stringResource(Res.string.tray_nothing_due)
    }

private fun shortcut(key: Key): KeyShortcut =
    if (DesktopPlatform.isMac) KeyShortcut(key, meta = true) else KeyShortcut(key, ctrl = true)

/** The desktop system this process runs on. */
internal object DesktopPlatform {
    val isMac: Boolean = System.getProperty("os.name").orEmpty().startsWith("Mac", ignoreCase = true)
}
