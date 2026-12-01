import SwiftUI
import TohoopKit

/// Connects the app to a shared Nextcloud folder (ADR-0008), as `OnboardingScreen` does in Compose.
/// With `onCancel`, it adds one more shared folder and the user can go back (ADR-0017).
struct OnboardingView: View {
    @State private var model: ScreenModel<OnboardingViewModel, OnboardingUiState>
    let onCancel: (() -> Void)?

    init(kit: TohoopKit, onCancel: (() -> Void)? = nil) {
        _model = State(initialValue: ScreenModel(kit.screens.onboarding()))
        self.onCancel = onCancel
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                if let onCancel {
                    Button(L10n.Onboarding.actionCancelAdding, action: onCancel).buttonStyle(.link)
                }
                step(model.state.value, model.viewModel)
            }
            .frame(maxWidth: 560, alignment: .leading)
            .padding(24)
            .frame(maxWidth: .infinity)
        }
    }

    @ViewBuilder
    private func step(_ state: OnboardingUiState, _ vm: OnboardingViewModel) -> some View {
        switch state {
        case let s as OnboardingUiStateEnterServer: ServerStep(state: s, events: vm.server)
        case let s as OnboardingUiStateWaitingForLogin: LoginStep(state: s, events: vm.server)
        case let s as OnboardingUiStatePickFolder: FolderStep(state: s, events: vm.folder)
        case is OnboardingUiStateChoosePerson: ChoosePersonStep(events: vm.join)
        case let s as OnboardingUiStateJoinPerson: JoinPersonStep(state: s, events: vm.join)
        case let s as OnboardingUiStateEnterProfile: ProfileStep(state: s, events: vm.profile)
        default: EmptyView()
        }
    }
}

// MARK: - Shared parts

private struct StepTitle: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View {
        Text(text).font(.largeTitle).accessibilityAddTraits(.isHeader)
    }
}

private struct ErrorLine: View {
    let error: OnboardingError?
    var body: some View {
        if let error, let message = onboardingMessage(error) {
            Text(message).foregroundStyle(.red).accessibilityAddTraits(.updatesFrequently)
        }
    }
}

private struct Busy: View {
    var body: some View {
        HStack(spacing: 12) {
            ProgressView().controlSize(.small)
            Text(L10n.Onboarding.progress)
        }
    }
}

/// Message per error. `OnboardingMessageTests` checks that every error has one.
func onboardingMessage(_ error: OnboardingError) -> String? {
    switch error {
    case .serverEmpty: L10n.Onboarding.errorServerEmpty
    case .serverMalformed: L10n.Onboarding.errorServerMalformed
    case .serverNotHttps: L10n.Onboarding.errorServerNotHttps
    case .serverContainsCredentials: L10n.Onboarding.errorServerCredentials
    case .network: L10n.Onboarding.errorNetwork
    case .localNetworkDenied: L10n.Onboarding.errorLocalNetworkDenied
    case .serverRejected: L10n.Onboarding.errorServerRejected
    case .loginTimeout: L10n.Onboarding.errorLoginTimeout
    case .folderUnavailable: L10n.Onboarding.errorFolderUnavailable
    case .folderNewerFormat: L10n.Onboarding.errorFolderNewer
    case .avatarMissing: L10n.Onboarding.errorAvatarMissing
    case .setupFailed: L10n.Onboarding.errorSetupFailed
    case .codeInvalid: L10n.Onboarding.errorCodeInvalid
    case .codeNotFound: L10n.Onboarding.errorCodeNotFound
    case .codeExpired: L10n.Onboarding.errorCodeExpired
    case .codeOtherFolder: L10n.Onboarding.errorCodeOtherFolder
    default: nil
    }
}

/// A text field that sends each change to the ViewModel, which owns the text.
private struct BoundField: View {
    let label: String
    let text: String
    let enabled: Bool
    let onChange: (String) -> Void
    var onSubmit: () -> Void = {}

    var body: some View {
        TextField(label, text: Binding(get: { text }, set: onChange))
            .textFieldStyle(.roundedBorder)
            .disabled(!enabled)
            .onSubmit(onSubmit)
    }
}

// MARK: - Steps

private struct ServerStep: View {
    let state: OnboardingUiStateEnterServer
    let events: OnboardingViewModel.ServerEvents

    var body: some View {
        StepTitle(L10n.Onboarding.onboardingTitle)
        VStack(alignment: .leading, spacing: 4) {
            BoundField(label: L10n.Onboarding.serverLabel, text: state.input, enabled: !state.busy,
                       onChange: events.onInputChange(input:), onSubmit: events.onSubmit)
            Text(L10n.Onboarding.serverHint).font(.caption).foregroundStyle(.secondary)
        }
        ErrorLine(error: state.error)
        if state.busy {
            Busy()
        } else {
            Button(L10n.Onboarding.actionContinue, action: events.onSubmit).buttonStyle(.borderedProminent)
        }
    }
}

private struct LoginStep: View {
    let state: OnboardingUiStateWaitingForLogin
    let events: OnboardingViewModel.ServerEvents

    var body: some View {
        StepTitle(L10n.Onboarding.loginTitle)
        Text(L10n.Onboarding.loginText)
        ErrorLine(error: state.error)
        Busy()
        HStack(spacing: 8) {
            Button(L10n.Onboarding.actionOpenLoginAgain, action: events.onOpenLoginPageAgain)
            Button(L10n.Onboarding.actionCancel, action: events.onCancelLogin)
        }
    }
}

private struct FolderStep: View {
    let state: OnboardingUiStatePickFolder
    let events: OnboardingViewModel.FolderEvents

    var body: some View {
        StepTitle(L10n.Onboarding.folderTitle)
        Text(L10n.Onboarding.folderText)
        Text(state.path.isEmpty ? L10n.Onboarding.folderRoot : state.path).font(.headline)
        if !state.path.isEmpty {
            Button(L10n.Onboarding.folderUp, action: events.onUp).buttonStyle(.link)
        }
        Divider()
        if state.folders.isEmpty && !state.busy {
            Text(L10n.Onboarding.folderEmpty).foregroundStyle(.secondary)
        }
        ForEach(state.folders, id: \.self) { name in
            Button { events.onOpen(name: name) } label: {
                Label(name, systemImage: "folder").frame(maxWidth: .infinity, alignment: .leading)
            }
            .buttonStyle(.plain)
            .disabled(state.busy)
            .accessibilityHint(L10n.Onboarding.folderOpen(name))
        }
        Divider()
        HStack {
            BoundField(label: L10n.Onboarding.newFolderLabel, text: state.newFolderName, enabled: !state.busy,
                       onChange: events.onNewNameChange(name:), onSubmit: events.onCreate)
            Button(L10n.Onboarding.actionCreateFolder, action: events.onCreate)
                .disabled(state.busy || state.newFolderName.trimmingCharacters(in: .whitespaces).isEmpty)
        }
        ErrorLine(error: state.error)
        if state.busy {
            Busy()
        } else {
            Button(L10n.Onboarding.actionUseFolder, action: events.onUse).buttonStyle(.borderedProminent)
        }
    }
}

private struct ChoosePersonStep: View {
    let events: OnboardingViewModel.JoinEvents

    var body: some View {
        StepTitle(L10n.Onboarding.chooseTitle)
        Text(L10n.Onboarding.chooseText)
        Button(L10n.Onboarding.actionNewPerson, action: events.onNewPerson).buttonStyle(.borderedProminent)
        Button(L10n.Onboarding.actionExistingPerson, action: events.onExistingPerson)
    }
}

private struct JoinPersonStep: View {
    let state: OnboardingUiStateJoinPerson
    let events: OnboardingViewModel.JoinEvents

    var body: some View {
        StepTitle(L10n.Onboarding.joinTitle)
        Text(L10n.Onboarding.joinText)
        BoundField(label: L10n.Onboarding.joinCodeLabel, text: state.code, enabled: !state.busy,
                   onChange: events.onCodeChange(code:), onSubmit: events.onFind)
            .font(.title2.monospaced())
        ErrorLine(error: state.error)
        if state.busy {
            Busy()
        } else if let found = state.found {
            Text(L10n.Onboarding.joinFound).font(.headline)
            PersonBadge(person: found.person)
            Button(L10n.Onboarding.actionJoin, action: events.onConfirm).buttonStyle(.borderedProminent)
        } else {
            Button(L10n.Onboarding.actionFind, action: events.onFind).buttonStyle(.borderedProminent)
        }
    }
}

/// The avatar and nickname of a person.
struct PersonBadge: View {
    let person: PersonLabel

    var body: some View {
        HStack(spacing: 12) {
            Text(person.emoji ?? "👤").font(.system(size: 36))
            if let nickname = person.nickname { Text(nickname).font(.title3) }
        }
        .accessibilityElement(children: .combine)
    }
}

private struct ProfileStep: View {
    let state: OnboardingUiStateEnterProfile
    let events: OnboardingViewModel.ProfileEvents

    var body: some View {
        StepTitle(state.createsRepository ? L10n.Onboarding.nicknameTitleCreate : L10n.Onboarding.nicknameTitleJoin)
        Text(L10n.Onboarding.profileText)
        AvatarPicker(selected: state.emoji, taken: state.taken, onSelect: events.onEmoji(emoji:))
        VStack(alignment: .leading, spacing: 4) {
            BoundField(label: L10n.Onboarding.nicknameOptional, text: state.nickname, enabled: !state.busy,
                       onChange: events.onNicknameChange(nickname:), onSubmit: events.onFinish)
            Text(L10n.Onboarding.nicknameOptionalHint).font(.caption).foregroundStyle(.secondary)
        }
        ErrorLine(error: state.error)
        if state.busy {
            Busy()
        } else {
            Button(L10n.Onboarding.actionFinish, action: events.onFinish).buttonStyle(.borderedProminent)
        }
    }
}

/// A grid of the shared avatar emojis. Emojis of other people cannot be chosen (ADR-0004).
struct AvatarPicker: View {
    let selected: String?
    let taken: Set<String>
    let onSelect: (String) -> Void

    var body: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 44), spacing: 4)], spacing: 4) {
            ForEach(AvatarEmojis.shared.all, id: \.self) { emoji in
                let isTaken = taken.contains(emoji)
                Button { onSelect(emoji) } label: {
                    Text(emoji).font(.system(size: 26)).frame(width: 44, height: 44)
                        .overlay(Circle().stroke(Color.accentColor, lineWidth: emoji == selected ? 3 : 0))
                }
                .buttonStyle(.plain)
                .disabled(isTaken)
                .opacity(isTaken ? 0.3 : 1)
                .accessibilityLabel(isTaken ? L10n.Ui.avatarTaken(emoji) : emoji)
                .accessibilityAddTraits(emoji == selected ? .isSelected : [])
            }
        }
    }
}
