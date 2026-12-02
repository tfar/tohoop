import SwiftUI
import TohoopKit

/// Settings of this device (ADR-0014, ADR-0016), as `SettingsScreen` in Compose. macOS shows
/// them in the Settings window (⌘,), and About in its own window.
struct SettingsView: View {
    @State private var model: ScreenModel<SettingsViewModel, SettingsUiState>

    init(kit: TohoopKit) {
        _model = State(initialValue: ScreenModel(kit.screens.settings()))
    }

    private var vm: SettingsViewModel { model.viewModel }

    var body: some View {
        let state = model.state.value
        Form {
            Section(L10n.Settings.sectionUpdates) {
                SwitchRow(title: L10n.Settings.checkUpdates, detail: L10n.Settings.checkUpdatesDetail,
                          on: state.checkForUpdates, onChange: vm.onCheckForUpdates(enabled:))
                Text(L10n.Settings.version(state.version))
                UpdateRow(status: state.update, vm: vm)
            }
            Section(L10n.Settings.sectionSync) {
                Picker(selection: Binding(get: { state.sync.frequency }, set: vm.onSyncFrequency(frequency:))) {
                    ForEach(SyncFrequency.entries, id: \.self) { frequency in
                        VStack(alignment: .leading) {
                            Text(frequency.label)
                            Text(frequency.detail).font(.caption).foregroundStyle(.secondary)
                        }
                        .tag(frequency)
                    }
                } label: {
                    Text(L10n.Settings.syncFrequency)
                }
                .pickerStyle(.radioGroup)
                SwitchRow(title: L10n.Settings.onBattery, detail: L10n.Settings.onBatteryDetail,
                          on: state.sync.onBatteryOnlyOnDemand, onChange: vm.onBatteryOnlyOnDemand(enabled:))
                Picker(selection: Binding(get: { state.sync.sendDelay }, set: vm.onSendDelay(delay:))) {
                    ForEach(SendDelay.entries, id: \.self) { Text($0.label).tag($0) }
                } label: {
                    VStack(alignment: .leading) {
                        Text(L10n.Settings.sendDelay)
                        Text(L10n.Settings.sendDelayDetail).font(.caption).foregroundStyle(.secondary)
                    }
                }
                SwitchRow(title: L10n.Settings.cleanup, detail: L10n.Settings.cleanupDetail,
                          on: state.cleanupOldFiles, onChange: vm.onCleanupOldFiles(enabled:))
            }
            Section(L10n.Settings.sectionDisplay) {
                SwitchRow(title: L10n.Settings.reduceMotion, detail: L10n.Settings.reduceMotionDetail,
                          on: state.reduceMotion, onChange: vm.onReduceMotion(enabled:))
                if let keep = state.keepRunningInTray?.boolValue {
                    SwitchRow(title: L10n.Settings.keepInTray, detail: L10n.Settings.keepInTrayDetail,
                              on: keep, onChange: vm.onKeepRunningInTray(enabled:))
                }
            }
        }
        .formStyle(.grouped)
        .frame(width: 520)
        .frame(minHeight: 480)
        .navigationTitle(L10n.Settings.settingsTitle)
    }
}

/// A switch with its title and explanation, one control for VoiceOver.
private struct SwitchRow: View {
    let title: String
    let detail: String
    let on: Bool
    let onChange: (Bool) -> Void

    var body: some View {
        Toggle(isOn: Binding(get: { on }, set: onChange)) {
            VStack(alignment: .leading) {
                Text(title)
                Text(detail).font(.caption).foregroundStyle(.secondary)
            }
        }
        .toggleStyle(.switch)
    }
}

/// The update state: a message, then Install, a progress bar or "Check now".
private struct UpdateRow: View {
    let status: UpdateStatus
    let vm: SettingsViewModel

    var body: some View {
        if let message {
            Text(message)
                .foregroundStyle(status is UpdateStatusUntrusted || status is UpdateStatusFailed ? Color.red : Color.primary)
                .accessibilityAddTraits(.updatesFrequently)
        }
        switch status {
        case let available as UpdateStatusAvailable:
            Button(L10n.Settings.actionInstall) { vm.onInstall(update: available.update) }.buttonStyle(.borderedProminent)
        case let downloading as UpdateStatusDownloading:
            ProgressView(value: Double(downloading.progress))
        case is UpdateStatusChecking:
            ProgressView().progressViewStyle(.linear)
        default:
            Button(L10n.Settings.actionCheckNow, action: vm.onCheckNow)
        }
    }

    private var message: String? {
        switch status {
        case is UpdateStatusUpToDate: L10n.Settings.updateUpToDate
        case is UpdateStatusNotSupported: L10n.Settings.updateNotSupported
        case let available as UpdateStatusAvailable: L10n.Settings.updateAvailable(available.update.version.description())
        case is UpdateStatusDownloading: L10n.Settings.updateDownloading
        case is UpdateStatusInstalling: L10n.Settings.updateInstalling
        case is UpdateStatusUntrusted: L10n.Settings.updateUntrusted
        case is UpdateStatusFailed: L10n.Settings.updateFailed
        default: nil
        }
    }
}

extension SyncFrequency {
    var label: String {
        switch self {
        case .often: L10n.Settings.syncOften
        case .rarely: L10n.Settings.syncRarely
        case .smart: L10n.Settings.syncSmart
        case .manual: L10n.Settings.syncManual
        default: L10n.Settings.syncNormal
        }
    }

    var detail: String {
        switch self {
        case .often: L10n.Settings.syncOftenDetail
        case .rarely: L10n.Settings.syncRarelyDetail
        case .smart: L10n.Settings.syncSmartDetail
        case .manual: L10n.Settings.syncManualDetail
        default: L10n.Settings.syncNormalDetail
        }
    }
}

extension SendDelay {
    var label: String {
        switch self {
        case .seconds10: L10n.Settings.sendDelay10s
        case .minute1: L10n.Settings.sendDelay1min
        case .minutes5: L10n.Settings.sendDelay5min
        default: L10n.Settings.sendDelay30s
        }
    }
}

/// About Tohoop (ADR-0026): version, system, sync format and the licenses of the shipped libraries.
struct AboutView: View {
    @State private var model: ScreenModel<AboutViewModel, AboutUiState>

    init(kit: TohoopKit) {
        _model = State(initialValue: ScreenModel(kit.screens.about()))
    }

    var body: some View {
        let state = model.state.value
        VStack(alignment: .leading, spacing: 6) {
            Text(L10n.App.appName).font(.largeTitle)
            Text(L10n.Settings.version(state.version)).font(.headline)
            Text(L10n.Settings.aboutSystem(state.system))
            Text(L10n.Settings.aboutSyncFormat(Int(state.syncFormat)))
            // The native framework's library list needs a build change (ADR-0026); until then
            // the section shows only when there are libraries.
            if state.libraryCount > 0 {
                Text(L10n.Settings.aboutLicenses).font(.title3).padding(.top, 16).accessibilityAddTraits(.isHeader)
                Text(countText(Int(state.libraryCount), one: L10n.Settings.aboutLibrariesOne, other: L10n.Settings.aboutLibrariesOther))
                    .foregroundStyle(.secondary)
                BoundField(label: L10n.Settings.aboutSearch, text: state.query, onChange: model.viewModel.onQueryChange(text:))
                List(state.libraries, id: \.self) { row in
                    VStack(alignment: .leading) {
                        Text(row.name)
                        Text(row.version).font(.caption).foregroundStyle(.secondary)
                        ForEach(row.licenses, id: \.self) { license in
                            if let url = URL(string: license.url), license.url.hasPrefix("http") {
                                Link(license.name, destination: url).accessibilityLabel(L10n.Settings.aboutOpenLicense(license.name))
                            } else {
                                Text(license.name)
                            }
                        }
                    }
                }
                .frame(minHeight: 240)
            }
        }
        .padding()
        .frame(width: 460, alignment: .leading)
    }
}
