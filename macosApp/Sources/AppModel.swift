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
        let platform = MacPlatform(dataDirectory: environment["TOHOOP_DATA_DIR"])
        kit = TohoopKit(platform: platform)
        session = Observed(kit.sessionState)
        kit.start()
    }
}
