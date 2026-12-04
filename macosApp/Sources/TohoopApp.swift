import AppKit
import SwiftUI
import UserNotifications
import TohoopKit

/// The native macOS app (ADR-0033). The shared Kotlin code (TohoopKit) holds all logic;
/// this target only draws it.
@main
struct TohoopApp: App {
    @NSApplicationDelegateAdaptor private var delegate: AppDelegate

    var body: some Scene {
        WindowGroup(L10n.App.appName, id: "main") {
            RootView(model: delegate.model)
                .frame(minWidth: 640, minHeight: 420)
        }
        .commands {
            UndoCommands(undo: delegate.model.kit.undo)
            AboutCommand()
            AppCommands(model: delegate.model)
        }
        // Settings of this device, as the Settings screen in Compose (⌘,).
        Settings { SettingsView(kit: delegate.model.kit) }
        Window(L10n.Settings.aboutTitle, id: "about") { AboutView(kit: delegate.model.kit) }
            .windowResizability(.contentSize)
            // About is in the app menu, not in the Window menu.
            .commandsRemoved()
        // Quick add from the menu bar extra (ADR-0030), as the tray's quick add window.
        Window(L10n.App.quickAddWindow, id: "quick-add") { QuickAddView(kit: delegate.model.kit) }
            .windowResizability(.contentSize)
        // The menu bar extra replaces the tray icon of the JVM app (ADR-0025). It is always
        // there, as the tray icon; "Keep running" only decides what closing the window does.
        MenuBarExtra {
            StatusMenu(model: delegate.model)
        } label: {
            Image(systemName: "checklist")
        }
    }
}

/// Owns the app model, so the app's lifetime events reach TohoopKit.
@MainActor
final class AppDelegate: NSObject, NSApplicationDelegate, UNUserNotificationCenterDelegate {
    let model = AppModel()

    func applicationDidFinishLaunching(_ notification: Notification) {
        UNUserNotificationCenter.current().delegate = self
        MacReminderNotifier.registerCategory()
    }

    /// A click on the daily summary opens "Plan the day" (ADR-0040 rule 5); Done and Snooze act on
    /// a reminder (ADR-0044).
    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                            withCompletionHandler completionHandler: @escaping () -> Void) {
        let request = response.notification.request
        let action = response.actionIdentifier
        let info = request.content.userInfo
        let key = info["key"] as? String
        let folder = info["folder"] as? String
        let task = info["task"] as? String
        let isSummary = request.identifier == DockSummaryNotifier.id
        completionHandler()
        _Concurrency.Task { @MainActor in
            switch action {
            case MacReminderNotifier.done:
                if let folder, let task { self.model.kit.reminderDone(folder: folder, task: task) }
            case MacReminderNotifier.snooze:
                if let key { self.model.kit.reminderSnooze(key: key) }
            default:
                guard isSummary else { return }
                NSApp.activate()
                self.model.command = .planTheDay
            }
        }
    }

    /// A delete waits for undo; leaving the app makes it final (ADR-0036 rule 3).
    func applicationWillResignActive(_ notification: Notification) {
        model.kit.undo.commitPendingDeletes {}
    }

    /// With "Keep running" on, closing the window keeps the app in the menu bar; it syncs and
    /// shows the summary and the badge (ADR-0025). Off, closing the window quits.
    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool {
        !model.keepRunning.value.value
    }

    /// Quits only after the pending deletes are written, so no delete is lost.
    func applicationShouldTerminate(_ sender: NSApplication) -> NSApplication.TerminateReply {
        model.kit.undo.commitPendingDeletes { sender.reply(toApplicationShouldTerminate: true) }
        return .terminateLater
    }
}

/// Edit → Undo and Redo (ADR-0036). A text field being edited keeps its own text undo.
struct UndoCommands: Commands {
    let undo: UndoControl
    @State private var state: Observed<UndoState>

    init(undo: UndoControl) {
        self.undo = undo
        _state = State(initialValue: Observed(undo.state))
    }

    var body: some Commands {
        CommandGroup(replacing: .undoRedo) {
            Button(L10n.Ui.undoAction) {
                if let text = editingText, text.undoManager?.canUndo == true { text.undoManager?.undo() } else { undo.undo() }
            }
            .keyboardShortcut("z")
            .disabled(editingText?.undoManager?.canUndo != true && state.value.latest == nil)
            Button(L10n.Ui.redoAction) {
                if let text = editingText, text.undoManager?.canRedo == true { text.undoManager?.redo() } else { undo.redo() }
            }
            .keyboardShortcut("z", modifiers: [.command, .shift])
            .disabled(editingText?.undoManager?.canRedo != true && !state.value.canRedo)
        }
    }

    /// The field editor of the text field the user is typing in, if any.
    private var editingText: NSTextView? {
        NSApp.keyWindow?.firstResponder as? NSTextView
    }
}

/// "About Tohoop" in the app menu opens the app's About window (ADR-0026), not the system panel.
struct AboutCommand: Commands {
    @Environment(\.openWindow) private var openWindow

    var body: some Commands {
        CommandGroup(replacing: .appInfo) {
            Button(L10n.Settings.aboutTitle) { openWindow(id: "about") }
        }
    }
}
