import Observation
import TohoopKit

/// A Kotlin `StateFlow` as SwiftUI state. `FlowWatcher` calls back on the main thread.
@MainActor
@Observable
final class Observed<T: AnyObject> {
    private(set) var value: T
    @ObservationIgnored private nonisolated(unsafe) var watching: Cancellable?

    init(_ watcher: FlowWatcher<T>) {
        value = watcher.value
        watching = watcher.watch { [weak self] next in
            // TohoopKit delivers on Dispatchers.Main, which is the main thread.
            MainActor.assumeIsolated { self?.value = next }
        }
    }

    deinit {
        watching?.cancel()
    }
}

/// One TohoopKit screen for one SwiftUI view: the ViewModel and its observed state. The
/// ViewModel is cleared when the view model object goes away.
@MainActor
@Observable
final class ScreenModel<VM: AnyObject, S: AnyObject> {
    let viewModel: VM
    let state: Observed<S>
    @ObservationIgnored private nonisolated(unsafe) let screen: Screen<VM, S>

    init(_ screen: Screen<VM, S>) {
        self.screen = screen
        viewModel = screen.viewModel
        state = Observed(screen.state)
    }

    deinit {
        screen.close()
    }
}
