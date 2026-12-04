import AppKit
import CryptoKit
import Foundation
import ImageIO
import TohoopKit
import UniformTypeIdentifiers
import UserNotifications

/// What the shared code needs from macOS (ADR-0033): the parts that only Swift or AppKit can do.
final class MacPlatform: NSObject, ApplePlatform {
    let appVersion: String
    let dataDirectory: String?
    let testCredentials: Bool

    init(dataDirectory: String?, testCredentials: Bool = false) {
        appVersion = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0.0.0"
        self.dataDirectory = dataDirectory
        self.testCredentials = testCredentials
    }

    var updateCrypto: UpdateCrypto { CryptoKitUpdateCrypto() }
    var urlOpener: UrlOpener { WorkspaceUrlOpener() }
    var summaryNotifier: SummaryNotifier { DockSummaryNotifier() }
    var reminderNotifier: ReminderNotifier { MacReminderNotifier() }
    var imageShrinker: ImageShrinker { ImageIOShrinker() }
    var updateInstaller: UpdateInstaller { OpenFileUpdateInstaller() }
}

/// Ed25519 and SHA-256 with CryptoKit, for the update check (ADR-0014).
final class CryptoKitUpdateCrypto: NSObject, UpdateCrypto {
    func verifyEd25519(publicKey: KotlinByteArray, data: KotlinByteArray, signature: KotlinByteArray) -> Bool {
        guard let key = try? Curve25519.Signing.PublicKey(rawRepresentation: publicKey.data) else { return false }
        return key.isValidSignature(signature.data, for: data.data)
    }

    func sha256() -> Sha256 { IncrementalSha256() }
}

final class IncrementalSha256: NSObject, Sha256 {
    private var hasher = SHA256()

    func update(bytes: KotlinByteArray, length: Int32) {
        hasher.update(data: bytes.data.prefix(Int(length)))
    }

    func hex() -> String {
        hasher.finalize().map { String(format: "%02x", $0) }.joined()
    }
}

final class WorkspaceUrlOpener: NSObject, UrlOpener {
    func open(url: String) {
        guard let target = URL(string: url) else { return }
        DispatchQueue.main.async { NSWorkspace.shared.open(target) }
    }
}

/// The daily summary as a notification and the dock badge (ADR-0013, ADR-0025), as the JVM
/// app's tray notifier. macOS shows it only if the user allowed notifications for Tohoop.
final class DockSummaryNotifier: NSObject, SummaryNotifier {
    static let id = "daily-summary"

    func show(summary: DueSummary, completionHandler: @escaping (Error?) -> Void) {
        let content = UNMutableNotificationContent()
        let count = summary.tasks.count
        if count == 0 {
            content.title = L10n.App.summaryBehindTitle
            content.body = L10n.App.summaryBehindText
        } else {
            content.title = countText(count, one: L10n.App.summaryTitleOne, other: L10n.App.summaryTitleOther)
            // ADR-0053 rule 5: the "behind" line joins the due tasks.
            content.body = summary.taskNames() + (summary.behind ? "\n" + L10n.App.summaryBehindTitle : "")
        }
        let request = UNNotificationRequest(identifier: Self.id, content: content, trigger: nil)
        UNUserNotificationCenter.current().add(request) { completionHandler($0) }
    }

    /// A summary dismissed on another device closes here too.
    func cancel(completionHandler: @escaping (Error?) -> Void) {
        UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: [Self.id])
        completionHandler(nil)
    }

    func badge(count: Int32, completionHandler: @escaping (Error?) -> Void) {
        // The caller does not wait for the dock: complete now, draw on the main thread.
        let label = count > 0 ? String(count) : nil
        DispatchQueue.main.async {
            NSApp.dockTile.badgeLabel = label
            DueCount.model?.dueCount = Int(count)
        }
        completionHandler(nil)
    }
}

/// Personal reminders with Done and Snooze (ADR-0044). macOS shows them only if the user allowed
/// notifications for Tohoop; the app delegate handles the actions.
final class MacReminderNotifier: NSObject, ReminderNotifier {
    static let category = "reminder"
    static let done = "reminder-done"
    static let snooze = "reminder-snooze"

    func show(reminder: DueReminder, completionHandler: @escaping (KotlinBoolean?, Error?) -> Void) {
        let content = UNMutableNotificationContent()
        content.title = reminder.title
        content.body = reminder.listName
        content.sound = .default
        content.categoryIdentifier = Self.category
        content.userInfo = ["key": reminder.key, "folder": reminder.folder, "task": HouseholdHelpersKt.reminderTask(reminder: reminder)]
        let request = UNNotificationRequest(identifier: reminder.key, content: content, trigger: nil)
        // Not allowed: report "not shown", so the reminder comes again once allowed.
        UNUserNotificationCenter.current().getNotificationSettings { settings in
            guard settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional else {
                completionHandler(KotlinBoolean(bool: false), nil)
                return
            }
            UNUserNotificationCenter.current().add(request) { error in completionHandler(KotlinBoolean(bool: error == nil), nil) }
        }
    }

    /// The Done and Snooze buttons; register once at launch.
    static func registerCategory() {
        let category = UNNotificationCategory(
            identifier: category,
            actions: [UNNotificationAction(identifier: done, title: L10n.Ui.planDone),
                      UNNotificationAction(identifier: snooze, title: L10n.Ui.reminderSnooze)],
            intentIdentifiers: [])
        UNUserNotificationCenter.current().setNotificationCategories([category])
    }
}

/// Scales pictures for attachments (ADR-0029): longest side at most `maxSide`, JPEG at `quality` percent.
final class ImageIOShrinker: NSObject, ImageShrinker {
    func shrink(bytes: KotlinByteArray, maxSide: Int32, quality: Int32) -> KotlinByteArray? {
        guard let source = CGImageSourceCreateWithData(bytes.data as CFData, nil) else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: Int(maxSide),
        ]
        guard let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else { return nil }
        let output = NSMutableData()
        guard let destination = CGImageDestinationCreateWithData(output, UTType.jpeg.identifier as CFString, 1, nil) else {
            return nil
        }
        let jpeg: [CFString: Any] = [kCGImageDestinationLossyCompressionQuality: Double(quality) / 100]
        CGImageDestinationAddImage(destination, image, jpeg as CFDictionary)
        guard CGImageDestinationFinalize(destination) else { return nil }
        return KotlinByteArray.from(output as Data)
    }
}

/// Opens a verified download, as the JVM desktop app does (ADR-0014).
final class OpenFileUpdateInstaller: NSObject, UpdateInstaller {
    func install(path: String, completionHandler: @escaping (Error?) -> Void) {
        let file = URL(fileURLWithPath: path)
        DispatchQueue.main.async { NSWorkspace.shared.open(file) }
        completionHandler(nil)
    }
}

extension KotlinByteArray {
    /// The bytes as `Data`.
    var data: Data {
        var bytes = [UInt8](repeating: 0, count: Int(size))
        for i in 0..<Int(size) { bytes[i] = UInt8(bitPattern: get(index: Int32(i))) }
        return Data(bytes)
    }

    static func from(_ data: Data) -> KotlinByteArray {
        let array = KotlinByteArray(size: Int32(data.count))
        for (i, byte) in data.enumerated() { array.set(index: Int32(i), value: Int8(bitPattern: byte)) }
        return array
    }
}
