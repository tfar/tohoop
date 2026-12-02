import AppKit
import SwiftUI
import TohoopKit

/// File and View menu items with the shortcuts of the JVM app (ADR-0025): New list ⌘N,
/// Sync now ⌘R, and Lists, People, Statistics, All tasks as ⌘1 to ⌘4.
struct AppCommands: Commands {
    let model: AppModel

    var body: some Commands {
        CommandGroup(replacing: .newItem) {
            Button(L10n.App.menuNewList) { model.command = .newList }.keyboardShortcut("n")
            Button(L10n.Ui.actionSyncNow) { model.kit.syncNow() }.keyboardShortcut("r")
        }
        CommandGroup(before: .toolbar) {
            Button(L10n.App.menuLists) { model.command = .show(nil) }.keyboardShortcut("1")
            Button(L10n.App.menuPeople) { model.command = .show(.people) }.keyboardShortcut("2")
            Button(L10n.App.menuStats) { model.command = .show(.stats) }.keyboardShortcut("3")
            Button(L10n.App.menuAllTasks) { model.command = .show(.allTasks) }.keyboardShortcut("4")
            Divider()
        }
    }
}

/// The menu of the menu bar extra, as the tray menu of the JVM app: open, quick add, the due
/// count, sync now and quit (ADR-0025, ADR-0030).
struct StatusMenu: View {
    let model: AppModel
    @Environment(\.openWindow) private var openWindow

    var body: some View {
        Button(L10n.App.trayOpen) {
            NSApp.activate()
            openWindow(id: "main")
        }
        Button(L10n.App.trayQuickAdd) {
            NSApp.activate()
            openWindow(id: "quick-add")
        }
        Text(model.dueCount > 0 ? countText(model.dueCount, one: L10n.App.trayDueOne, other: L10n.App.trayDueOther)
             : L10n.App.trayNothingDue)
        Button(L10n.Ui.actionSyncNow) { model.kit.syncNow() }
        Divider()
        Button(L10n.App.trayQuit) { NSApp.terminate(nil) }
    }
}
