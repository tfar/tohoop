import SwiftUI
import TohoopKit

/// Statistics (G6), as `StatsScreen` in Compose: period, people, lists, tasks, the calendar heat
/// map and the shared folder facts (ADR-0034). Counts are occurrences (ADR-0011 rule 5).
struct StatsView: View {
    @State private var model: ScreenModel<StatsViewModel, StatsUiState>

    init(kit: TohoopKit, session: SessionStateConnected) {
        _model = State(initialValue: ScreenModel(kit.screens.stats(session: session)))
    }

    var body: some View {
        let state = model.state.value
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                // A row at the top, as in Compose: the banner pushes the content down and covers nothing.
                if let award = state.newAward { NewAwardBanner(award: award) { model.viewModel.onCelebrated(award: award) } }
                // The period counts people, lists and tasks, so they follow it at once. The heat map
                // always covers the last 13 weeks and comes after them, under its own heading.
                Picker(L10n.Stats.statsTitle, selection: Binding(get: { state.period }, set: model.viewModel.onPeriod(selected:))) {
                    Text(L10n.Stats.periodWeek).tag(StatsPeriod.week)
                    Text(L10n.Stats.periodMonth).tag(StatsPeriod.month)
                    Text(L10n.Stats.periodYear).tag(StatsPeriod.year)
                }
                .pickerStyle(.segmented)
                .labelsHidden()
                .fixedSize()
                if state.people.isEmpty {
                    Text(L10n.Stats.statsEmpty)
                } else {
                    SectionTitle(L10n.Stats.sectionPeople)
                    ForEach(state.people, id: \.self) { BarRowView(bar: $0, max: Int(state.people.first?.count ?? 0)) }
                    SectionTitle(L10n.Stats.sectionLists)
                    ForEach(state.lists, id: \.self) { BarRowView(bar: $0, max: Int(state.lists.first?.count ?? 0)) }
                }
                if !state.tasks.isEmpty {
                    SectionTitle(L10n.Stats.sectionTasks)
                    ForEach(state.tasks, id: \.self) { row in
                        Button { model.viewModel.onOpenTask(id: row.id) } label: { TaskCountRow(row: row) }
                            .buttonStyle(.plain)
                    }
                }
                if let heatMap = state.heatMap {
                    SectionTitle(L10n.Stats.sectionCalendar)
                    HeatMapView(heatMap: heatMap)
                }
                TimeStatsSection(time: state.time, events: model.viewModel.time)
                AwardsSection(title: L10n.Ui.awardsTitle, hint: nil, awards: state.awards)
                AwardsSection(title: L10n.Ui.myAwardsTitle, hint: L10n.Ui.myAwardsHint, awards: state.myAwards)
                if let facts = state.facts {
                    SectionTitle(L10n.Stats.sectionFolder)
                    FolderFactsView(facts: facts, files: state.files)
                }
            }
            .padding()
            .frame(maxWidth: 720, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .navigationTitle(L10n.Stats.statsTitle)
        .sheet(isPresented: Binding(get: { state.task != nil }, set: { if !$0 { model.viewModel.onCloseTask() } })) {
            if let detail = state.task { TaskDetailSheet(detail: detail, onClose: model.viewModel.onCloseTask) }
        }
    }
}

/// "Awards" for everyone and "My awards" only for me (ADR-0038 rule 3).
private struct AwardsSection: View {
    let title: String
    let hint: String?
    let awards: [EarnedAward]

    var body: some View {
        SectionTitle(title)
        if let hint { Text(hint).font(.caption).foregroundStyle(.secondary) }
        if awards.isEmpty { Text(L10n.Ui.awardsNone) }
        ForEach(awards, id: \.self) { earned in
            HStack(spacing: 12) {
                Text("🏅").accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(earned.award.label)
                    Text(Dates.medium(earned.on)).font(.caption).foregroundStyle(.secondary)
                }
            }
            .frame(minHeight: 40)
            .accessibilityElement(children: .combine)
        }
    }
}

/// A new award: its name once, announced to VoiceOver (ADR-0023). It leaves after a short
/// time; with Reduce Motion it does not animate.
private struct NewAwardBanner: View {
    let award: Award
    let onDone: () -> Void
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let text = L10n.Ui.awardNew(award.label)
        Text(text)
            .font(.headline)
            .padding(.horizontal, 16).padding(.vertical, 10)
            .background(.regularMaterial, in: Capsule())
            .transition(reduceMotion ? .identity : .scale.combined(with: .opacity))
            .task(id: award) {
                AccessibilityNotification.Announcement(text).post()
                try? await _Concurrency.Task.sleep(for: .seconds(3))
                onDone()
            }
    }
}

/// One repeating task's statistics, from "Per task" (ADR-0038 rule 1).
private struct TaskDetailSheet: View {
    let detail: TaskDetail
    let onClose: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(detail.title).font(.title2.weight(.semibold))
            ScrollView {
                let stats = detail.stats
                TaskStatsBlock(total: Int(stats.total), currentStreak: Int(stats.streak.current), bestStreak: Int(stats.streak.best),
                               recentOnTime: Int(stats.recentOnTime), recentDue: Int(stats.recentDue),
                               averageDays: stats.averageDays?.doubleValue, plannedDays: stats.plannedDays,
                               people: detail.people.map { ($0.person, Int($0.count)) }, days: stats.heatMap)
                    .frame(maxWidth: .infinity, alignment: .leading)
                // Tracked time of the chore (ADR-0053 rule 3).
                if detail.timeMinutes > 0 || detail.averageMinutes != nil {
                    let time = Durations.text(minutes: detail.timeMinutes)
                    Text(detail.averageMinutes.map { L10n.Stats.statsTaskTimeAverage(time, Durations.text(minutes: $0.int64Value)) }
                        ?? L10n.Stats.statsTaskTime(time))
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            HStack {
                Spacer()
                Button(L10n.Ui.actionClose, action: onClose).keyboardShortcut(.defaultAction)
            }
        }
        .padding(20)
        .frame(minWidth: 380, minHeight: 360)
    }
}

private struct SectionTitle: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View {
        Text(text).font(.title3.weight(.semibold)).padding(.top, 12).accessibilityAddTraits(.isHeader)
    }
}

/// A bar with name and count. The count is text, so color never carries meaning alone.
private struct BarRowView: View {
    let bar: Bar
    let max: Int

    private var name: String {
        if let person = bar.person { return bar.name == nil && person.emoji == nil ? L10n.Stats.personUnknown : person.text }
        return bar.name ?? ""
    }

    var body: some View {
        let times = countText(Int(bar.count), one: L10n.Stats.timesOne, other: L10n.Stats.timesOther)
        HStack(spacing: 12) {
            if let person = bar.person {
                Avatar(emoji: person.emoji, colorName: bar.colorName(), size: 32)
            } else {
                ListMark(name: name, emoji: bar.emoji, colorName: bar.colorName())
            }
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    // A person with an avatar shows the nickname only in the label, as in Compose.
                    if bar.person?.emoji == nil { Text(name) }
                    Spacer()
                    Text(times)
                }
                GeometryReader { geometry in
                    let fraction = max > 0 ? Swift.max(Double(bar.count) / Double(max), 0.02) : 0.02
                    RoundedRectangle(cornerRadius: 4)
                        .fill(Palette.color(bar.colorName()) ?? .accentColor)
                        .frame(width: geometry.size.width * fraction, height: 8)
                }
                .frame(height: 8)
            }
        }
        .frame(minHeight: 40)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(L10n.Stats.barDescription(name, times))
    }
}

private struct TaskCountRow: View {
    let row: TaskRow

    var body: some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(row.title)
                let lastDone = row.lastDone.map { L10n.Stats.taskLastDone(Dates.medium($0)) }
                let details = [row.listName.isEmpty ? nil : row.listName, lastDone].compactMap { $0 }
                if !details.isEmpty { Text(details.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary) }
                if !row.people.isEmpty {
                    HStack(spacing: 6) { ForEach(row.people, id: \.self) { Text($0.emoji ?? "👤") } }
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel(L10n.Stats.taskPeople(row.people.map(\.text).joined(separator: ", ")))
                }
            }
            Spacer()
            Text(countText(Int(row.count), one: L10n.Stats.timesOne, other: L10n.Stats.timesOther)).font(.headline)
        }
        .frame(minHeight: 40)
    }
}

enum Dates {
    static func date(_ day: Kotlinx_datetimeLocalDate) -> Date {
        Date(timeIntervalSince1970: TimeInterval(day.epochSeconds()))
    }

    /// "Nov 27, 2026" in the user's locale, as `formatMedium` in Compose.
    static func medium(_ day: Kotlinx_datetimeLocalDate) -> String {
        date(day).formatted(date: .abbreviated, time: .omitted)
    }
}

/// Days as a grid: one column per week, one row per weekday, the newest week on the right.
/// The text summary carries the numbers, so color is never the only carrier.
private struct HeatMapView: View {
    let heatMap: HeatMapUi

    var body: some View {
        let weeks = heatMap.weeks()
        let max = Int(heatMap.maxCount())
        let summary = L10n.Stats.heatSummary(Int(heatMap.total), Int(heatMap.activeDays), Int(heatMap.daysSoFar()))
        let busiest = heatMap.busiest.map { L10n.Stats.heatBusiest(Dates.medium($0.date), Int($0.count)) }
        VStack(alignment: .leading, spacing: 8) {
            Grid(horizontalSpacing: 3, verticalSpacing: 3) {
                GridRow {
                    Text("")
                    ForEach(weeks.indices, id: \.self) { index in
                        Text(monthLabel(weeks, index)).font(.caption2).fixedSize()
                    }
                }
                ForEach(0..<7, id: \.self) { row in
                    GridRow {
                        // Every second weekday label keeps the column readable.
                        Text(row % 2 == 0 ? Dates.date(weeks[0][row].date).formatted(.dateTime.weekday(.abbreviated)) : "")
                            .font(.caption2)
                        ForEach(weeks.indices, id: \.self) { index in cell(weeks[index][row], max: max) }
                    }
                }
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel([summary, busiest].compactMap { $0 }.joined(separator: " "))
            Text(summary)
            if let busiest { Text(busiest) }
            HStack(spacing: 4) {
                Text(L10n.Stats.heatLess).font(.caption2)
                ForEach(0...4, id: \.self) { level in RoundedRectangle(cornerRadius: 3).fill(Self.color(level)).frame(width: 12, height: 12) }
                Text(L10n.Stats.heatMore).font(.caption2)
            }
            .accessibilityHidden(true)
        }
    }

    @ViewBuilder
    private func cell(_ day: HeatMapDay, max: Int) -> some View {
        let shape = RoundedRectangle(cornerRadius: 3)
        let isFuture = day.date.compareTo(other: heatMap.today) > 0
        if isFuture {
            Color.clear.frame(width: 18, height: 18)
        } else {
            shape.fill(Self.color(Self.level(Int(day.count), max)))
                .overlay(shape.stroke(Color.primary, lineWidth: day.date == heatMap.today ? 1 : 0))
                .frame(width: 18, height: 18)
        }
    }

    /// A month name above the first week of each month; the first column only if its month
    /// also fills the next week, so labels never overlap.
    private func monthLabel(_ weeks: [[HeatMapDay]], _ index: Int) -> String {
        let month = weeks[index][0].date.month
        let starts = index == 0 ? (weeks.count > 1 && weeks[1][0].date.month == month) : weeks[index - 1][0].date.month != month
        return starts ? Dates.date(weeks[index][0].date).formatted(.dateTime.month(.abbreviated)) : ""
    }

    /// 0 for no occurrence, else 1 to 4, relative to the busiest day (as `level` in Compose).
    static func level(_ count: Int, _ max: Int) -> Int {
        guard count > 0, max > 0 else { return 0 }
        return Swift.min(Swift.max((count * 4 + max - 1) / max, 1), 4)
    }

    static func color(_ level: Int) -> Color {
        level == 0 ? Color.secondary.opacity(0.15) : Color.accentColor.opacity(Double(level) / 4)
    }
}

/// The "Shared folder" section (ADR-0034): one label and value per row.
private struct FolderFactsView: View {
    let facts: FolderFacts
    let files: ServerFiles

    var body: some View {
        VStack(spacing: 6) {
            fact(L10n.Stats.folderFactLists, facts.lists)
            fact(L10n.Stats.folderFactTasks, facts.tasks)
            fact(L10n.Stats.folderFactOpen, facts.open)
            fact(L10n.Stats.folderFactDone, facts.done)
            fact(L10n.Stats.folderFactPeople, facts.people)
            fact(L10n.Stats.folderFactDevices, facts.devices)
            switch files {
            case let known as ServerFilesKnown:
                fact(L10n.Stats.folderFactFiles, Int32(known.stats.files))
                row(L10n.Stats.folderFactStorage, ByteSize.text(known.stats.bytes))
            case is ServerFilesUnknown:
                row(L10n.Stats.folderFactFiles, L10n.Stats.folderFilesUnknown)
                row(L10n.Stats.folderFactStorage, L10n.Stats.folderFilesUnknown)
            default:
                row(L10n.Stats.folderFactFiles, L10n.Stats.folderFilesLoading)
            }
        }
    }

    private func fact(_ label: String, _ value: Int32) -> some View {
        row(label, Int(value).formatted())
    }

    private func row(_ label: String, _ value: String) -> some View {
        HStack {
            Text(label)
            Spacer()
            Text(value)
        }
        .accessibilityElement(children: .combine)
    }
}
