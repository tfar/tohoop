import SwiftUI
import TohoopKit

/// Loading, onboarding or the main window, from the session state.
struct RootView: View {
    let model: AppModel

    var body: some View {
        switch model.session.value {
        case let connected as SessionStateConnected:
            MainView(model: model, session: connected)
        case is SessionStateAddingFolder:
            // One more shared folder (ADR-0017): a fresh onboarding; the user can go back.
            OnboardingView(kit: model.kit, onCancel: { model.kit.addingFolder(adding: false) })
            .id(UUID())
        case is SessionStateLoading:
            ProgressView()
        default:
            // Not connected, or credentials missing (for example after a restore).
            OnboardingView(kit: model.kit)
        }
    }
}
