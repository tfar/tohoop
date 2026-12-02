import AppKit
import SwiftUI
import TohoopKit

/// The native macOS app (ADR-0033). The shared Kotlin code (TohoopKit) holds all logic;
/// this target only draws it.
@main
struct TohoopApp: App {
    @NSApplicationDelegateAdaptor private var delegate: AppDelegate

    var body: some Scene {
        WindowGroup(L10n.App.appName) {
            RootView(model: delegate.model)
                .frame(minWidth: 640, minHeight: 420)
        }
        .commands {
            UndoCommands(undo: delegate.model.kit.undo)
            AboutCommand()
        }
        // Settings of this device, as the Settings screen in Compose (⌘,).
        Settings { SettingsView(kit: delegate.model.kit) }
        Window(L10n.Settings.aboutTitle, id: "about") { AboutView(kit: delegate.model.kit) }
            .windowResizability(.contentSize)
    }
}

/// Owns the app model, so the app's lifetime events reach TohoopKit.
@MainActor
final class AppDelegate: NSObject, NSApplicationDelegate {
    let model = AppModel()

    /// A delete waits for undo; leaving the app makes it final (ADR-0036 rule 3).
    func applicationWillResignActive(_ notification: Notification) {
        model.kit.undo.commitPendingDeletes {}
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
