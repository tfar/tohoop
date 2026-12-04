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
            .toolbar { ListToolbar(state: state, events: vm.view, tasks: vm.tasks, notifications: vm.notifications) }
            .sheet(isPresented: Binding(get: { state.editor != nil && state.move == nil }, set: { if !$0 { vm.editor.onDismiss() } })) {
                if let editor = state.editor { TaskEditorView(editor: editor, vm: vm, today: state.today) }
            }
            .sheet(isPresented: Binding(get: { state.move != nil }, set: { if !$0 { vm.move.onDismiss() } })) {
                if let move = state.move {
                    MoveTargetsView(title: L10n.Tasks.moveTaskTitle(move.title), targets: move.targets,
                                    recent: EditorHelpersKt.recentTargets(targets: move.targets, recent: move.recent),
                                    onPick: { vm.move.onPick(list: $0.id) }, onCancel: vm.move.onDismiss)
                }
            }
            .sheet(isPresented: Binding(get: { state.notifications != nil }, set: { if !$0 { vm.notifications.onClose() } })) {
                if let dialog = state.notifications { NotificationsView(dialog: dialog, events: vm.notifications) }
            }
            // A file to show with the system viewer (ADR-0029).
            .onChange(of: state.openFile?.id) { _, id in
                guard id != nil, let request = state.openFile else { return }
                vm.attachments.onOpened(opened: NSWorkspace.shared.open(URL(fileURLWithPath: request.path)))
            }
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
    let notifications: ListDetailViewModel.NotificationEvents

    var body: some ToolbarContent {
        ToolbarItemGroup {
            Button(action: events.onToggleFlat) {
                Label(state.flat ? L10n.Tasks.viewTree : L10n.Tasks.viewFlat,
                      systemImage: state.flat ? "list.bullet.indent" : "list.bullet")
            }
            .help(state.flat ? L10n.Tasks.viewTree : L10n.Tasks.viewFlat)
            Menu {
                Picker(L10n.Tasks.actionSort, selection: Binding(get: { state.sortMode }, set: events.onSortMode(mode:))) {
                    ForEach(state.sortModes, id: \.self) { Text($0.label).tag($0) }
                }
                .pickerStyle(.inline)
                // Shared, as the sort mode (ADR-0039).
                Toggle(L10n.Tasks.sortReversed, isOn: Binding(get: { state.sortReversed }, set: events.onSortReversed(reversed:)))
                Divider()
                Toggle(L10n.Tasks.hideDone, isOn: Binding(get: { state.hideDone }, set: events.onHideDone(hide:)))
                if state.flat != state.sharedFlat {
                    Button(L10n.Tasks.viewShare, action: events.onShareFlat)
                }
                Button(L10n.Tasks.removeDone, action: tasks.onRemoveDone).disabled(state.doneCount == 0)
                Divider()
                Button(L10n.Tasks.actionNotifications, action: notifications.onOpen)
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
        case .section: L10n.Ui.sortSection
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
            // The total of the open items with a price (ADR-0052).
            if let total = state.openTotal?.int64Value {
                Text(L10n.Ui.openTotal(Prices.format(total))).font(.headline)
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
        case let grocery as SectionTitleGrocery: grocery.section.label
        default: ""
        }
    }
}

/// One task: check box, then title, tags and schedule; a click on the text opens the editor,
/// as a tap does in Compose. The context menu holds the row actions.
private struct TaskRowView: View {
    let row: TaskItem
    let section: TaskSection
    let state: ListDetailUiState
    let vm: ListDetailViewModel
    @State private var pickingDate = false

    var body: some View {
        HStack(alignment: .top, spacing: 8) {
            if row.indented { Spacer().frame(width: 20) }
            CompleteControl(repeating: row.schedule != nil, done: row.done,
                            label: row.done ? L10n.Tasks.taskMarkOpen(row.title) : L10n.Tasks.taskMarkDone(row.title),
                            onCheck: { vm.tasks.onToggleDone(row: row) })
            Button { vm.tasks.onOpen(id: row.id) } label: { rowText }
                .buttonStyle(.plain)
            TimerRowButton(row: row) { vm.time.onStart(id: row.id) }
            RowPhoto(row: row)
                .accessibilityHint(L10n.Tasks.editorTitle)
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
            Button(L10n.Tasks.editorTitle) { vm.tasks.onOpen(id: row.id) }
            Button(L10n.Tasks.actionMoveTo) { vm.move.onOpen(id: row.id) }
            // Skip and postpone for a repeating task (ADR-0040).
            // Skip and postpone for a repeating task, postpone for a dated one-time task (ADR-0040).
            if row.schedule != nil || row.dueInDays != nil, let today = state.today {
                Divider()
                PostponeMenuItems(today: today, onSkip: row.schedule == nil ? nil : { vm.postpone.onSkip(id: row.id) },
                                  onPostpone: { vm.postpone.onPostponeTo(id: row.id, date: $0) },
                                  onPick: { pickingDate = true })
            }
            Divider()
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
        .sheet(isPresented: $pickingDate) {
            if let today = state.today {
                PostponeDateSheet(today: today, onPick: {
                    vm.postpone.onPostponeTo(id: row.id, date: $0)
                    pickingDate = false
                }, onCancel: { pickingDate = false })
            }
        }
    }

    private var rowText: some View {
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
            if let days = row.dueInDays?.intValue { DueLine(days: days) }
            ChoreExtras(row: row)
            StreakBadge(streak: Int(row.streak))
            if row.attachmentCount > 0 {
                Label(countText(Int(row.attachmentCount), one: L10n.Tasks.attachmentsCountOne, other: L10n.Tasks.attachmentsCountOther),
                      systemImage: "paperclip")
                    .font(.caption).foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(Rectangle())
    }
}

/// Due state and last completion of a repeating task. The text carries the meaning; color only supports it.
/// "Due today", "Due in 3 days" or "2 days overdue", for repeating and dated one-time tasks
/// (ADR-0041 rule 4). The text carries the meaning; color only supports it.
private struct DueLine: View {
    let days: Int

    var body: some View {
        let due = days < 0 ? countText(-days, one: L10n.Tasks.overdueOne, other: L10n.Tasks.overdueOther)
            : days == 0 ? L10n.Tasks.dueToday
            : countText(days, one: L10n.Tasks.dueInOne, other: L10n.Tasks.dueInOther)
        Text(due).font(.caption).foregroundStyle(days < 0 ? .red : .secondary)
    }
}

private struct ScheduleLines: View {
    let schedule: ScheduleInfo

    var body: some View {
        DueLine(days: Int(schedule.dueInDays))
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
        VStack(alignment: .leading, spacing: 6) {
            if let found = state.quickAdd, found.found.count > 0 { QuickAddHints(result: found, events: events) }
            if !state.suggestions.isEmpty { Suggestions(titles: state.suggestions, events: events) }
            field
        }
        .padding(12)
    }

    private var field: some View {
        HStack {
            BoundField(label: kind == .shopping ? L10n.Tasks.addItemHint : L10n.Tasks.addTaskHint,
                       text: state.newTaskTitle, enabled: true,
                       onChange: events.onNewTitleChange(title:), onSubmit: events.onAdd)
            Button(action: events.onAdd) { Label(L10n.Tasks.actionAdd, systemImage: "plus") }
                .labelStyle(.iconOnly)
                .disabled(state.newTaskTitle.trimmingCharacters(in: .whitespaces).isEmpty)
                .help(L10n.Tasks.actionAdd)
        }
    }
}
