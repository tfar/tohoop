import SwiftUI
import TohoopKit

/// The main window of a connected session: the list overview in the sidebar, a list on the right.
struct MainView: View {
    let model: AppModel
    let session: SessionStateConnected
    @State private var overview: Observed<Overview>
    @State private var folders: Observed<FolderList>
    @State private var selection: SidebarItem?
    @State private var newList = false
    /// In the merged overview, the place that waits for the choice of a folder (ADR-0032).
    @State private var askingFolder: SidebarItem?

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
            ListsView(kit: model.kit, sources: sources, selection: $selection, newList: $newList)
                // A new folder set needs a new ViewModel, as in the Compose app.
                .id(sources.map { $0.folder }.joined(separator: "|"))
                .navigationSplitViewColumnWidth(min: 240, ideal: 300)
                .toolbar { ToolbarItem(placement: .navigation) { folderMenu } }
        } detail: {
            detail
                // My timer below the content of every screen (ADR-0053); the sidebar keeps its sync line.
                .safeAreaInset(edge: .bottom) { TimerBarView(kit: model.kit, session: session).id(session.account.localId) }
        }
        // Menu commands (ADR-0025): a place, the lists, or a new list.
        .onChange(of: model.command) { _, command in
            switch command {
            case let .show(item): selection = item
            case .newList: newList = true
            case .planTheDay:
                selection = .allTasks
                model.planRequested = true
            case nil: return
            }
            model.command = nil
        }
        // A list of another folder opens in its own folder, as in the Compose app (ADR-0032).
        .onChange(of: selection) { old, new in
            switch new {
            case let .list(open) where open.folder != session.account.localId:
                model.kit.activateFolder(localId: open.folder)
            case let .some(item) where item.needsFolder && overview.value.merged != nil:
                askingFolder = item
                selection = old
            default:
                break
            }
        }
        .confirmationDialog(L10n.App.folderPickTitle, isPresented: Binding(get: { askingFolder != nil }, set: { if !$0 { askingFolder = nil } })) {
            ForEach(folders.value.folders, id: \.localId) { folder in
                Button(folder.name) {
                    let item = askingFolder
                    askingFolder = nil
                    model.kit.activateFolder(localId: folder.localId)
                    selection = item
                }
            }
        }
        .navigationTitle(title)
        // Above the add field of the list detail.
        .overlay(alignment: .bottom) { UndoBanner(undo: model.kit.undo).padding(.bottom, 72) }
    }

    @ViewBuilder
    private var detail: some View {
        switch selection {
        case let .list(open):
            if let source = sources.first(where: { $0.folder == open.folder }) {
                ListDetailView(kit: model.kit, session: source.session, listId: open.id) { id in
                    selection = .list(ListSelection(folder: open.folder, id: id))
                }
                .id(open)
            }
        case .allTasks:
            // All shown folders: the merged overview or the active one (ADR-0035).
            AllTasksView(kit: model.kit, sources: sources, planRequested: Binding(get: { model.planRequested }, set: { model.planRequested = $0 })) { selection = .list($0) }
                .id(sources.map { $0.folder }.joined(separator: "|"))
        case .stats:
            StatsView(kit: model.kit, session: session).id(session.account.localId)
        case .people:
            PeopleView(kit: model.kit, session: session).id(session.account.localId)
        case nil:
            Text(L10n.App.chooseList).foregroundStyle(.secondary)
        }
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
