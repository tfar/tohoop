import SwiftUI

/// The native macOS app (ADR-0033). The shared Kotlin code (TohoopKit) holds all logic;
/// this target only draws it.
@main
struct TohoopApp: App {
    @State private var model = AppModel()

    var body: some Scene {
        WindowGroup(L10n.App.appName) {
            RootView(model: model)
                .frame(minWidth: 640, minHeight: 420)
        }
    }
}
