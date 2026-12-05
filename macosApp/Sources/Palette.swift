import AppKit
import SwiftUI
import TohoopKit

/// Display helpers shared by the views: colors, counts and labels.
enum Palette {
    /// The color names of `ColorToken` (core/ui list colors), in picker order.
    static let names = ["teal", "blue", "green", "yellow", "orange", "red", "pink", "purple", "grey"]

    /// The system color for a token name. System colors adapt to light, dark and high contrast.
    static func color(_ name: String?) -> Color? {
        switch name {
        case "teal": .teal
        case "blue": .blue
        case "green": .green
        case "yellow": .yellow
        case "orange": .orange
        case "red": .red
        case "pink": .pink
        case "purple": .purple
        case "grey": .gray
        default: nil
        }
    }

    /// The AppKit color for a token name, for drawing outside SwiftUI (the QR code).
    static func nsColor(_ name: String?) -> NSColor? {
        color(name).map { NSColor($0) }
    }

    /// The localized name of a color, for VoiceOver and the picker.
    static func colorLabel(_ name: String?) -> String {
        switch name {
        case "teal": L10n.Ui.colorTeal
        case "blue": L10n.Ui.colorBlue
        case "green": L10n.Ui.colorGreen
        case "yellow": L10n.Ui.colorYellow
        case "orange": L10n.Ui.colorOrange
        case "red": L10n.Ui.colorRed
        case "pink": L10n.Ui.colorPink
        case "purple": L10n.Ui.colorPurple
        case "grey": L10n.Ui.colorGrey
        default: L10n.Ui.colorNone
        }
    }
}

/// `countText` of core/ui: English, German and Low German use "one" for exactly 1 (AGENTS.md §8.1).
func countText(_ count: Int, one: (Int) -> String, other: (Int) -> String) -> String {
    count == 1 ? one(count) : other(count)
}

extension ListKind {
    var label: String {
        switch self {
        case .shopping: L10n.Lists.kindShopping
        case .household: L10n.Lists.kindHousehold
        default: L10n.Lists.kindPlain
        }
    }
}

extension SyncStatus {
    /// The subtitle of the lists. Empty when the status bar already says it: "Not synced yet", or
    /// when the last sync was (ADR-0050), as in Compose.
    var subtitle: String {
        switch self {
        case .upToDate, .never: ""
        default: label
        }
    }

    var label: String {
        switch self {
        case .running: L10n.Lists.syncRunning
        case .upToDate: L10n.Lists.syncUpToDate
        case .failed: L10n.Lists.syncFailed
        case .powerSave: L10n.Lists.syncPowerSave
        case .onBattery: L10n.Lists.syncOnBattery
        case .manualOnly: L10n.Lists.syncManualOnly
        default: L10n.Lists.syncNever
        }
    }
}

/// The round mark of a list: its emoji, or its first letter on its color.
struct ListMark: View {
    let name: String
    let emoji: String?
    let colorName: String?

    var body: some View {
        ZStack {
            Circle().fill(Palette.color(colorName)?.opacity(0.25) ?? Color.secondary.opacity(0.15))
            Text(emoji ?? String(name.prefix(1)).uppercased()).font(emoji == nil ? .headline : .title3)
        }
        .frame(width: 28, height: 28)
        .accessibilityHidden(true)
    }
}

/// A file or storage size, as `sizeText` in Compose: kB, MB or GB, base 1000, in the locale's
/// number format (ADR-0034). Below 1 MB whole kB, rounded up, so a small file never shows as "0 kB".
enum ByteSize {
    static func text(_ bytes: Int64) -> String {
        if bytes >= 1_000_000_000 {
            return L10n.Ui.sizeGb((Double(bytes) / 1e9).formatted(.number.precision(.fractionLength(1))))
        }
        if bytes >= 1_000_000 {
            return L10n.Ui.sizeMb((Double(bytes) / 1e6).formatted(.number.precision(.fractionLength(1))))
        }
        return L10n.Ui.sizeKb(((bytes + 999) / 1000).formatted())
    }
}
