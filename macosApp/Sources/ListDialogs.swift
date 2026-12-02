import SwiftUI
import TohoopKit

/// The dialogs of the list overview: editor, "Move to…" and delete.
struct ListDialogView: View {
    let dialog: ListsDialog
    let folders: [FolderChoice]
    let events: ListsViewModel.Events

    var body: some View {
        switch dialog {
        case let editor as ListsDialogEditor: ListEditor(dialog: editor, folders: folders, events: events)
        case let move as ListsDialogMove: MoveSheet(dialog: move, events: events)
        case let delete as ListsDialogConfirmDelete: DeleteSheet(dialog: delete, events: events)
        default: EmptyView()
        }
    }
}

private struct ListEditor: View {
    let dialog: ListsDialogEditor
    let folders: [FolderChoice]
    let events: ListsViewModel.Events
    @State private var name: String
    @State private var emoji: String
    @State private var color: String?
    @State private var kind: ListKind
    @State private var folder: String

    init(dialog: ListsDialogEditor, folders: [FolderChoice], events: ListsViewModel.Events) {
        self.dialog = dialog
        self.folders = folders
        self.events = events
        _name = State(initialValue: dialog.draft.name)
        _emoji = State(initialValue: dialog.draft.emoji ?? "")
        _color = State(initialValue: dialog.draft.colorName())
        _kind = State(initialValue: dialog.draft.kind)
        _folder = State(initialValue: dialog.folder)
    }

    private var isNew: Bool { dialog.editing == nil }

    var body: some View {
        // A sheet shows no navigation title on macOS: the heading names the dialog, as in Compose.
        Text(isNew ? L10n.Lists.editorTitleNew : L10n.Lists.editorTitleEdit)
            .font(.headline).accessibilityAddTraits(.isHeader)
            .frame(maxWidth: .infinity, alignment: .leading).padding([.horizontal, .top])
        Form {
            TextField(L10n.Lists.editorName, text: $name)
            TextField(L10n.Lists.editorEmoji, text: $emoji)
            Picker(L10n.Lists.editorColor, selection: $color) {
                Text(L10n.Ui.colorNone).tag(String?.none)
                ForEach(Palette.names, id: \.self) { name in
                    Label { Text(Palette.colorLabel(name)) } icon: {
                        Image(systemName: "circle.fill").foregroundStyle(Palette.color(name) ?? .secondary)
                    }
                    .tag(String?.some(name))
                }
            }
            Picker(L10n.Lists.editorKind, selection: $kind) {
                ForEach(ListKind.entries, id: \.self) { Text($0.label).tag($0) }
            }
            // The merged overview asks where a new top-level list goes (ADR-0032).
            if isNew && dialog.parent == nil && !folders.isEmpty {
                Picker(L10n.Lists.editorFolder, selection: $folder) {
                    ForEach(folders, id: \.folder) { Text($0.name).tag($0.folder) }
                }
            }
        }
        .formStyle(.grouped)
        .frame(minWidth: 380)
        .navigationTitle(isNew ? L10n.Lists.editorTitleNew : L10n.Lists.editorTitleEdit)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button(L10n.Ui.actionCancel, action: events.onDismissDialog) }
            ToolbarItem(placement: .confirmationAction) {
                Button(L10n.Ui.actionSave) {
                    let draft = ListDraft(
                        name: name.trimmingCharacters(in: .whitespaces),
                        emoji: emoji.isEmpty ? nil : emoji,
                        color: ValueHelpersKt.colorToken(name: color),
                        kind: kind
                    )
                    events.onSave(draft: draft, folder: folders.isEmpty ? nil : folder)
                }
                .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty)
            }
        }
    }
}

/// "Move to…" for a list, with the same search and recent places as for a task.
private struct MoveSheet: View {
    let dialog: ListsDialogMove
    let events: ListsViewModel.Events

    var body: some View {
        MoveTargetsView(title: L10n.Lists.moveTitle(dialog.name), targets: dialog.targets,
                        recent: EditorHelpersKt.recentTargets(targets: dialog.targets, recent: dialog.recent),
                        onPick: { events.onMoveTo(parent: $0.id) }, onCancel: events.onDismissDialog)
    }
}

private struct DeleteSheet: View {
    let dialog: ListsDialogConfirmDelete
    let events: ListsViewModel.Events

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(L10n.Lists.deleteTitle(dialog.name)).font(.headline)
            Text(countText(Int(dialog.tasks), one: L10n.Lists.deleteTextOne, other: L10n.Lists.deleteTextOther))
            HStack {
                Spacer()
                Button(L10n.Ui.actionCancel, action: events.onDismissDialog).keyboardShortcut(.cancelAction)
                Button(L10n.Ui.actionDelete, role: .destructive, action: events.onConfirmDelete)
                    .keyboardShortcut(.defaultAction)
            }
        }
        .padding()
        .frame(minWidth: 360)
    }
}
