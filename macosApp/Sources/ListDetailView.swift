import SwiftUI
import TohoopKit

/// A task row of the list screen. The framework names it `TaskRow_`, because the database
/// layer also exports a `TaskRow`.
typealias TaskItem = TaskRow_

/// One list, as `ListDetailScreen` in Compose: sub-lists, task sections and the add field.
struct ListDetailView: View {
    @State private var model: ScreenModel<ListDetailViewModel, ListDetailUiState>
    let onOpenList: (String) -> Void

    init(kit: TohoopKit, session: SessionStateConnected, listId: String, onOpenList: @escaping (String) -> Void) {
        _model = State(initialValue: ScreenModel(kit.screens.listDetail(session: session, listId: listId)))
        self.onOpenList = onOpenList
    }

    private var vm: ListDetailViewModel { model.viewModel }

    var body: some View {
        let state = model.state.value
        if let header = state.header {
            VStack(spacing: 0) {
                if !state.filterTags.isEmpty { TagFilter(state: state, events: vm.view) }
                TaskList(state: state, vm: vm, onOpenList: onOpenList)
                Divider()
                AddTaskBar(state: state, kind: header.kind, events: vm.tasks)
            }
            .navigationTitle([header.emoji, header.name].compactMap { $0 }.joined(separator: " "))
            .toolbar { ListToolbar(state: state, events: vm.view, tasks: vm.tasks) }
        } else if state.missing {
            Text(L10n.Tasks.listMissing).foregroundStyle(.secondary)
        } else {
            ProgressView()
        }
    }
}

/// Flat or tree, sort order, and the done tasks: the header actions of the Compose screen.
private struct ListToolbar: ToolbarContent {
    let state: ListDetailUiState
    let events: ListDetailViewModel.ViewEvents
    let tasks: ListDetailViewModel.TaskEvents

    var body: some ToolbarContent {
        ToolbarItemGroup {
            Button(action: events.onToggleFlat) {
                Label(state.flat ? L10n.Tasks.viewTree : L10n.Tasks.viewFlat,
                      systemImage: state.flat ? "list.bullet.indent" : "list.bullet")
            }
            .help(state.flat ? L10n.Tasks.viewTree : L10n.Tasks.viewFlat)
            Menu {
                Picker(L10n.Tasks.actionSort, selection: Binding(get: { state.sortMode }, set: events.onSortMode(mode:))) {
                    ForEach(ListDetailStateKt.OFFERED_SORT_MODES, id: \.self) { Text($0.label).tag($0) }
                }
                .pickerStyle(.inline)
                Divider()
                Toggle(L10n.Tasks.hideDone, isOn: Binding(get: { state.hideDone }, set: events.onHideDone(hide:)))
                if state.flat != state.sharedFlat {
                    Button(L10n.Tasks.viewShare, action: events.onShareFlat)
                }
                Button(L10n.Tasks.removeDone, action: tasks.onRemoveDone).disabled(state.doneCount == 0)
            } label: {
                Label(L10n.Tasks.actionSort, systemImage: "arrow.up.arrow.down")
            }
            .help(L10n.Tasks.actionSort)
        }
    }
}

extension SortMode {
    var label: String {
        switch self {
        case .alphabetical: L10n.Tasks.sortAlphabetical
        case .tag: L10n.Tasks.sortTag
        case .mostOverdue: L10n.Tasks.sortMostOverdue
        default: L10n.Tasks.sortManual
        }
    }
}

/// "All" and one button per tag: shows only the tasks with that tag.
private struct TagFilter: View {
    let state: ListDetailUiState
    let events: ListDetailViewModel.ViewEvents

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack {
                chip(L10n.Tasks.filterAll, selected: state.tagFilter == nil) { events.onFilter(tag: nil) }
                ForEach(state.filterTags, id: \.self) { tag in
                    chip(tag.name, selected: (state.tagFilter as AnyObject?)?.isEqual(tag.id) == true) {
                        events.onFilter(tag: tag.id)
                    }
                }
            }
            .padding(.horizontal)
            .padding(.vertical, 8)
        }
    }

    private func chip(_ text: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) { Text(text) }
            .buttonStyle(.bordered)
            .tint(selected ? .accentColor : nil)
            .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

private struct TaskList: View {
    let state: ListDetailUiState
    let vm: ListDetailViewModel
    let onOpenList: (String) -> Void

    var body: some View {
        List {
            if !state.subLists.isEmpty {
                Section(L10n.Tasks.sectionSubLists) {
                    ForEach(state.subLists, id: \.self) { sub in
                        Button { onOpenList(sub.idText()) } label: {
                            HStack {
                                ListMark(name: sub.name, emoji: sub.emoji, colorName: sub.colorName())
                                Text(sub.name)
                                Spacer()
                                if sub.openTasks > 0 {
                                    Text(countText(Int(sub.openTasks), one: L10n.Tasks.openTasksOne, other: L10n.Tasks.openTasksOther))
                                        .foregroundStyle(.secondary)
                                }
                                Image(systemName: "chevron.right").foregroundStyle(.tertiary)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            if state.sections.isEmpty && state.subLists.isEmpty {
                Text(L10n.Tasks.emptyList).foregroundStyle(.secondary)
            }
            ForEach(state.sections, id: \.self) { section in
                Section(section.title.label) {
                    ForEach(section.tasks, id: \.self) { row in
                        TaskRowView(row: row, section: section, state: state, vm: vm)
                    }
                }
            }
            if state.hiddenCount > 0 {
                Text(countText(Int(state.hiddenCount), one: L10n.Tasks.hiddenDoneOne, other: L10n.Tasks.hiddenDoneOther))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .refreshable { vm.view.onPullToSync() }
    }
}

extension SectionTitle {
    var label: String {
        switch self {
        case let tag as SectionTitleTag: tag.name
        case is SectionTitleNoTag: L10n.Tasks.sectionNoTag
        case is SectionTitleDone: L10n.Tasks.sectionDone
        default: ""
        }
    }
}

/// One task: check box, title, tags and schedule. The context menu holds the row actions.
private struct TaskRowView: View {
    let row: TaskItem
    let section: TaskSection
    let state: ListDetailUiState
    let vm: ListDetailViewModel

    var body: some View {
        HStack(alignment: .top, spacing: 8) {
            if row.indented { Spacer().frame(width: 20) }
            Toggle(isOn: Binding(get: { row.done }, set: { _ in vm.tasks.onToggleDone(row: row) })) { EmptyView() }
                .toggleStyle(.checkbox)
                .accessibilityLabel(row.done ? L10n.Tasks.taskMarkOpen(row.title) : L10n.Tasks.taskMarkDone(row.title))
            VStack(alignment: .leading, spacing: 2) {
                Text([row.quantity, row.title].compactMap { $0 }.joined(separator: " "))
                    .strikethrough(row.done)
                    .foregroundStyle(row.done ? .secondary : .primary)
                if let parent = row.parentTitle {
                    Text(L10n.Tasks.subTaskOf(parent)).font(.caption).foregroundStyle(.secondary)
                }
                if let list = row.listName {
                    Text(L10n.Tasks.taskInList(list)).font(.caption).foregroundStyle(.secondary)
                }
                if !row.tags.isEmpty {
                    Text(row.tags.map(\.name).joined(separator: " · ")).font(.caption).foregroundStyle(.secondary)
                }
                if let schedule = row.schedule { ScheduleLines(schedule: schedule) }
            }
            Spacer()
            if let progress = row.subTasks {
                Button { vm.tree.onToggleSubTasks(id: row.id) } label: {
                    HStack(spacing: 4) {
                        Text(L10n.Tasks.subTaskProgress(Int(progress.done), Int(progress.total)))
                        Image(systemName: row.collapsed ? "chevron.right" : "chevron.down")
                    }
                }
                .buttonStyle(.borderless)
                .accessibilityLabel(row.collapsed ? L10n.Tasks.subTasksShow(row.title) : L10n.Tasks.subTasksHide(row.title))
            }
        }
        .accessibilityElement(children: .contain)
        .contextMenu {
            if state.canReorder {
                Button(L10n.Tasks.actionMoveUp) { vm.tree.onMoveUp(row: row) }
                Button(L10n.Tasks.actionMoveDown) { vm.tree.onMoveDown(row: row) }
                if let target = row.nestTitle(section: section) {
                    Button(L10n.Tasks.actionNest(target)) { vm.tree.onNest(row: row) }
                }
                if row.parentId != nil {
                    Button(L10n.Tasks.actionUnnest(row.parentTitleIn(section: section) ?? "")) { vm.tree.onUnnest(row: row) }
                }
                Divider()
            }
            Button(L10n.Ui.actionDelete, role: .destructive) { vm.tasks.onDelete(id: row.id) }
        }
    }
}

/// Due state and last completion of a repeating task. The text carries the meaning; color only supports it.
private struct ScheduleLines: View {
    let schedule: ScheduleInfo

    var body: some View {
        let days = Int(schedule.dueInDays)
        let due = days < 0 ? countText(-days, one: L10n.Tasks.overdueOne, other: L10n.Tasks.overdueOther)
            : days == 0 ? L10n.Tasks.dueToday
            : countText(days, one: L10n.Tasks.dueInOne, other: L10n.Tasks.dueInOther)
        Text(due).font(.caption).foregroundStyle(days < 0 ? .red : .secondary)
        let last: String = {
            guard schedule.lastDoneBy != nil, let ago = schedule.lastDoneDaysAgo?.intValue else { return L10n.Tasks.neverDone }
            return ago <= 0 ? L10n.Tasks.lastDoneToday : countText(ago, one: L10n.Tasks.lastDoneAgoOne, other: L10n.Tasks.lastDoneAgoOther)
        }()
        HStack(spacing: 4) {
            if let by = schedule.lastDoneBy { Text(by.emoji ?? "👤") }
            Text(last)
        }
        .font(.caption)
        .foregroundStyle(.secondary)
        .accessibilityElement(children: .combine)
    }
}

/// The add field at the bottom. The ViewModel owns the text, as in onboarding.
private struct AddTaskBar: View {
    let state: ListDetailUiState
    let kind: ListKind
    let events: ListDetailViewModel.TaskEvents

    var body: some View {
        HStack {
            BoundField(label: kind == .shopping ? L10n.Tasks.addItemHint : L10n.Tasks.addTaskHint,
                       text: state.newTaskTitle, enabled: true,
                       onChange: events.onNewTitleChange(title:), onSubmit: events.onAdd)
            Button(action: events.onAdd) { Label(L10n.Tasks.actionAdd, systemImage: "plus") }
                .labelStyle(.iconOnly)
                .disabled(state.newTaskTitle.trimmingCharacters(in: .whitespaces).isEmpty)
                .help(L10n.Tasks.actionAdd)
        }
        .padding(12)
    }
}
