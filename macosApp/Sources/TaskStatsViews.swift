import SwiftUI
import TohoopKit

/// The on-time streak of a chore on its row, from 3 on (ADR-0038 rule 2), as `StreakBadge` in
/// Compose. The flame and number are short; VoiceOver reads the full text.
struct StreakBadge: View {
    let streak: Int

    var body: some View {
        if streak >= Int(TaskHistory.shared.SHOWN_STREAK) {
            Text("🔥 \(streak)")
                .font(.caption)
                .foregroundStyle(.secondary)
                .accessibilityLabel(countText(streak, one: L10n.Ui.streakOne, other: L10n.Ui.streakOther))
        }
    }
}

/// Statistics of one repeating task (ADR-0038 rule 1), as `TaskStatsBlock` in Compose: in the
/// task editor and in Statistics → Per task.
struct TaskStatsBlock: View {
    let total: Int
    let currentStreak: Int
    let bestStreak: Int
    let recentOnTime: Int
    let recentDue: Int
    let averageDays: Double?
    let plannedDays: Double
    let people: [(PersonLabel, Int)]
    let days: [HeatMapDay]

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(countText(total, one: L10n.Ui.taskStatsTotalOne, other: L10n.Ui.taskStatsTotalOther))
            if currentStreak > 0 { Text(countText(currentStreak, one: L10n.Ui.streakOne, other: L10n.Ui.streakOther)) }
            if bestStreak > currentStreak { Text(L10n.Ui.taskStatsBest(bestStreak)) }
            if recentDue > 0 { Text(L10n.Ui.taskStatsOnTime(recentOnTime, recentDue)) }
            if let average = averageDays { Text(L10n.Ui.taskStatsAverage(Self.days(average), Self.days(plannedDays))) }
            ActivityGrid(days: days)
            if !people.isEmpty {
                Text(L10n.Ui.taskStatsPeople).font(.headline).padding(.top, 4)
                ForEach(people.indices, id: \.self) { index in
                    let (person, count) = people[index]
                    HStack {
                        PersonInline(person: person)
                        Text(countText(count, one: L10n.Ui.taskStatsTimesOne, other: L10n.Ui.taskStatsTimesOther))
                    }
                }
            }
        }
    }

    /// "7" for whole days, else one decimal in the user's locale, as in Compose.
    static func days(_ value: Double) -> String {
        value.rounded() == value ? String(Int(value)) : value.formatted(.number.precision(.fractionLength(1)))
    }
}

/// A small 13-week grid of one task. Decorative: the texts above carry the numbers.
struct ActivityGrid: View {
    let days: [HeatMapDay]

    var body: some View {
        let weeks = stride(from: 0, to: days.count, by: 7).map { Array(days[$0..<min($0 + 7, days.count)]) }
        HStack(spacing: 2) {
            ForEach(weeks.indices, id: \.self) { index in
                VStack(spacing: 2) {
                    ForEach(weeks[index].indices, id: \.self) { row in
                        RoundedRectangle(cornerRadius: 2)
                            .fill(weeks[index][row].count > 0 ? Color.accentColor : Color.secondary.opacity(0.15))
                            .frame(width: 8, height: 8)
                    }
                }
            }
        }
        .accessibilityHidden(true)
    }
}

extension Award {
    /// The name of an award in the current language (ADR-0038 rule 3).
    var label: String {
        switch self {
        case .firstTogether: L10n.Ui.awardFirstTogether
        case .completions100: L10n.Ui.awardCompletions100
        case .completions500: L10n.Ui.awardCompletions500
        case .completions1000: L10n.Ui.awardCompletions1000
        case .perfectWeek: L10n.Ui.awardPerfectWeek
        case .streak10: L10n.Ui.awardStreak10
        case .streak25: L10n.Ui.awardStreak25
        case .firstCompletion: L10n.Ui.awardFirstCompletion
        case .own50: L10n.Ui.awardOwn50
        case .own250: L10n.Ui.awardOwn250
        case .own1000: L10n.Ui.awardOwn1000
        case .earlyBird: L10n.Ui.awardEarlyBird
        case .sevenDays: L10n.Ui.awardSevenDays
        case .hours10: L10n.Ui.awardHours10
        case .hours50: L10n.Ui.awardHours50
        case .hours100: L10n.Ui.awardHours100
        case .firstTimed: L10n.Ui.awardFirstTimed
        case .ownHours10: L10n.Ui.awardOwnHours10
        case .topWeek: L10n.Ui.awardTopWeek
        case .topMonth: L10n.Ui.awardTopMonth
        default: name
        }
    }
}
