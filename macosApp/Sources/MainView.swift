import SwiftUI
import TohoopKit

/// The main window of a connected session: the list overview in the sidebar, a list on the right.
struct MainView: View {
    let model: AppModel
    let session: SessionStateConnected
    @State private var overview: Observed<Overview>
    @State private var folders: Observed<FolderList>

    init(model: AppModel, session: SessionStateConnected) {
        self.model = model
        self.session = session
        _overview = State(initialValue: Observed(model.kit.overview))
        _folders = State(initialValue: Observed(model.kit.folders))
    }

    /// The merged overview (ADR-0032), or the active folder alone.
    private var sources: [FolderSource] {
        overview.value.merged ?? [FolderSource(session: session, name: "", look: nil)]
    }

    private var title: String {
        if overview.value.merged != nil { return L10n.App.foldersAll }
        let active = folders.value.folders.first { $0.active }
        return active?.name.isEmpty == false ? active!.name : L10n.Lists.listsTitle
    }

    var body: some View {
        NavigationSplitView {
            ListsView(kit: model.kit, sources: sources)
                // A new folder set needs a new ViewModel, as in the Compose app.
                .id(sources.map { $0.folder }.joined(separator: "|"))
                .navigationSplitViewColumnWidth(min: 240, ideal: 300)
                .toolbar { ToolbarItem(placement: .navigation) { folderMenu } }
        } detail: {
            Text(L10n.App.chooseList).foregroundStyle(.secondary)
        }
        .navigationTitle(title)
        .overlay(alignment: .bottom) { UndoBanner(undo: model.kit.undo).padding(.bottom, 16) }
    }

    /// The shared folders (ADR-0017): switch, show all at once (ADR-0032), or add one.
    private var folderMenu: some View {
        Menu {
            ForEach(folders.value.folders, id: \.localId) { folder in
                Button { model.kit.switchFolder(localId: folder.localId) } label: {
                    if folder.active && overview.value.merged == nil {
                        Label(folder.name, systemImage: "checkmark")
                    } else {
                        Text(folder.name)
                    }
                }
            }
            if folders.value.folders.count > 1 {
                Toggle(L10n.App.foldersAll, isOn: Binding(
                    get: { overview.value.allFolders },
                    set: { model.kit.showAllFolders(enabled: $0) }
                ))
            }
            Divider()
            Button(L10n.App.folderAdd) { model.kit.addingFolder(adding: true) }
        } label: {
            Label(L10n.App.foldersAction, systemImage: "folder")
        }
        .help(L10n.App.foldersAction)
    }
}
