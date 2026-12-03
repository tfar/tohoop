import SwiftUI
import TohoopKit

/// "Skip this time" and "Postpone" of a repeating task (ADR-0040), as `PostponeMenu` in
/// Compose. For context menus and `Menu`s. `onSkip` is nil where skipping is not possible;
/// `onPick` opens the date sheet.
struct PostponeMenuItems: View {
    let today: Kotlinx_datetimeLocalDate
    var onSkip: (() -> Void)?
    let onPostpone: (Kotlinx_datetimeLocalDate) -> Void
    let onPick: () -> Void

    var body: some View {
        if let onSkip { Button(L10n.Ui.skipThisTime, action: onSkip) }
        Menu(L10n.Ui.postpone) {
            Button(L10n.Ui.postponeTomorrow) { onPostpone(today.plusDays(days: 1)) }
            Button(L10n.Ui.postponeIn3Days) { onPostpone(today.plusDays(days: 3)) }
            Divider()
            Button(L10n.Ui.postponePickDate, action: onPick)
        }
    }
}

/// A date picker for "Postpone": from today on, tomorrow chosen at first (ADR-0040).
struct PostponeDateSheet: View {
    let today: Kotlinx_datetimeLocalDate
    let onPick: (Kotlinx_datetimeLocalDate) -> Void
    let onCancel: () -> Void
    @State private var date: Date

    init(today: Kotlinx_datetimeLocalDate, onPick: @escaping (Kotlinx_datetimeLocalDate) -> Void, onCancel: @escaping () -> Void) {
        self.today = today
        self.onPick = onPick
        self.onCancel = onCancel
        _date = State(initialValue: Dates.date(today.plusDays(days: 1)))
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(L10n.Ui.postponeTitle).font(.headline)
            DatePicker(L10n.Ui.postponeTitle, selection: $date, in: Dates.date(today)..., displayedComponents: .date)
                .datePickerStyle(.graphical)
                .labelsHidden()
            HStack {
                Spacer()
                Button(L10n.Ui.actionCancel, action: onCancel).keyboardShortcut(.cancelAction)
                Button(L10n.Ui.postpone) { onPick(PostponeHelpersKt.localDateOf(epochSeconds: Int64(date.timeIntervalSince1970))) }
                    .keyboardShortcut(.defaultAction)
            }
        }
        .padding(20)
    }
}
