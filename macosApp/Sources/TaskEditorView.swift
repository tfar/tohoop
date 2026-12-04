import AppKit
import SwiftUI
import TohoopKit
import UniformTypeIdentifiers

/// The task editor, as `TaskEditorDialog` in Compose: the fields, then when (repeat, due date,
/// postpone, reminder), the household fields, tags, sub-tasks and files, and a closed activity. Save writes one change; Delete deletes with undo.
struct TaskEditorView: View {
    let editor: TaskEditor
    let vm: ListDetailViewModel
    var today: Kotlinx_datetimeLocalDate?
    @State private var pickingDate = false
    @State private var pickingDue = false
    @State private var activityOpen = false

    private var events: ListDetailViewModel.EditorEvents { vm.editor }

    private func save() {
        if !editor.draft.title.trimmingCharacters(in: .whitespaces).isEmpty { events.onSave() }
    }

    var body: some View {
        VStack(spacing: 0) {
            // A sheet shows no navigation title on macOS: the heading names the dialog, as in Compose.
            Text(L10n.Tasks.editorTitle).font(.headline).accessibilityAddTraits(.isHeader)
                .frame(maxWidth: .infinity, alignment: .leading).padding([.horizontal, .top])
            Form {
                Section {
                    // Return saves, as the Save button does: the field sends its text first.
                    BoundField(label: L10n.Tasks.editorTaskTitle, text: editor.draft.title,
                               onChange: { events.onDraftChange(draft: editor.draft.withTitle(title: $0)) },
                               onSubmit: save)
                    BoundField(label: L10n.Tasks.editorQuantity, text: editor.draft.quantity ?? "",
                               onChange: { events.onDraftChange(draft: editor.draft.withQuantity(quantity: $0)) },
                               onSubmit: save)
                    BoundField(label: L10n.Tasks.editorNotes, text: editor.draft.notes, multiline: true) {
                        events.onDraftChange(draft: editor.draft.withNotes(notes: $0))
                    }
                    Button { vm.move.onOpen(id: editor.id) } label: {
                        Label(L10n.Tasks.actionMoveTo, systemImage: "folder")
                    }
                }
                if let parent = editor.parentTitle {
                    Section {
                        Text(L10n.Tasks.subTaskOf(parent)).font(.headline)
                        Text(L10n.Tasks.subTaskNoRepeat).font(.caption).foregroundStyle(.secondary)
                    }
                }
                // Sub-tasks do not repeat; their parent resets them (ADR-0022).
                if editor.parentTitle == nil { RecurrenceSection(draft: editor.recurrence, today: today, events: events) }
                // The due date of a one-time task (ADR-0041 rule 2).
                if editor.canSetDue, let today {
                    Section(L10n.Ui.dueDate) {
                        Text(editor.due.map { L10n.Ui.dueOn(Dates.medium($0)) } ?? L10n.Ui.noDueDate)
                        HStack {
                            Button(L10n.Ui.dueDatePick) { pickingDue = true }
                            if editor.due != nil {
                                Button(L10n.Ui.noDueDate) { vm.postpone.onDueChange(id: editor.id, date: nil) }
                            }
                        }
                    }
                    .sheet(isPresented: $pickingDue) {
                        PostponeDateSheet(today: today, initial: editor.due ?? today, title: L10n.Ui.dueDate, confirm: L10n.Ui.dueDate,
                                          onPick: {
                                              vm.postpone.onDueChange(id: editor.id, date: $0)
                                              pickingDue = false
                                          }, onCancel: { pickingDue = false })
                    }
                }
                if editor.canPostpone, let today {
                    Section {
                        HStack {
                            Button(L10n.Ui.skipThisTime) { vm.postpone.onSkip(id: editor.id) }
                            Menu(L10n.Ui.postpone) {
                                Button(L10n.Ui.postponeTomorrow) { vm.postpone.onPostponeTo(id: editor.id, date: today.plusDays(days: 1)) }
                                Button(L10n.Ui.postponeIn3Days) { vm.postpone.onPostponeTo(id: editor.id, date: today.plusDays(days: 3)) }
                                Divider()
                                Button(L10n.Ui.postponePickDate) { pickingDate = true }
                            }
                            .fixedSize()
                        }
                    }
                    .sheet(isPresented: $pickingDate) {
                        PostponeDateSheet(today: today, onPick: {
                            vm.postpone.onPostponeTo(id: editor.id, date: $0)
                            pickingDate = false
                        }, onCancel: { pickingDate = false })
                    }
                }
                // The reminder ends the "When" part; the household fields follow (ADR-0044 to ADR-0052).
                if let today { HouseholdSection(editor: editor, today: today, events: vm.household) }
                TagSection(editor: editor, events: events)
                if let lines = editor.subTasks { SubTaskSection(editor: editor, lines: lines, events: vm.tree) }
                AttachmentSection(editor: editor, events: vm.attachments)
                // Tracked time has its own section: fixing a forgotten timer is common (ADR-0053).
                TimeLogSection(editor: editor, events: vm.time)
                // Statistics, completions and changes, closed at first (ADR-0020).
                ActivityToggle(details: editor.details, open: $activityOpen)
                if activityOpen {
                    if let stats = editor.stats {
                        Section(L10n.Ui.taskStatsTitle) {
                            TaskStatsBlock(total: Int(stats.total), currentStreak: Int(stats.currentStreak), bestStreak: Int(stats.bestStreak),
                                           recentOnTime: Int(stats.recentOnTime), recentDue: Int(stats.recentDue),
                                           averageDays: stats.averageDays?.doubleValue, plannedDays: stats.plannedDays,
                                           people: stats.people.map { ($0.person, Int($0.count)) }, days: stats.heatMap)
                        }
                    }
                    HistorySection(history: editor.history, events: events)
                    ChangeTimeline(details: editor.details, changes: editor.changes)
                }
            }
            .formStyle(.grouped)
            Divider()
            HStack {
                // Red, apart from Cancel and Save, as in the Compose editor.
                Button(role: .destructive, action: events.onDelete) { Text(L10n.Ui.actionDelete).foregroundStyle(.red) }
                Spacer()
                Button(L10n.Ui.actionCancel, action: events.onDismiss).keyboardShortcut(.cancelAction)
                Button(L10n.Ui.actionSave, action: events.onSave)
                    .keyboardShortcut(.defaultAction)
                    .disabled(editor.draft.title.trimmingCharacters(in: .whitespaces).isEmpty)
            }
            .padding()
        }
        .frame(minWidth: 460, idealWidth: 520, minHeight: 520, idealHeight: 640)
        .navigationTitle(L10n.Tasks.editorTitle)
        // Files dropped on the editor become attachments, as on the desktop JVM app.
        .onDrop(of: [.fileURL], isTargeted: nil) { providers in
            for provider in providers {
                _ = provider.loadObject(ofClass: URL.self) { url, _ in
                    guard let url else { return }
                    DispatchQueue.main.async { vm.attachments.onAdd(file: Attachments.picked(url)) }
                }
            }
            return true
        }
    }
}

// MARK: - Attachments

enum Attachments {
    /// A picked or dropped file for the shared code, which reads it only when needed.
    static func picked(_ url: URL) -> PickedFile {
        let values = try? url.resourceValues(forKeys: [.fileSizeKey, .contentTypeKey])
        let mime = values?.contentType?.preferredMIMEType ?? "application/octet-stream"
        return FilesKt.pickedFile(path: url.path, name: url.lastPathComponent, mimeType: mime,
                                  size: Int64(values?.fileSize ?? 0))
    }
}

private struct AttachmentSection: View {
    let editor: TaskEditor
    let events: ListDetailViewModel.AttachmentEvents

    var body: some View {
        Section(L10n.Tasks.attachmentsTitle) {
            ForEach(editor.attachments, id: \.self) { item in
                let attachment = item.attachment
                HStack(spacing: 12) {
                    Button { events.onOpen(attachment: attachment) } label: {
                        HStack(spacing: 12) {
                            preview(item)
                            VStack(alignment: .leading) {
                                Text(attachment.name)
                                Text(ByteSize.text(attachment.size)).font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(L10n.Tasks.attachOpen(attachment.name))
                    Button { events.onRemove(attachment: attachment) } label: { Image(systemName: "xmark") }
                        .buttonStyle(.borderless)
                        .accessibilityLabel(L10n.Tasks.attachRemove(attachment.name))
                        .help(L10n.Tasks.attachRemove(attachment.name))
                }
            }
            if let notice = editor.attachmentNotice {
                Text(notice.text).font(.caption).foregroundStyle(notice == .adding ? Color.secondary : Color.red)
            }
            HStack {
                Button { pick(images: true) } label: { Label(L10n.Tasks.attachPicture, systemImage: "photo") }
                Button { pick(images: false) } label: { Label(L10n.Tasks.attachFile, systemImage: "paperclip") }
            }
        }
    }

    @ViewBuilder
    private func preview(_ item: AttachmentUi) -> some View {
        if let thumbnail = item.thumbnail, let image = NSImage(data: thumbnail.data()) {
            Image(nsImage: image).resizable().scaledToFill().frame(width: 40, height: 40).clipShape(RoundedRectangle(cornerRadius: 6))
                .accessibilityHidden(true)
        } else {
            Image(systemName: item.attachment.isImage ? "photo" : "doc").font(.title2).frame(width: 40, height: 40)
                .accessibilityHidden(true)
        }
    }

    private func pick(images: Bool) {
        let panel = NSOpenPanel()
        panel.allowsMultipleSelection = true
        if images { panel.allowedContentTypes = [.image] }
        guard panel.runModal() == .OK else { return }
        panel.urls.forEach { events.onAdd(file: Attachments.picked($0)) }
    }
}

extension AttachmentNotice {
    var text: String {
        switch self {
        case .adding: L10n.Tasks.attachAdding
        case .tooLarge: L10n.Tasks.attachTooLarge
        case .unreadable: L10n.Tasks.attachUnreadable
        case .notYetAvailable: L10n.Tasks.attachNotYet
        case .offline: L10n.Tasks.attachOffline
        default: L10n.Tasks.attachNoApp
        }
    }
}

// MARK: - Sub-tasks, repeat, history

private struct SubTaskSection: View {
    let editor: TaskEditor
    let lines: [SubTaskLine]
    let events: ListDetailViewModel.TreeEvents

    var body: some View {
        Section(L10n.Tasks.editorSubTasks) {
            // The field comes first: it stays in place while new sub-tasks appear below it.
            HStack {
                BoundField(label: L10n.Tasks.newSubTask, text: editor.newSubTaskTitle,
                           onChange: events.onNewSubTaskTitleChange(title:), onSubmit: events.onAddSubTask)
                Button(action: events.onAddSubTask) { Image(systemName: "plus") }
                    .buttonStyle(.borderless)
                    .disabled(editor.newSubTaskTitle.trimmingCharacters(in: .whitespaces).isEmpty)
                    .accessibilityLabel(L10n.Tasks.actionAddSubTask)
                    .help(L10n.Tasks.actionAddSubTask)
            }
            ForEach(lines, id: \.self) { line in
                Toggle(isOn: Binding(get: { line.done }, set: { _ in events.onToggleSubTaskDone(line: line) })) {
                    Text(line.title).strikethrough(line.done)
                }
                .toggleStyle(.checkbox)
                .accessibilityLabel(line.done ? L10n.Tasks.taskMarkOpen(line.title) : L10n.Tasks.taskMarkDone(line.title))
            }
        }
    }
}

/// Recurrence choice (ADR-0011): an interval in days, weeks or calendar months, weekdays with a
/// week rhythm, and the start date of a fixed schedule (ADR-0042), as in Compose.
private struct RecurrenceSection: View {
    let draft: RecurrenceDraft
    let today: Kotlinx_datetimeLocalDate?
    let events: ListDetailViewModel.EditorEvents
    @State private var pickingStart = false

    var body: some View {
        Section(L10n.Tasks.editorRepeat) {
            Picker(L10n.Tasks.editorRepeat, selection: Binding(get: { draft.kind },
                                                               set: { events.onRecurrenceChange(draft: draft.withKind(kind: $0)) })) {
                Text(L10n.Tasks.repeatNone).tag(RepeatKind.none)
                Text(L10n.Tasks.repeatAfterDone).tag(RepeatKind.afterDone)
                Text(L10n.Tasks.repeatEveryN).tag(RepeatKind.everyNDays)
                Text(L10n.Tasks.repeatWeekdays).tag(RepeatKind.weekdays)
            }
            .labelsHidden()
            .pickerStyle(.radioGroup)
            switch draft.kind {
            case .afterDone, .everyNDays:
                BoundField(label: L10n.Tasks.repeatEvery, text: draft.count) {
                    events.onRecurrenceChange(draft: draft.withCount(count: $0))
                }
                Picker(L10n.Tasks.repeatUnit, selection: Binding(get: { draft.unit },
                                                                 set: { events.onRecurrenceChange(draft: draft.withUnit(unit: $0)) })) {
                    Text(L10n.Tasks.repeatUnitDays).tag(IntervalUnit.days)
                    Text(L10n.Tasks.repeatUnitWeeks).tag(IntervalUnit.weeks)
                    Text(L10n.Tasks.repeatUnitMonths).tag(IntervalUnit.months)
                }
                .pickerStyle(.segmented)
                if !draft.countValid {
                    Text(L10n.Tasks.repeatCountError(Int(draft.unit.max))).font(.caption).foregroundStyle(.red)
                }
            case .weekdays:
                HStack {
                    ForEach(EditorHelpersKt.weekdays(), id: \.self) { day in
                        Toggle(day.label, isOn: Binding(get: { draft.weekdays.contains(day) },
                                                        set: { _ in events.onRecurrenceChange(draft: draft.toggling(day: day)) }))
                            .toggleStyle(.button)
                    }
                }
                BoundField(label: L10n.Tasks.repeatWeeks, text: draft.weeks) {
                    events.onRecurrenceChange(draft: draft.withWeeks(weeks: $0))
                }
                if !draft.weeksValid { Text(L10n.Tasks.repeatWeeksError).font(.caption).foregroundStyle(.red) }
            default:
                EmptyView()
            }
            // A fixed schedule or a week rhythm counts from its start (ADR-0042 rule 4).
            if draft.hasStart, let today {
                let start = draft.anchor ?? today
                HStack {
                    Text(L10n.Tasks.repeatStart(Dates.medium(start)))
                    Spacer()
                    Button(L10n.Tasks.repeatStartChange) { pickingStart = true }
                }
                .sheet(isPresented: $pickingStart) {
                    PostponeDateSheet(today: today, initial: start, title: L10n.Tasks.repeatStartChange,
                                      confirm: L10n.Tasks.repeatStartChange, onPick: {
                                          events.onRecurrenceChange(draft: draft.withAnchor(anchor: $0))
                                          pickingStart = false
                                      }, onCancel: { pickingStart = false })
                }
            }
        }
    }
}

extension Kotlinx_datetimeDayOfWeek {
    var label: String {
        switch self {
        case .monday: L10n.Tasks.weekdayMonday
        case .tuesday: L10n.Tasks.weekdayTuesday
        case .wednesday: L10n.Tasks.weekdayWednesday
        case .thursday: L10n.Tasks.weekdayThursday
        case .friday: L10n.Tasks.weekdayFriday
        case .saturday: L10n.Tasks.weekdaySaturday
        default: L10n.Tasks.weekdaySunday
        }
    }
}

private struct HistorySection: View {
    let history: [HistoryEntry]
    let events: ListDetailViewModel.EditorEvents

    var body: some View {
        if !history.isEmpty {
            Section(L10n.Tasks.historyTitle) {
                ForEach(history, id: \.self) { entry in
                    HStack {
                        PersonInline(person: entry.by)
                        Text(entry.daysAgo <= 0 ? L10n.Tasks.historyToday
                             : countText(Int(entry.daysAgo), one: L10n.Tasks.historyDaysAgoOne, other: L10n.Tasks.historyDaysAgoOther))
                        Spacer()
                        if entry.canUndo { Button(L10n.Tasks.actionUndo) { events.onUndo(entry: entry) } }
                    }
                }
            }
        }
    }
}

/// "Activity" with the last change; it opens and closes the activity sections below it.
private struct ActivityToggle: View {
    let details: TaskDetails?
    @Binding var open: Bool

    var body: some View {
        Section {
            Button { open.toggle() } label: {
                HStack(alignment: .firstTextBaseline) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(L10n.Tasks.activityTitle).font(.headline).accessibilityAddTraits(.isHeader)
                        if let stamp = details?.changed {
                            Text(L10n.Tasks.activityLastChange(stamp.whenText)).foregroundStyle(.secondary)
                        }
                    }
                    Spacer()
                    Image(systemName: open ? "chevron.up" : "chevron.down").foregroundStyle(.secondary)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityHint(open ? L10n.Tasks.activityHide : L10n.Tasks.activityShow)
        }
    }
}

/// The changes as a timeline grouped by day, newest first: the text uses the full width and
/// wraps, with person and time below it (ADR-0020). The newest five, then "Show all".
private struct ChangeTimeline: View {
    let details: TaskDetails?
    let changes: [ChangeUi]
    @State private var showAll = false

    private struct Entry: Hashable {
        let stamp: StampUi
        let text: String
    }

    private var entries: [Entry] {
        let list = changes.map { change in
            Entry(stamp: change.stamp, text: change.kinds.map { $0.text(title: change.title) }.joined(separator: " · "))
        }
        guard list.isEmpty, let details else { return list }
        // Without a change history: created and done from the details.
        return [details.done.map { Entry(stamp: $0, text: L10n.Tasks.changeDone) },
                Entry(stamp: details.created, text: L10n.Tasks.changeCreated)].compactMap { $0 }
    }

    var body: some View {
        let list = entries
        let shown = showAll ? list : Array(list.prefix(5))
        if !list.isEmpty {
            Section(L10n.Tasks.changesTitle) {
                ForEach(days(shown), id: \.0) { day, items in
                    Text(day).font(.subheadline.weight(.semibold)).foregroundStyle(.secondary)
                        .accessibilityAddTraits(.isHeader)
                    ForEach(items, id: \.self) { entry in
                        HStack(alignment: .top, spacing: 10) {
                            Avatar(emoji: entry.stamp.person?.emoji,
                                   colorName: entry.stamp.person.flatMap { TimeHelpersKt.personColorName(person: $0) }, size: 26)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(entry.text).fixedSize(horizontal: false, vertical: true)
                                Text(meta(entry.stamp)).font(.caption).foregroundStyle(.secondary)
                            }
                        }
                        .accessibilityElement(children: .combine)
                    }
                }
                if !showAll && list.count > 5 {
                    Button(L10n.Tasks.activityShowAll(list.count)) { showAll = true }
                }
            }
        }
    }

    private func date(_ stamp: StampUi) -> Date { Date(timeIntervalSince1970: TimeInterval(stamp.epochSeconds())) }

    private func meta(_ stamp: StampUi) -> String {
        [stamp.person?.text, date(stamp).formatted(date: .omitted, time: .shortened)].compactMap { $0 }.joined(separator: " · ")
    }

    /// The entries by day, in their order: "Today", "Yesterday" or the date.
    private func days(_ list: [Entry]) -> [(String, [Entry])] {
        var result: [(String, [Entry])] = []
        for entry in list {
            let day = date(entry.stamp)
            let label = Calendar.current.isDateInToday(day) ? L10n.Tasks.activityToday
                : Calendar.current.isDateInYesterday(day) ? L10n.Tasks.activityYesterday
                : day.formatted(date: .abbreviated, time: .omitted)
            if result.last?.0 == label { result[result.count - 1].1.append(entry) } else { result.append((label, [entry])) }
        }
        return result
    }
}

extension TaskChangeKind {
    func text(title: String?) -> String {
        switch self {
        case .created: L10n.Tasks.changeCreated
        case .title: title.map(L10n.Tasks.changeTitle) ?? L10n.Tasks.changeOther
        case .notes: L10n.Tasks.changeNotes
        case .quantity: L10n.Tasks.changeQuantity
        case .done: L10n.Tasks.changeDone
        case .reopened: L10n.Tasks.changeReopened
        case .`repeat`: L10n.Tasks.changeRepeat
        case .moved: L10n.Tasks.changeMoved
        case .order: L10n.Tasks.changeOrder
        case .tagAdded: L10n.Tasks.changeTagAdded
        case .tagRemoved: L10n.Tasks.changeTagRemoved
        case .deleted: L10n.Tasks.changeDeleted
        default: L10n.Tasks.changeOther
        }
    }
}

extension StampUi {
    var whenText: String {
        let date = Date(timeIntervalSince1970: TimeInterval(epochSeconds()))
        let time = date.formatted(date: .omitted, time: .shortened)
        return isToday ? time : L10n.Tasks.dateTime(date.formatted(date: .abbreviated, time: .omitted), time)
    }
}

/// A person's avatar and nickname in a line of text.
struct PersonInline: View {
    let person: PersonLabel

    var body: some View {
        HStack(spacing: 4) {
            Text(person.emoji ?? "👤")
            // Without a nickname the text is the emoji: show it once.
            if person.text != person.emoji { Text(person.text) }
        }
    }
}

// MARK: - Tags

private struct TagSection: View {
    let editor: TaskEditor
    let events: ListDetailViewModel.EditorEvents

    var body: some View {
        Section(L10n.Tasks.editorTags) {
            if !editor.tags.isEmpty {
                FlowTags(editor.tags) { choice in
                    Toggle(isOn: Binding(get: { choice.selected }, set: { _ in events.onToggleTag(choice: choice) })) {
                        Label(choice.tag.name, systemImage: choice.tag.kind.symbol)
                    }
                    .toggleStyle(.button)
                }
            }
            HStack {
                BoundField(label: L10n.Tasks.newTag, text: editor.newTagName,
                           onChange: events.onNewTagNameChange(name:), onSubmit: events.onCreateTag)
                Picker(L10n.Tasks.newTag, selection: Binding(get: { editor.newTagKind }, set: events.onNewTagKindChange(kind:))) {
                    Label(L10n.Tasks.tagKindShop, systemImage: TagKind.shop.symbol).tag(TagKind.shop)
                    Label(L10n.Tasks.tagKindGeneral, systemImage: TagKind.general.symbol).tag(TagKind.general)
                }
                .labelsHidden()
                .fixedSize()
                Button(action: events.onCreateTag) { Image(systemName: "plus") }
                    .buttonStyle(.borderless)
                    .disabled(editor.newTagName.trimmingCharacters(in: .whitespaces).isEmpty)
                    .accessibilityLabel(L10n.Tasks.actionAddTag)
                    .help(L10n.Tasks.actionAddTag)
            }
        }
    }
}

extension TagKind {
    /// The icon of `TagIcon` in Compose: a cart for shops, a tag otherwise.
    var symbol: String { self == .shop ? "cart" : "tag" }
}

/// Tag toggles that wrap to the next line, as Compose's FlowRow.
private struct FlowTags<Content: View>: View {
    let choices: [TagChoice]
    let content: (TagChoice) -> Content

    init(_ choices: [TagChoice], @ViewBuilder content: @escaping (TagChoice) -> Content) {
        self.choices = choices
        self.content = content
    }

    var body: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 110), alignment: .leading)], alignment: .leading) {
            ForEach(choices, id: \.self) { content($0) }
        }
    }
}
