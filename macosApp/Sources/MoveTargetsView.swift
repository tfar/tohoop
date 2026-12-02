import SwiftUI
import TohoopKit

/// "Move to…" for lists and tasks, as `MoveSheet` in Compose: a search field, recent places
/// first, then all places. The current place shows but cannot be picked (ADR-0022).
struct MoveTargetsView: View {
    let title: String
    let targets: [MoveTarget]
    let recent: [MoveTarget]
    let onPick: (MoveTarget) -> Void
    let onCancel: () -> Void
    @State private var query = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title).font(.headline).accessibilityAddTraits(.isHeader)
            TextField(L10n.Ui.moveSearch, text: $query).textFieldStyle(.roundedBorder)
            List {
                let search = query.trimmingCharacters(in: .whitespaces)
                if !search.isEmpty {
                    let matches = targets.filter { $0.id != nil && $0.name.localizedCaseInsensitiveContains(search) }
                    ForEach(matches, id: \.self) { row($0, flat: true) }
                    if matches.isEmpty { Text(L10n.Ui.moveNoMatch).foregroundStyle(.secondary) }
                } else {
                    if recent.isEmpty {
                        ForEach(targets, id: \.self) { row($0, flat: false) }
                    } else {
                        Section(L10n.Ui.moveRecent) { ForEach(recent, id: \.self) { row($0, flat: true) } }
                        Section(L10n.Ui.moveAll) { ForEach(targets, id: \.self) { row($0, flat: false) } }
                    }
                }
            }
            .frame(minHeight: 260)
            HStack {
                Spacer()
                Button(L10n.Ui.actionCancel, action: onCancel).keyboardShortcut(.cancelAction)
            }
        }
        .padding()
        .frame(minWidth: 380)
    }

    private func row(_ target: MoveTarget, flat: Bool) -> some View {
        // The first place is the top level: no id and no name.
        let name = target.id == nil ? L10n.Lists.moveTopLevel : target.name
        return Button { onPick(target) } label: {
            HStack {
                if !flat { Spacer().frame(width: CGFloat(target.depth) * 16) }
                ListMark(name: name, emoji: target.emoji, colorName: target.colorName())
                Text(name)
                Spacer()
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(target.current)
        .accessibilityLabel(target.current ? L10n.Ui.moveCurrent(name) : name)
    }
}
