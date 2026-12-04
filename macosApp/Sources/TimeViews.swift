import SwiftUI
import TohoopKit

/// Tracked time in words: "45 min" or "1 h 5 min" (ADR-0053), as `durationText` in Compose.
enum Durations {
    static func text(minutes: Int64) -> String {
        if minutes < 1 { return L10n.Ui.timeUnderMinute }
        if minutes < 60 { return L10n.Ui.timeMinutes(Int(minutes)) }
        return L10n.Ui.timeHours(Int(minutes / 60), Int(minutes % 60))
    }

    /// A running timer as a clock: "12:34" or "1:02:03".
    static func clock(seconds: Int64) -> String {
        let s = max(seconds, 0)
        let h = s / 3600, m = (s % 3600) / 60, sec = s % 60
        return h > 0 ? String(format: "%lld:%02lld:%02lld", h, m, sec) : String(format: "%lld:%02lld", m, sec)
    }

    static func date(_ instant: KotlinInstant) -> Date {
        Date(timeIntervalSince1970: TimeInterval(TimeHelpersKt.instantSeconds(instant: instant)))
    }

    static func instant(_ date: Date) -> KotlinInstant {
        TimeHelpersKt.instantOf(seconds: Int64(date.timeIntervalSince1970))
    }
}

/// My running or paused timer below the window's content (ADR-0053 rule 1), as `TimerBar` in
/// Compose: the chore, its time, Pause or Resume, and Finish. After 4 hours: Fix time.
struct TimerBarView: View {
    @State private var model: ScreenModel<TimerViewModel, TimerBarState>
    @State private var fixing = false

    init(kit: TohoopKit, session: SessionStateConnected) {
        _model = State(initialValue: ScreenModel(kit.timer(session: session)))
    }

    var body: some View {
        if let timer = model.state.value.timer {
            VStack(alignment: .leading, spacing: 6) {
                if timer.stillRunning {
                    HStack {
                        Text(L10n.Ui.timerStillRunning)
                        Spacer()
                        Button(L10n.Ui.timerFix) { fixing = true }
                    }
                }
                HStack(spacing: 12) {
                    Image(systemName: "timer").accessibilityHidden(true)
                    VStack(alignment: .leading) {
                        Text(timer.title).font(.headline).lineLimit(1)
                        // The clock counts each second while running.
                        TimelineView(.periodic(from: .now, by: 1)) { context in
                            let time = Durations.clock(seconds: timer.elapsedSeconds(nowMillis: Int64(context.date.timeIntervalSince1970 * 1000)))
                            Text(timer.runningSince == nil ? "\(time) · \(L10n.Ui.timerPaused)" : time)
                                .monospacedDigit()
                        }
                    }
                    Spacer()
                    if timer.runningSince != nil {
                        Button { model.viewModel.onPause() } label: { Label(L10n.Ui.timerPause, systemImage: "pause.fill") }
                    } else {
                        Button { model.viewModel.onResume() } label: { Label(L10n.Ui.timerResume, systemImage: "play.fill") }
                    }
                    Button { model.viewModel.onFinish() } label: { Label(L10n.Ui.timerFinish, systemImage: "checkmark") }
                        .buttonStyle(.borderedProminent)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(.bar)
            .sheet(isPresented: $fixing) {
                StoppedAtSheet(since: timer.runningSince.map(Durations.date) ?? Date()) { date in
                    fixing = false
                    if let date { model.viewModel.onStoppedAt(at: Durations.instant(date)) }
                }
            }
        }
    }
}

/// "When did you stop?" with the system time picker (ADR-0053 rule 2).
private struct StoppedAtSheet: View {
    let since: Date
    let onDone: (Date?) -> Void
    @State private var time: Date

    init(since: Date, onDone: @escaping (Date?) -> Void) {
        self.since = since
        self.onDone = onDone
        _time = State(initialValue: since)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(L10n.Ui.timerStoppedAt).font(.headline).accessibilityAddTraits(.isHeader)
            DatePicker(L10n.Ui.timePickEnd, selection: $time, in: since...Date(), displayedComponents: .hourAndMinute)
            HStack {
                Spacer()
                Button(L10n.Ui.actionCancel) { onDone(nil) }.keyboardShortcut(.cancelAction)
                Button(L10n.Ui.timerSet) { onDone(time) }.keyboardShortcut(.defaultAction)
            }
        }
        .padding(20)
        .frame(minWidth: 320)
    }
}

/// Start on a timeable row; a running timer shows its icon instead (ADR-0053).
struct TimerRowButton: View {
    let row: TaskItem
    let onStart: () -> Void

    var body: some View {
        if row.timing {
            Image(systemName: "timer")
                .foregroundStyle(Color.accentColor)
                .accessibilityLabel(L10n.Ui.timerRunning)
        } else if row.timeable {
            Button(action: onStart) { Image(systemName: "play.fill") }
                .buttonStyle(.borderless)
                .help(L10n.Ui.timerStart(row.title))
                .accessibilityLabel(L10n.Ui.timerStart(row.title))
        }
    }
}

/// The timed stretches of a task in their own section (ADR-0053 rule 2), as `TimeGroup` in
/// Compose. Each row opens a sheet to change the day, start and end, or to delete the stretch.
struct TimeLogSection: View {
    let editor: TaskEditor
    let events: ListDetailViewModel.TimeEvents
    @State private var editing: TimeEntryUi?

    var body: some View {
        let log = editor.household.timeLog
        if !log.isEmpty {
            Section(L10n.Ui.timeLogTitle) {
                ForEach(log, id: \.self) { item in
                    Button { editing = item } label: { row(item) }
                        .buttonStyle(.plain)
                        .accessibilityHint(L10n.Ui.timeEditTitle)
                }
            }
            .sheet(item: Binding(get: { editing.map(Identified.init) }, set: { editing = $0?.value })) { item in
                TimeEntrySheet(entry: item.value.entry, onClose: { editing = nil }, onDelete: {
                    editing = nil
                    events.onDelete(id: editor.id, entry: item.value.entry)
                }) { start, end in
                    editing = nil
                    events.onFix(id: editor.id, entry: item.value.entry, start: start, end: end)
                }
            }
        }
    }

    /// Who, from and to, then the day and the length, as the Compose row.
    private func row(_ item: TimeEntryUi) -> some View {
        let start = Durations.date(item.entry.start)
        let from = start.formatted(date: .omitted, time: .shortened)
        let span = item.entry.end.map { L10n.Ui.timeSpan(from, Durations.date($0).formatted(date: .omitted, time: .shortened)) }
            ?? L10n.Ui.timeSince(from)
        let meta = L10n.Ui.timeMeta(item.person.text, start.formatted(date: .abbreviated, time: .omitted),
                                    Durations.text(minutes: TimeHelpersKt.timeEntryMinutes(entry: item.entry)))
        return HStack(spacing: 10) {
            Avatar(emoji: item.person.emoji, colorName: TimeHelpersKt.personColorName(person: item.person), size: 26)
            VStack(alignment: .leading, spacing: 2) {
                Text(span)
                Text(meta).font(.caption).foregroundStyle(.secondary)
            }
            Spacer()
        }
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

/// A Kotlin object as `Identifiable` for `.sheet(item:)`.
private struct Identified<T: Hashable>: Identifiable {
    let value: T
    var id: T { value }
}

/// Day, start and end of one stretch with the system pickers (ADR-0053 rule 2), as
/// `TimeEntryDialog` in Compose. An end before the start ends on the next day, as
/// `TimeEntryDraft` in the shared code.
private struct TimeEntrySheet: View {
    let entry: TimeEntry
    let onClose: () -> Void
    let onDelete: () -> Void
    let onSave: (KotlinInstant, KotlinInstant?) -> Void
    @State private var day: Date
    @State private var start: Date
    @State private var end: Date?

    init(entry: TimeEntry, onClose: @escaping () -> Void, onDelete: @escaping () -> Void,
         onSave: @escaping (KotlinInstant, KotlinInstant?) -> Void) {
        self.entry = entry
        self.onClose = onClose
        self.onDelete = onDelete
        self.onSave = onSave
        let first = Durations.date(entry.start)
        _day = State(initialValue: first)
        _start = State(initialValue: first)
        _end = State(initialValue: entry.end.map(Durations.date))
    }

    /// [time]'s hour and minute on [day].
    private func on(_ day: Date, _ time: Date) -> Date {
        let calendar = Calendar.current
        let parts = calendar.dateComponents([.hour, .minute], from: time)
        return calendar.date(bySettingHour: parts.hour ?? 0, minute: parts.minute ?? 0, second: 0, of: day) ?? day
    }

    private var startAt: Date { on(day, start) }

    private var endsNextDay: Bool { end.map { on(day, $0) < startAt } ?? false }

    private var endAt: Date? {
        end.map { time in
            let same = on(day, time)
            return same < startAt ? Calendar.current.date(byAdding: .day, value: 1, to: same) ?? same : same
        }
    }

    var body: some View {
        let past = (endAt ?? startAt) <= Date()
        let minutes = Int64(((endAt ?? Date()).timeIntervalSince(startAt)) / 60)
        VStack(alignment: .leading, spacing: 12) {
            Text(L10n.Ui.timeEditTitle).font(.headline).accessibilityAddTraits(.isHeader)
            DatePicker(L10n.Ui.timePickDay, selection: $day, in: ...Date(), displayedComponents: .date)
            DatePicker(L10n.Ui.timePickStart, selection: $start, displayedComponents: .hourAndMinute)
            if let current = end {
                DatePicker(L10n.Ui.timePickEnd, selection: Binding(get: { current }, set: { end = $0 }), displayedComponents: .hourAndMinute)
                if endsNextDay {
                    Text(L10n.Ui.timeEndNextDay(on(day, current).formatted(date: .omitted, time: .shortened)))
                        .font(.caption).foregroundStyle(.secondary)
                }
            }
            Text(L10n.Ui.timeLength(Durations.text(minutes: max(minutes, 0))))
            if !past { Text(L10n.Ui.timeEndInFuture).foregroundStyle(.red) }
            HStack {
                Button(L10n.Ui.timeDelete, role: .destructive, action: onDelete)
                Spacer()
                Button(L10n.Ui.actionCancel, action: onClose).keyboardShortcut(.cancelAction)
                Button(L10n.Ui.timeSave) { onSave(Durations.instant(startAt), endAt.map(Durations.instant)) }
                    .keyboardShortcut(.defaultAction)
                    .disabled(!past)
            }
        }
        .padding(20)
        .frame(minWidth: 360)
    }
}

/// Tracked time in the statistics (ADR-0053 rules 3 to 5), as `timeSection` in Compose.
struct TimeStatsSection: View {
    let time: TimeStatsUi
    let events: StatsViewModel.TimeEvents

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(L10n.Stats.statsTimeTitle).font(.title3.weight(.semibold)).padding(.top, 12).accessibilityAddTraits(.isHeader)
            if time.people.isEmpty {
                Text(L10n.Stats.statsTimeEmpty)
            } else {
                Text(L10n.Stats.statsTimePeople).font(.headline).accessibilityAddTraits(.isHeader)
                let max = time.people.map(\.minutes).max() ?? 1
                ForEach(time.people, id: \.self) { TimeRow(entry: $0, max: max, rank: nil) }
                Text(L10n.Stats.statsTimeTasks).font(.headline).accessibilityAddTraits(.isHeader)
                ForEach(time.tasks, id: \.self) { task in
                    HStack {
                        Text(task.title)
                        Spacer()
                        let total = Durations.text(minutes: task.minutes)
                        Text(task.averageMinutes.map { L10n.Stats.statsTimeAverage(total, Durations.text(minutes: $0.int64Value)) } ?? total)
                            .foregroundStyle(.secondary)
                    }
                }
            }
            Toggle(isOn: Binding(get: { time.compare }, set: events.onCompareTime(on:))) {
                VStack(alignment: .leading) {
                    Text(L10n.Stats.statsCompare)
                    Text(L10n.Stats.statsCompareText).font(.caption).foregroundStyle(.secondary)
                }
            }
            .toggleStyle(.switch)
            if time.compare {
                Text(L10n.Stats.statsHighscores).font(.headline).accessibilityAddTraits(.isHeader)
                Picker(L10n.Stats.statsHighscores, selection: Binding(get: { time.highscorePeriod }, set: events.onHighscorePeriod(selected:))) {
                    Text(L10n.Stats.periodDay).tag(TimePeriod.day)
                    Text(L10n.Stats.periodWeek).tag(TimePeriod.week)
                    Text(L10n.Stats.periodMonth).tag(TimePeriod.month)
                    Text(L10n.Stats.periodQuarter).tag(TimePeriod.quarter)
                }
                .pickerStyle(.segmented)
                .labelsHidden()
                .fixedSize()
                if time.highscores.isEmpty { Text(L10n.Stats.statsHighscoresEmpty) }
                let top = time.highscores.first?.minutes ?? 1
                ForEach(Array(time.highscores.enumerated()), id: \.element) { index, score in
                    TimeRow(entry: score, max: top, rank: index + 1)
                }
            }
        }
    }
}

/// A person with their time; the time is text, so the bar never carries meaning alone.
private struct TimeRow: View {
    let entry: PersonTime
    let max: Int64
    let rank: Int?

    var body: some View {
        let name = rank.map { L10n.Stats.statsRank($0, entry.person.text) } ?? entry.person.text
        let time = Durations.text(minutes: entry.minutes)
        HStack(spacing: 12) {
            Avatar(emoji: entry.person.emoji, colorName: TimeHelpersKt.personColorName(person: entry.person), size: 32)
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text(name)
                    Spacer()
                    Text(time).foregroundStyle(.secondary)
                }
                GeometryReader { geometry in
                    Capsule().fill(Color.accentColor)
                        .frame(width: geometry.size.width * CGFloat(Swift.max(0.02, Double(entry.minutes) / Double(Swift.max(max, 1)))))
                }
                .frame(height: 8)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(name): \(time)")
    }
}
