import SwiftUI
import TohoopKit

/// Loading, onboarding or the main window, from the session state.
struct RootView: View {
    let model: AppModel

    var body: some View {
        switch model.session.value {
        case is SessionStateConnected:
            NavigationSplitView {
                List {}
            } detail: {
                Text(L10n.App.chooseList)
                    .foregroundStyle(.secondary)
            }
        case is SessionStateAddingFolder:
            // One more shared folder (ADR-0017): a fresh onboarding; the user can go back.
            OnboardingView(kit: model.kit, onCancel: {
                // TohoopKit exports a Kotlin class named Task, so name the Swift one in full.
                _Concurrency.Task { try? await model.kit.sessions.folders.cancelAdding() }
            })
            .id(UUID())
        case is SessionStateLoading:
            ProgressView()
        default:
            // Not connected, or credentials missing (for example after a restore).
            OnboardingView(kit: model.kit)
        }
    }
}
