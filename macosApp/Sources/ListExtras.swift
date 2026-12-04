import SwiftUI
import TohoopKit
import UserNotifications

/// The daily summary settings of one list (ADR-0013), as `NotificationDialogView` in Compose.
/// Turning a setting on asks for the notification permission in context.
struct NotificationsView: View {
    let dialog: NotificationDialog
    let events: ListDetailViewModel.NotificationEvents
    @State private var granted = true

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(L10n.Tasks.notifyTitle).font(.headline).accessibilityAddTraits(.isHeader)
            Text(L10n.Tasks.notifyRationale).foregroundStyle(.secondary)
            Toggle(L10n.Tasks.notifyShared, isOn: Binding(get: { dialog.listNotify }, set: { on in
                if on { askThen { events.onSetShared(notify: true) } } else { events.onSetShared(notify: false) }
            }))
            .toggleStyle(.switch)
            Picker(L10n.Tasks.notifyMine, selection: Binding(get: { Override(dialog.myOverride?.boolValue) }, set: { choice in
                if choice == .on { askThen { events.onSetMine(notify: KotlinBoolean(bool: true)) } }
                else { events.onSetMine(notify: choice.value.map { KotlinBoolean(bool: $0) }) }
            })) {
                Text(L10n.Tasks.notifyFollow).tag(Override.follow)
                Text(L10n.Tasks.notifyOn).tag(Override.on)
                Text(L10n.Tasks.notifyOff).tag(Override.off)
            }
            .pickerStyle(.segmented)
            // The system time picker; hours and minutes as the user's locale shows them.
            DatePicker(L10n.Tasks.notifyTime, selection: Binding(
                get: {
                    Calendar.current.date(bySettingHour: Int(dialog.summaryTime.hour), minute: Int(dialog.summaryTime.minute),
                                          second: 0, of: Date()) ?? Date()
                },
                set: { date in
                    let parts = Calendar.current.dateComponents([.hour, .minute], from: date)
                    events.onSetTime(time: HouseholdHelpersKt.timeOf(hour: Int32(parts.hour ?? 8), minute: Int32(parts.minute ?? 0)))
                }), displayedComponents: .hourAndMinute)
                .fixedSize()
            if !granted { Text(L10n.Tasks.notifyBlocked).foregroundStyle(.red) }
            HStack {
                Spacer()
                Button(L10n.Tasks.actionClose, action: events.onClose).keyboardShortcut(.defaultAction)
            }
        }
        .padding()
        .frame(minWidth: 420)
        .task { granted = await Self.isAllowed() }
    }

    private enum Override: Hashable {
        case follow, on, off
        init(_ value: Bool?) { self = value == nil ? .follow : value! ? .on : .off }
        var value: Bool? { self == .follow ? nil : self == .on }
    }

    private func askThen(_ action: @escaping () -> Void) {
        _Concurrency.Task {
            granted = (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .badge])) ?? false
            action()
        }
    }

    private static func isAllowed() async -> Bool {
        let settings = await UNUserNotificationCenter.current().notificationSettings()
        return settings.authorizationStatus != .denied
    }
}

/// What quick add found in the typed title (ADR-0030). Each chip keeps its part as plain text
/// when clicked, so nothing changes without being seen.
struct QuickAddHints: View {
    let result: QuickAddResult
    let events: ListDetailViewModel.TaskEvents

    var body: some View {
        HStack {
            ForEach(QuickAddPart.entries, id: \.self) { part in
                if let text = result.found[part] {
                    Button { events.onKeepAsText(part: part) } label: {
                        Label(part.label(text), systemImage: "xmark")
                            .labelStyle(TrailingIcon())
                    }
                    .buttonStyle(.bordered)
                    .accessibilityLabel(L10n.Tasks.quickKeepText(text))
                }
            }
            Spacer()
        }
    }
}

private struct TrailingIcon: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 4) { configuration.title; configuration.icon.font(.caption) }
    }
}

extension QuickAddPart {
    func label(_ text: String) -> String {
        switch self {
        case .quantity: L10n.Tasks.quickQuantity(text)
        case .tags: L10n.Tasks.quickTags(text)
        case .due: L10n.Tasks.quickDue(text)
        default: L10n.Tasks.quickRepeat(text)
        }
    }
}

/// Earlier titles that match the typed text, from lists of the same kind. Click adds one.
struct Suggestions: View {
    let titles: [String]
    let events: ListDetailViewModel.TaskEvents

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack {
                ForEach(titles, id: \.self) { title in
                    Button(title) { events.onSuggestion(title: title) }.buttonStyle(.bordered)
                }
            }
        }
    }
}
