import Foundation
import Observation
import TohoopKit

/// Owns TohoopKit for the app's lifetime and publishes the session state.
@MainActor
@Observable
final class AppModel {
    let kit: TohoopKit
    let session: Observed<SessionState>

    init(environment: [String: String] = ProcessInfo.processInfo.environment) {
        // TOHOOP_DATA_DIR keeps development runs away from the real data folder.
        let dataDirectory = environment["TOHOOP_DATA_DIR"]
        let platform = MacPlatform(dataDirectory: dataDirectory, testCredentials: Self.testCredentials(environment, dataDirectory))
        kit = TohoopKit(platform: platform)
        session = Observed(kit.sessionState)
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
