import SwiftUI
import TohoopKit

/// "Deleted · Undo" or "Marked as done · Undo" for 8 seconds after such a change (ADR-0036),
/// as the snackbar of the Compose app. When it closes without undo, pending deletes are written.
struct UndoBanner: View {
    let undo: UndoControl
    @State private var state: Observed<UndoState>
    @State private var shown: UndoInfo?
    @State private var lastSerial: Int64

    init(undo: UndoControl) {
        self.undo = undo
        let observed = Observed(undo.state)
        _state = State(initialValue: observed)
        // Changes made before this view appeared get no banner.
        _lastSerial = State(initialValue: observed.value.latest?.serial ?? 0)
    }

    var body: some View {
        Group {
            if let info = shown {
                HStack(spacing: 16) {
                    Text(info.kind == UndoKind.delete_ ? L10n.Ui.undoDeleted
                         : info.kind == UndoKind.skip ? L10n.Ui.undoSkipped
                         : info.kind == UndoKind.postpone ? L10n.Ui.undoPostponed : L10n.Ui.undoDone)
                    Button(L10n.Ui.undoAction) {
                        shown = nil
                        undo.undo()
                    }
                    .buttonStyle(.link)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .background(.regularMaterial, in: Capsule())
                .shadow(radius: 4)
                .accessibilityElement(children: .contain)
                .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .animation(.spring, value: shown?.serial)
        .onChange(of: state.value.latest?.serial) { _, _ in show(state.value.latest) }
        .task(id: shown?.serial) {
            guard shown != nil else { return }
            try? await _Concurrency.Task.sleep(for: .seconds(8))
            guard !_Concurrency.Task.isCancelled else { return }
            shown = nil
            undo.commitPendingDeletes {}
        }
    }

    private func show(_ info: UndoInfo?) {
        // An undo shows an older change again; only new deletes and "done" get a banner.
        guard let info, info.serial > lastSerial, info.kind != UndoKind.change else { return }
        lastSerial = info.serial
        if shown != nil { undo.commitPendingDeletes {} }
        shown = info
    }
}
