import SwiftUI
import TohoopKit

/// Statistics (G6), as `StatsScreen` in Compose: period, people, lists, the calendar heat map,
/// tasks and the shared folder facts (ADR-0034). Counts are occurrences (ADR-0011 rule 5).
struct StatsView: View {
    @State private var model: ScreenModel<StatsViewModel, StatsUiState>

    init(kit: TohoopKit, session: SessionStateConnected) {
        _model = State(initialValue: ScreenModel(kit.screens.stats(session: session)))
    }

    var body: some View {
        let state = model.state.value
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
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
                if let heatMap = state.heatMap {
                    SectionTitle(L10n.Stats.sectionCalendar)
                    HeatMapView(heatMap: heatMap)
                }
                if !state.tasks.isEmpty {
                    SectionTitle(L10n.Stats.sectionTasks)
                    ForEach(state.tasks, id: \.self) { TaskCountRow(row: $0) }
                }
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
                row(L10n.Stats.folderFactStorage, Self.size(known.stats.bytes))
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

    /// kB, MB or GB, base 1000, in the locale's number format (ADR-0034). Below 1 MB whole kB,
    /// rounded up, so a small file never shows as "0 kB".
    static func size(_ bytes: Int64) -> String {
        if bytes >= 1_000_000_000 {
            return L10n.Stats.sizeGb((Double(bytes) / 1e9).formatted(.number.precision(.fractionLength(1))))
        }
        if bytes >= 1_000_000 {
            return L10n.Stats.sizeMb((Double(bytes) / 1e6).formatted(.number.precision(.fractionLength(1))))
        }
        return L10n.Stats.sizeKb(((bytes + 999) / 1000).formatted())
    }
}
