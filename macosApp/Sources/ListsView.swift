import SwiftUI
import TohoopKit

/// The list overview (ADR-0032), as `ListsScreen` in Compose: favorites, then the list tree.
struct ListsView: View {
    @State private var model: ScreenModel<ListsViewModel, ListsUiState>
    @Binding var selection: SidebarItem?
    /// File → New list (⌘N) sets it; the view opens the editor and clears it.
    @Binding var newList: Bool
    let kit: TohoopKit

    init(kit: TohoopKit, sources: [FolderSource], selection: Binding<SidebarItem?>, newList: Binding<Bool>) {
        _newList = newList
        _model = State(initialValue: ScreenModel(kit.screens.lists(folders: sources)))
        _selection = selection
        self.kit = kit
    }

    private var events: ListsViewModel.Events { model.viewModel.events }

    var body: some View {
        let state = model.state.value
        List(selection: $selection) {
            // The app's other places, as the bar or rail in Compose (ADR-0037).
            Section {
                ForEach(SidebarItem.destinations, id: \.self) { item in
                    Label(item.title, systemImage: item.symbol).tag(item)
                }
            }
            if state.tree.isEmpty {
                Text(L10n.Lists.listsEmpty).foregroundStyle(.secondary)
            }
            if !state.favorites.isEmpty {
                Section(L10n.Lists.listsFavorites) {
                    ForEach(state.favorites, id: \.self) { row in
                        ListRowView(row: row, events: events, treeControls: false)
                            .tag(SidebarItem.list(ListSelection(row)))
                    }
                }
            }
            Section(state.favorites.isEmpty ? "" : L10n.Lists.listsAll) {
                ForEach(state.tree, id: \.self) { row in
                    ListRowView(row: row, events: events, treeControls: true)
                        .tag(SidebarItem.list(ListSelection(row)))
                }
            }
        }
        .listStyle(.sidebar)
        // Household pause and sync status under the lists (ADR-0047, ADR-0050).
        .safeAreaInset(edge: .bottom) { FolderStatusBar(kit: kit, viewModel: model.viewModel) }
        .refreshable { events.onSync() }
        .toolbar {
            ToolbarItemGroup {
                // The order of the overview on this device (ADR-0039).
                Menu {
                    Picker(L10n.Lists.overviewSort, selection: Binding(get: { state.sort }, set: model.viewModel.onSort(sort:))) {
                        Text(L10n.Lists.overviewSortManual).tag(OverviewSort.manual)
                        Text(L10n.Lists.overviewSortName).tag(OverviewSort.name)
                        Text(L10n.Lists.overviewSortMostOpen).tag(OverviewSort.mostOpen)
                        Text(L10n.Lists.overviewSortMostOverdue).tag(OverviewSort.mostOverdue)
                    }
                    .pickerStyle(.inline)
                } label: {
                    Label(L10n.Lists.overviewSort, systemImage: "arrow.up.arrow.down")
                }
                .help(L10n.Lists.overviewSort)
                Button(action: events.onSync) {
                    Label(L10n.Ui.actionSyncNow, systemImage: "arrow.triangle.2.circlepath")
                        .symbolEffect(.rotate, isActive: state.sync == .running)
                }
                .help(L10n.Ui.actionSyncNow)
                Button { events.onCreate(parent: nil, folder: nil) } label: {
                    Label(L10n.Lists.actionNewList, systemImage: "plus")
                }
                .help(L10n.Lists.actionNewList)
            }
        }
        .navigationSubtitle(state.sync.subtitle)
        .onChange(of: newList, initial: true) { _, wanted in
            guard wanted else { return }
            newList = false
            events.onCreate(parent: nil, folder: nil)
        }
        .sheet(isPresented: Binding(get: { state.dialog != nil }, set: { if !$0 { events.onDismissDialog() } })) {
            if let dialog = state.dialog {
                ListDialogView(dialog: dialog, folders: state.folders, events: events)
            }
        }
    }
}

/// What the sidebar shows on the right: one of the app's places, or a list.
enum SidebarItem: Hashable {
    case allTasks
    case stats
    case people
    case list(ListSelection)

    /// The places above the lists, in the order of the Compose bar.
    static let destinations: [SidebarItem] = [.allTasks, .stats, .people]

    var title: String {
        switch self {
        case .allTasks: L10n.App.allTasksAction
        case .stats: L10n.App.statsAction
        case .people: L10n.App.navPeople
        case .list: ""
        }
    }

    var symbol: String {
        switch self {
        case .allTasks: "clock"
        case .stats: "chart.bar"
        case .people: "person.2"
        case .list: "list.bullet"
        }
    }

    /// People and Statistics belong to one folder: the merged overview asks which (ADR-0032).
    var needsFolder: Bool { self == .people || self == .stats }
}

/// The open list: its folder and id. A list can show twice, as favorite and in the tree.
struct ListSelection: Hashable {
    let folder: String
    let id: String

    init(folder: String, id: String) {
        self.folder = folder
        self.id = id
    }

    init(_ row: ListRow) {
        self.init(folder: row.folder, id: row.idText())
    }
}

/// One list in the overview. The context menu holds what the Compose row's menu holds.
private struct ListRowView: View {
    let row: ListRow
    let events: ListsViewModel.Events
    let treeControls: Bool

    private var count: String {
        countText(Int(row.openTasks), one: L10n.Lists.openTasksOne, other: L10n.Lists.openTasksOther)
    }

    var body: some View {
        HStack(spacing: 8) {
            if treeControls {
                // Sub-lists are indented under their parent.
                Spacer().frame(width: CGFloat(row.depth) * 16)
                if row.hasChildren {
                    Button { events.onToggleExpanded(id: row.id) } label: {
                        Image(systemName: row.expanded ? "chevron.down" : "chevron.right")
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(row.expanded ? L10n.Lists.actionCollapse(row.name) : L10n.Lists.actionExpand(row.name))
                } else {
                    Spacer().frame(width: 12)
                }
            }
            if let mark = row.mark {
                // The folder mark of the merged overview (ADR-0032).
                RoundedRectangle(cornerRadius: 2)
                    .fill(Palette.color(mark.look.colorName()) ?? .secondary)
                    .frame(width: 4, height: 24)
                    .accessibilityHidden(true)
            }
            ListMark(name: row.name, emoji: row.emoji, colorName: row.colorName())
            VStack(alignment: .leading) {
                Text(row.name)
                if row.openTasks > 0 {
                    Text(count).font(.caption).foregroundStyle(.secondary)
                }
            }
            Spacer()
            Button { events.onToggleFavorite(row: row) } label: {
                Image(systemName: row.favorite ? "star.fill" : "star")
            }
            .buttonStyle(.plain)
            .accessibilityLabel(row.favorite ? L10n.Lists.actionRemoveFavorite(row.name) : L10n.Lists.actionAddFavorite(row.name))
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(row.mark.map { L10n.Lists.listInFolder(row.name, $0.name) } ?? row.name)
        .contextMenu {
            Button(L10n.Lists.actionNewSubList) { events.onCreate(parent: row.id, folder: row.folder) }
            Button(L10n.Lists.actionEditList) { events.onEdit(id: row.id, folder: row.folder) }
            Button(L10n.Lists.actionMoveList) { events.onMove(id: row.id, folder: row.folder) }
            Divider()
            Button(L10n.Lists.actionDeleteList, role: .destructive) { events.onDelete(id: row.id, folder: row.folder) }
        }
    }
}
