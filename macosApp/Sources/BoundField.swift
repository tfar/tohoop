import SwiftUI

/// A text field for text that a ViewModel owns. The ViewModel's state comes back
/// asynchronously, so the field keeps its own text while the user types and sends each change.
/// It takes the ViewModel's text only when that text is not an echo of its own changes, for
/// example when the ViewModel clears the field after "Add".
struct BoundField: View {
    let label: String
    let text: String
    let enabled: Bool
    let onChange: (String) -> Void
    var onSubmit: () -> Void = {}
    var multiline = false

    @State private var editing: String
    @State private var echo = EchoFilter()
    @State private var lastSent: String?

    init(label: String, text: String, enabled: Bool = true, multiline: Bool = false,
         onChange: @escaping (String) -> Void, onSubmit: @escaping () -> Void = {}) {
        self.multiline = multiline
        self.label = label
        self.text = text
        self.enabled = enabled
        self.onChange = onChange
        self.onSubmit = onSubmit
        _editing = State(initialValue: text)
        _lastSent = State(initialValue: text)
    }

    var body: some View {
        TextField(label, text: $editing, axis: multiline ? .vertical : .horizontal)
            .lineLimit(multiline ? 2...6 : 1...1)
            .textFieldStyle(.roundedBorder)
            .disabled(!enabled)
            .onSubmit {
                // Return can come before the last onChange: send the text first, so the
                // ViewModel submits what the field shows.
                send(editing)
                onSubmit()
            }
            .onChange(of: editing) { _, typed in send(typed) }
            .onChange(of: text) { _, owned in
                if echo.adopts(owned), owned != editing {
                    lastSent = owned
                    editing = owned
                }
            }
    }

    private func send(_ typed: String) {
        guard typed != lastSent else { return }
        lastSent = typed
        echo.sent(typed)
        onChange(typed)
    }
}

/// Tells the ViewModel's echo of sent text from a change the ViewModel made itself.
struct EchoFilter {
    private var pending: [String] = []

    /// Notes text the field sent to the ViewModel.
    mutating func sent(_ text: String) {
        pending.append(text)
    }

    /// True if the field should take [text]: it is not an echo of sent text. An echo removes
    /// itself and every older pending value, because the ViewModel has caught up to it.
    mutating func adopts(_ text: String) -> Bool {
        if let index = pending.lastIndex(of: text) {
            pending.removeFirst(index + 1)
            return false
        }
        pending.removeAll()
        return true
    }
}
