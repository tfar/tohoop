import Foundation
import Observation
import TohoopKit

/// Owns TohoopKit for the app's lifetime and publishes the session state.
@MainActor
@Observable
final class AppModel {
    let kit: TohoopKit
    let session: Observed<SessionState>
    let keepRunning: Observed<KotlinBooleanBox>
    /// A menu command for the main window: New list or a place (ADR-0025).
    var command: AppCommand?
    /// The badge count: household tasks due today or overdue (ADR-0025).
    var dueCount = 0
    /// A click on the daily summary asks All tasks to open "Plan the day" (ADR-0040 rule 5).
    var planRequested = false

    init(environment: [String: String] = ProcessInfo.processInfo.environment) {
        // TOHOOP_DATA_DIR keeps development runs away from the real data folder.
        let dataDirectory = environment["TOHOOP_DATA_DIR"]
        let platform = MacPlatform(dataDirectory: dataDirectory, testCredentials: Self.testCredentials(environment, dataDirectory))
        kit = TohoopKit(platform: platform)
        session = Observed(kit.sessionState)
        keepRunning = Observed(kit.keepRunning)
        DueCount.model = self
        kit.start()
    }

    /// A credentials file in place of the keychain, so a rebuilt debug app does not ask for
    /// the login password (AGENTS.md §3). Debug builds with a development folder only: a
    /// release build never stores secrets unencrypted.
    private static func testCredentials(_ environment: [String: String], _ dataDirectory: String?) -> Bool {
        #if DEBUG
            return environment["TOHOOP_TEST_CREDENTIALS"] == "1" && dataDirectory != nil
        #else
            return false
        #endif
    }
}

/// What a menu asks the main window to do, as `AppRequest` in the Compose app.
enum AppCommand: Equatable {
    case newList
    case show(SidebarItem?)
    /// All tasks with "Plan the day" open, from the daily summary (ADR-0040 rule 5).
    case planTheDay
}

/// Lets the dock notifier, which TohoopKit calls, publish the due count to the menu bar extra.
@MainActor
enum DueCount {
    static weak var model: AppModel?
}
