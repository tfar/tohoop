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
        case is SessionStateLoading:
            ProgressView()
        default:
            // Not connected, credentials missing or adding a folder.
            VStack(spacing: 8) {
                Text(L10n.App.appName).font(.largeTitle)
                Text(L10n.App.appTagline).foregroundStyle(.secondary)
            }
            .padding()
        }
    }
}
