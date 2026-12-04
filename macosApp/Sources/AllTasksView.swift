import SwiftUI
import TohoopKit

/// All open tasks of the shown folders, grouped by due date (ADR-0035), as `AllTasksScreen` in
/// Compose. A click on a task opens its list; the check completes it in its own folder.
struct AllTasksView: View {
    @State private var model: ScreenModel<AllTasksViewModel, AllTasksUiState>
    @Binding var planRequested: Bool
    let onOpenList: (ListSelection) -> Void

    init(kit: TohoopKit, sources: [FolderSource], planRequested: Binding<Bool>, onOpenList: @escaping (ListSelection) -> Void) {
        _model = State(initialValue: ScreenModel(kit.screens.allTasks(folders: sources)))
        _planRequested = planRequested
        self.onOpenList = onOpenList
    }

    var body: some View {
        let state = model.state.value
        Group {
            if state.groups.isEmpty {
                Text(L10n.Lists.allTasksEmpty).foregroundStyle(.secondary).padding()
            } else {
                List {
                    ForEach(state.groups, id: \.self) { group in
                        Section(group.group.title) {
                            ForEach(group.rows, id: \.self) { row in
                                AllTaskItem(row: row, onCheck: { model.viewModel.onCheck(row: row) },
                                            onOpen: { onOpenList(ListSelection(folder: row.folder, id: row.listIdText())) })
                            }
                        }
                    }
                }
            }
        }
        .navigationTitle(L10n.Lists.allTasksTitle)
        .toolbar {
            // Low-energy days: only quick tasks, a setting of this Mac (ADR-0051).
            Toggle(isOn: Binding(get: { state.quickOnly }, set: model.viewModel.onQuickOnly(quick:))) {
                Label(L10n.Ui.quickOnly, systemImage: "hare")
            }
            .help(L10n.Ui.quickOnly)
            if state.canPlan {
                Button { model.viewModel.onPlanStart() } label: { Label(L10n.Ui.planTheDay, systemImage: "calendar.day.timeline.left") }
                    .help(L10n.Ui.planTheDay)
            }
        }
        .sheet(isPresented: Binding(get: { state.plan != nil }, set: { if !$0 { model.viewModel.onPlanClose() } })) {
            if let plan = state.plan, let today = state.today { PlanTheDaySheet(plan: plan, today: today, vm: model.viewModel) }
        }
        // A click on the daily summary opens the plan (ADR-0040 rule 5).
        .onChange(of: planRequested, initial: true) { _, requested in
            guard requested else { return }
            model.viewModel.onPlanStart()
            planRequested = false
        }
    }
}

/// "Plan the day" (ADR-0040 rule 5), as `PlanTheDayDialog` in Compose: one card at a time,
/// oldest first. Each button writes only its own action; "Later" leaves the task as it is.
private struct PlanTheDaySheet: View {
    let plan: PlanUi
    let today: Kotlinx_datetimeLocalDate
    let vm: AllTasksViewModel
    @State private var pickingDate = false

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(L10n.Ui.planTheDay).font(.title2.weight(.semibold))
            if let card = plan.card {
                let list = card.mark.map { L10n.Lists.listInFolder(card.listName, $0.name) } ?? card.listName
                Text([card.quantity, card.title].compactMap { $0 }.joined(separator: " ")).font(.title3)
                Text(card.due.map { L10n.Lists.allTasksListDue(list, Dates.medium($0)) } ?? list).foregroundStyle(.secondary)
                Text(countText(Int(plan.left), one: L10n.Ui.planLeftOne, other: L10n.Ui.planLeftOther)).font(.caption)
                HStack {
                    Button(L10n.Ui.planDone) { vm.onCheck(row: card) }.keyboardShortcut(.defaultAction)
                    // A one-time task has no "Skip" (ADR-0040 rule 6).
                    if card.repeating { Button(L10n.Ui.skipThisTime) { vm.onSkip(row: card) } }
                    Menu(L10n.Ui.postpone) {
                        Button(L10n.Ui.postponeTomorrow) { vm.onPostponeTo(row: card, date: today.plusDays(days: 1)) }
                        Button(L10n.Ui.postponeIn3Days) { vm.onPostponeTo(row: card, date: today.plusDays(days: 3)) }
                        Divider()
                        Button(L10n.Ui.postponePickDate) { pickingDate = true }
                    }
                    .fixedSize()
                    Button(L10n.Ui.planLater) { vm.onPlanLater(row: card) }
                }
                .sheet(isPresented: $pickingDate) {
                    PostponeDateSheet(today: today, onPick: {
                        vm.onPostponeTo(row: card, date: $0)
                        pickingDate = false
                    }, onCancel: { pickingDate = false })
                }
            } else {
                Text(L10n.Ui.planNothingLeft)
            }
            HStack {
                Spacer()
                Button(L10n.Ui.actionClose, action: vm.onPlanClose).keyboardShortcut(.cancelAction)
            }
        }
        .padding(20)
        .frame(minWidth: 420)
        // VoiceOver reads the new card when it changes.
        .accessibilityElement(children: .contain)
        .onChange(of: plan.card?.title) { _, title in
            if let title { AccessibilityNotification.Announcement(title).post() }
        }
    }
}

extension DueGroup {
    var title: String {
        switch self {
        case .overdue: L10n.Lists.groupOverdue
        case .today: L10n.Lists.groupToday
        case .next7Days: L10n.Lists.groupNext7Days
        case .later: L10n.Lists.groupLater
        default: L10n.Lists.groupNoDate
        }
    }
}

private struct AllTaskItem: View {
    let row: AllTaskRow
    let onCheck: () -> Void
    let onOpen: () -> Void

    var body: some View {
        let list = row.mark.map { L10n.Lists.listInFolder(row.listName, $0.name) } ?? row.listName
        HStack(alignment: .top, spacing: 8) {
            CompleteControl(repeating: row.repeating, label: L10n.Lists.allTasksMarkDone(row.title), onCheck: onCheck)
            Button(action: onOpen) {
                VStack(alignment: .leading, spacing: 2) {
                    Text([row.quantity, row.title].compactMap { $0 }.joined(separator: " "))
                    Text(row.due.map { L10n.Lists.allTasksListDue(list, Dates.medium($0)) } ?? list)
                        .font(.caption).foregroundStyle(.secondary)
                    let extra = [row.turn.map { L10n.Ui.turnOf($0.text) }, row.effort?.label].compactMap { $0 }
                    if !extra.isEmpty { Text(extra.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary) }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityHint(list)
            if let mark = row.mark {
                // The folder mark of the merged overview (ADR-0032).
                RoundedRectangle(cornerRadius: 2).fill(Palette.color(mark.look.colorName()) ?? .secondary)
                    .frame(width: 4, height: 24).accessibilityHidden(true)
            }
        }
    }
}

/// The check of a task. A repeating task is never "checked": a check-mark button records a
/// completion (ADR-0011), as in Compose. A one-time task has a check box.
struct CompleteControl: View {
    let repeating: Bool
    var done = false
    let label: String
    let onCheck: () -> Void

    var body: some View {
        if repeating {
            Button(action: onCheck) { Image(systemName: "checkmark") }
                .buttonStyle(.borderless)
                .accessibilityLabel(label)
                .help(label)
        } else {
            Toggle(isOn: Binding(get: { done }, set: { _ in onCheck() })) { EmptyView() }
                .toggleStyle(.checkbox)
                .accessibilityLabel(label)
        }
    }
}
