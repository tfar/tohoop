import SwiftUI
import UserNotifications
import TohoopKit

// Household features in the native app (ADR-0044 to ADR-0052), as in the Compose app.

extension GrocerySection {
    /// The name of a grocery section in the current language (ADR-0045).
    var label: String {
        switch self {
        case .produce: L10n.Ui.sectionProduce
        case .bakery: L10n.Ui.sectionBakery
        case .dairy: L10n.Ui.sectionDairy
        case .meatFish: L10n.Ui.sectionMeatFish
        case .frozen: L10n.Ui.sectionFrozen
        case .pantry: L10n.Ui.sectionPantry
        case .snacks: L10n.Ui.sectionSnacks
        case .drinks: L10n.Ui.sectionDrinks
        case .household: L10n.Ui.sectionHousehold
        case .personalCare: L10n.Ui.sectionPersonalCare
        case .babyPet: L10n.Ui.sectionBabyPet
        default: L10n.Ui.sectionOther
        }
    }
}

extension Effort {
    var label: String { self == .quick ? L10n.Ui.effortQuick : L10n.Ui.effortBig }
}

enum Prices {
    /// Hundredths in the currency of this Mac's locale; no currency is stored (ADR-0052).
    static func format(_ hundredths: Int64) -> String {
        (Double(hundredths) / 100).formatted(.currency(code: Locale.current.currency?.identifier ?? "EUR"))
    }

    /// "1.29" for the price field.
    static func text(_ hundredths: Int64) -> String {
        String(format: "%d.%02d", hundredths / 100, hundredths % 100)
    }
}

/// The "how due" bar of a chore (ADR-0046) and the line with turn, effort and price. The texts
/// carry the meaning, so VoiceOver skips the bar.
struct ChoreExtras: View {
    let row: TaskItem

    var body: some View {
        if let fill = row.dueFill?.floatValue, let schedule = row.schedule {
            let days = Int(schedule.dueInDays)
            ProgressView(value: Double(fill))
                .tint(days < 0 ? .red : days == 0 ? .orange : .accentColor)
                .frame(maxWidth: 160)
                .accessibilityHidden(true)
        }
        let parts = [row.turn.map { L10n.Ui.turnOf($0.text) }, row.effort?.label, row.price.map { Prices.format($0.int64Value) }]
            .compactMap { $0 }
        if !parts.isEmpty {
            Text(parts.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary)
        }
    }
}

/// The first photo of the task, small and decorative (ADR-0052).
struct RowPhoto: View {
    let row: TaskItem

    var body: some View {
        if let photo = row.photo, let image = NSImage(data: photo.bytes.data) {
            Image(nsImage: image)
                .resizable()
                .scaledToFill()
                .frame(width: 32, height: 32)
                .clipShape(RoundedRectangle(cornerRadius: 5))
                .accessibilityHidden(true)
        }
    }
}

/// Reminder, section, price, effort and rotation in the task editor (ADR-0044 to ADR-0052).
struct HouseholdSection: View {
    let editor: TaskEditor
    let today: Kotlinx_datetimeLocalDate
    let events: ListDetailViewModel.HouseholdEvents
    @State private var reminderTime = Date()
    @State private var price = ""

    private var household: HouseholdUi { editor.household }
    /// A task with a due date reminds on that day; any other task once on a chosen date.
    private var onDueDate: Bool { editor.canPostpone || editor.due != nil }

    var body: some View {
        Section(L10n.Ui.reminderLabel) {
            DatePicker(L10n.Ui.reminderSet, selection: $reminderTime,
                       displayedComponents: onDueDate ? [.hourAndMinute] : [.date, .hourAndMinute])
            HStack {
                Button(L10n.Ui.reminderSet) {
                    // Ask in context, when the user sets a reminder (AGENTS.md §7.4).
                    _Concurrency.Task { _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) }
                    let seconds = Int64(reminderTime.timeIntervalSince1970)
                    let parts = Calendar.current.dateComponents([.hour, .minute], from: reminderTime)
                    events.onReminder(id: editor.id, reminder: onDueDate
                        ? HouseholdHelpersKt.reminderOnDueDate(hour: Int32(parts.hour ?? 18), minute: Int32(parts.minute ?? 0))
                        : HouseholdHelpersKt.reminderOnce(epochSeconds: seconds))
                }
                if household.reminder != nil {
                    Button(L10n.Ui.reminderRemove) { events.onReminder(id: editor.id, reminder: nil) }
                }
            }
            Text(reminderText).font(.caption).foregroundStyle(.secondary)
        }
        .onAppear {
            if let reminder = household.reminder {
                reminderTime = Date(timeIntervalSince1970: TimeInterval(HouseholdHelpersKt.reminderEpochSeconds(reminder: reminder)))
            }
            price = household.price.map { Prices.text($0.int64Value) } ?? ""
        }
        if household.shopping {
            Section {
                Picker(L10n.Ui.sectionLabel, selection: Binding(get: { household.section ?? .other },
                                                                set: { events.onSection(id: editor.id, section: $0) })) {
                    ForEach(GrocerySection.entries, id: \.self) { Text($0.label).tag($0) }
                }
                TextField(L10n.Ui.priceLabel, text: $price, prompt: Text(L10n.Ui.priceHint))
                    .onSubmit { events.onPrice(id: editor.id, text: price) }
                    .onChange(of: price) { _, text in events.onPrice(id: editor.id, text: text) }
            }
        }
        Section(L10n.Ui.effortLabel) {
            Picker(L10n.Ui.effortLabel, selection: Binding(get: { household.effort?.name ?? "" },
                                                           set: { name in events.onEffort(id: editor.id, effort: Effort.entries.first { $0.name == name }) })) {
                Text(L10n.Ui.effortQuick).tag(Effort.quick.name)
                Text(L10n.Ui.effortNormal).tag("")
                Text(L10n.Ui.effortBig).tag(Effort.big.name)
            }
            .pickerStyle(.segmented)
            .labelsHidden()
        }
        if editor.canPostpone && household.people.count > 1 { rotationSection }
    }

    private var reminderText: String {
        switch household.reminder {
        case let due as ReminderOnDueDate:
            L10n.Ui.reminderOnDue(Dates.time(due.time))
        case is ReminderOnce:
            Date(timeIntervalSince1970: TimeInterval(HouseholdHelpersKt.reminderEpochSeconds(reminder: household.reminder!))).formatted(date: .abbreviated, time: .shortened)
        default:
            L10n.Ui.reminderNone
        }
    }

    /// People in the order chosen; a click adds or removes one. Then the mode (ADR-0048).
    private var rotationSection: some View {
        let chosen = HouseholdHelpersKt.rotationPeople(rotation: household.rotation)
        let weekly = household.rotation?.mode == .weekly
        func update(_ order: [String], _ isWeekly: Bool) {
            events.onRotation(id: editor.id, rotation: HouseholdHelpersKt.rotationOf(
                people: order, weekly: isWeekly, start: household.rotation?.start ?? today))
        }
        return Section(L10n.Ui.rotationLabel) {
            HStack {
                ForEach(household.people, id: \.self) { person in
                    let id = HouseholdHelpersKt.personId(person: person)
                    let place = chosen.firstIndex(of: id)
                    Toggle(place.map { "\($0 + 1). \(person.text)" } ?? person.text,
                           isOn: Binding(get: { place != nil }, set: { on in
                               update(on ? chosen + [id] : chosen.filter { $0 != id }, weekly)
                           }))
                        .toggleStyle(.button)
                }
            }
            if !chosen.isEmpty {
                Picker(L10n.Ui.rotationLabel, selection: Binding(get: { weekly }, set: { update(chosen, $0) })) {
                    Text(L10n.Ui.rotationAfterDone).tag(false)
                    Text(L10n.Ui.rotationWeekly).tag(true)
                }
                .pickerStyle(.segmented)
                .labelsHidden()
            }
        }
    }
}

/// Above the sidebar's lists: the household pause with "End pause" (ADR-0047), and the sync
/// line with "Pause chores…"; a click on the sync line opens the sync details (ADR-0050).
struct FolderStatusBar: View {
    @State private var status: Observed<FolderStatusUiState>
    let viewModel: ListsViewModel
    @State private var details = false
    @State private var pausing = false

    init(kit: TohoopKit, viewModel: ListsViewModel) {
        self.viewModel = viewModel
        _status = State(initialValue: Observed(kit.folderStatus(screen: viewModel)))
    }

    var body: some View {
        let state = status.value
        VStack(alignment: .leading, spacing: 4) {
            ForEach(state.pauses, id: \.self) { paused in
                HStack {
                    let until = Dates.medium(paused.pause.until)
                    Text(state.syncs.count > 1 ? L10n.Ui.pauseBannerIn(paused.name, until) : L10n.Ui.pauseBanner(until))
                    Spacer()
                    Button(L10n.Ui.pauseEnd) { viewModel.status.onEndPause(folder: paused.folder) }
                }
                .padding(6)
                .background(.quaternary, in: RoundedRectangle(cornerRadius: 6))
            }
            HStack {
                Button { details = true } label: {
                    Text(Self.line(state.lastSuccess, Int(state.waiting))).font(.caption).foregroundStyle(.secondary)
                }
                .buttonStyle(.plain)
                .help(L10n.Ui.syncDetails)
                .accessibilityHint(L10n.Ui.syncDetails)
                Spacer()
                if state.pauses.isEmpty { Button(L10n.Ui.pauseAction) { pausing = true }.font(.caption) }
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .sheet(isPresented: $details) { SyncSheet(state: state, onSyncNow: viewModel.status.onSyncNow) { details = false } }
        .sheet(isPresented: $pausing) {
            if let today = state.today {
                PostponeDateSheet(today: today, initial: today.plusDays(days: 7), title: L10n.Ui.pauseTitle,
                                  confirm: L10n.Ui.pauseTitle, onPick: { until in
                                      state.syncs.forEach { viewModel.status.onPause(folder: $0.folder, until: until) }
                                      pausing = false
                                  }, onCancel: { pausing = false })
            }
        }
    }

    static func line(_ lastSuccess: KotlinInstant?, _ waiting: Int) -> String {
        let last = lastSuccess.map { instant -> String in
            let date = Date(timeIntervalSince1970: TimeInterval(instant.epochSeconds))
            return L10n.Ui.syncLast(date.formatted(date: .abbreviated, time: .omitted), date.formatted(date: .omitted, time: .shortened))
        } ?? L10n.Ui.syncNotYet
        return waiting > 0 ? "\(last) · \(countText(waiting, one: L10n.Ui.syncWaitingOne, other: L10n.Ui.syncWaitingOther))" : last
    }
}

/// Per shared folder: last sync, waiting changes and the last problem (ADR-0050).
private struct SyncSheet: View {
    let state: FolderStatusUiState
    let onSyncNow: () -> Void
    let onClose: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(L10n.Ui.syncTitle).font(.title3.weight(.semibold))
            ForEach(state.syncs, id: \.self) { folder in
                VStack(alignment: .leading, spacing: 2) {
                    if state.syncs.count > 1 { Text(folder.name).font(.headline) }
                    Text(FolderStatusBar.line(folder.lastSuccess, Int(folder.waiting)))
                    if folder.failed { Text(L10n.Ui.syncProblem).foregroundStyle(.red) }
                }
            }
            HStack {
                Spacer()
                Button(L10n.Ui.actionSyncNow, action: onSyncNow)
                Button(L10n.Ui.actionClose, action: onClose).keyboardShortcut(.defaultAction)
            }
        }
        .padding(20)
        .frame(minWidth: 360)
    }
}

extension Dates {
    /// A time of day in the user's locale, for example "6:00 PM" or "18:00".
    static func time(_ time: Kotlinx_datetimeLocalTime) -> String {
        let date = Calendar.current.date(bySettingHour: Int(time.hour), minute: Int(time.minute), second: 0, of: Date()) ?? Date()
        return date.formatted(date: .omitted, time: .shortened)
    }
}
