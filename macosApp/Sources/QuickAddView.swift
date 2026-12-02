import SwiftUI
import TohoopKit

/// Adds text as items, one per line in the quick add syntax (ADR-0030), as `QuickAddScreen` in
/// Compose. Opens from the menu bar extra; closes after adding or on Cancel.
struct QuickAddView: View {
    @State private var model: ScreenModel<QuickAddViewModel, QuickAddUiState>
    // A Window scene closes with dismissWindow; dismiss() only closes sheets.
    @Environment(\.dismissWindow) private var dismissWindow

    private func dismiss() { dismissWindow(id: "quick-add") }

    init(kit: TohoopKit) {
        _model = State(initialValue: ScreenModel(kit.screens.quickAdd(text: "")))
    }

    var body: some View {
        let state = model.state.value
        let vm = model.viewModel
        VStack(alignment: .leading, spacing: 12) {
            Text(L10n.Tasks.quickAddTitle).font(.title2).accessibilityAddTraits(.isHeader)
            BoundField(label: L10n.Tasks.quickAddText, text: state.text, multiline: true, onChange: vm.onTextChange(text:))
            Text(countText(state.items.count, one: L10n.Tasks.quickAddItemsOne, other: L10n.Tasks.quickAddItemsOther))
                .font(.caption).foregroundStyle(.secondary)
            if state.loading {
                ProgressView()
            } else if state.targets.isEmpty {
                Text(L10n.Tasks.quickAddNoLists)
            } else {
                Picker(L10n.Tasks.quickAddList, selection: Binding(get: { state.selected?.key() ?? "" }, set: { key in
                    if let target = state.targets.first(where: { $0.key() == key }) { vm.onSelect(target: target) }
                })) {
                    ForEach(state.targets, id: \.self) { target in
                        Text(state.manyFolders ? L10n.Tasks.quickAddListInFolder(target.name, target.folderName) : target.name)
                            .tag(target.key())
                    }
                }
                .pickerStyle(.radioGroup)
            }
            HStack {
                Spacer()
                Button(L10n.Ui.actionCancel) { dismiss() }.keyboardShortcut(.cancelAction)
                Button(L10n.Tasks.actionAdd, action: vm.onAdd)
                    .keyboardShortcut(.defaultAction)
                    .disabled(state.items.isEmpty || state.selected == nil)
            }
        }
        .padding()
        .frame(width: 420)
        .onChange(of: state.added != nil) { _, added in if added { dismiss() } }
    }
}
