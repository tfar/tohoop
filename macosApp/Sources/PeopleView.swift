import CoreImage
import CoreImage.CIFilterBuiltins
import SwiftUI
import TohoopKit

/// People and their devices (ADR-0004, ADR-0015), as `PeopleScreen` in Compose.
struct PeopleView: View {
    @State private var model: ScreenModel<PeopleViewModel, PeopleUiState>

    init(kit: TohoopKit, session: SessionStateConnected) {
        _model = State(initialValue: ScreenModel(kit.screens.people(session: session)))
    }

    private var vm: PeopleViewModel { model.viewModel }

    var body: some View {
        let state = model.state.value
        ScrollView {
            VStack(spacing: 12) {
                ForEach(state.people, id: \.self) { PersonCard(person: $0, vm: vm) }
            }
            .padding()
            .frame(maxWidth: 640)
            .frame(maxWidth: .infinity)
        }
        .navigationTitle(L10n.People.peopleTitle)
        .toolbar {
            ToolbarItem {
                Button(action: vm.onAddDevice) { Label(L10n.People.actionAddDevice, systemImage: "person.badge.plus") }
                    .help(L10n.People.actionAddDevice)
            }
        }
        .sheet(isPresented: Binding(get: { state.offer != nil }, set: { if !$0 { vm.onCloseOffer() } })) {
            if let offer = state.offer { OfferSheet(offer: offer, me: state.people.first { $0.isMe }, onClose: vm.onCloseOffer) }
        }
        .sheet(isPresented: Binding(get: { state.profile != nil }, set: { if !$0 { vm.onDismissProfile() } })) {
            if let draft = state.profile { ProfileSheet(draft: draft, vm: vm) }
        }
        .alert(state.confirmRemove.map { L10n.People.removeTitle($0.name) } ?? "",
               isPresented: Binding(get: { state.confirmRemove != nil }, set: { if !$0 { vm.onDismissRemove() } })) {
            Button(L10n.Ui.actionCancel, role: .cancel, action: vm.onDismissRemove)
            // "Remove", as the title says: the device only leaves the list.
            Button(L10n.People.actionRemove, role: .destructive, action: vm.onConfirmRemove)
        } message: {
            Text(L10n.People.removeText)
        }
    }
}

private struct PersonCard: View {
    let person: PersonRow
    let vm: PeopleViewModel

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Avatar(emoji: person.person.emoji, colorName: person.colorName(), size: 40)
                // The nickname, if any: the avatar alone stands for a person without one, as in Compose.
                if let nickname = person.person.nickname { Text(nickname).font(.title3) }
                Spacer()
                if person.isMe { Text(L10n.People.peopleMe).font(.headline) }
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(person.isMe ? "\(person.person.text), \(L10n.People.peopleMe)" : person.person.text)
            ForEach(person.devices, id: \.self) { device in
                HStack(spacing: 12) {
                    Image(systemName: "laptopcomputer.and.iphone").foregroundStyle(.secondary).accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(device.name)
                        if device.isThisDevice { Text(L10n.People.thisDevice).font(.caption).foregroundStyle(.tint) }
                        if device.clockOffsetMinutes != 0 {
                            // The text names the problem; red only supports it (ADR-0027).
                            Text(L10n.People.deviceClockWrong(ClockOffset.text(Int(device.clockOffsetMinutes))))
                                .font(.caption).foregroundStyle(.red)
                        }
                    }
                    Spacer()
                    if person.isMe && !device.isThisDevice {
                        Button { vm.onRemoveDevice(device: device) } label: { Image(systemName: "trash") }
                            .buttonStyle(.borderless)
                            .accessibilityLabel(L10n.People.actionRemoveDevice(device.name))
                            .help(L10n.People.actionRemoveDevice(device.name))
                    }
                }
                .accessibilityElement(children: .combine)
            }
            if person.isMe {
                Button(L10n.People.actionEditProfile, action: vm.onEditProfile).buttonStyle(.link)
            }
        }
        .padding()
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(.quaternary.opacity(0.5), in: RoundedRectangle(cornerRadius: 12))
    }
}

/// "about 3 hours ahead" or "about 25 minutes behind" (ADR-0027), as `clockOffsetText` in Compose.
enum ClockOffset {
    static func text(_ minutes: Int) -> String {
        let size = abs(minutes)
        let amount = size >= 60
            ? countText((size + 30) / 60, one: L10n.Ui.clockHoursOne, other: L10n.Ui.clockHoursOther)
            : countText(size, one: L10n.Ui.clockMinutesOne, other: L10n.Ui.clockMinutesOther)
        return minutes > 0 ? L10n.Ui.clockAhead(amount) : L10n.Ui.clockBehind(amount)
    }
}

/// A round avatar: the emoji on the person's color.
struct Avatar: View {
    let emoji: String?
    let colorName: String?
    let size: CGFloat

    var body: some View {
        ZStack {
            Circle().fill(Palette.color(colorName)?.opacity(0.3) ?? Color.secondary.opacity(0.15))
            Text(emoji ?? "👤").font(.system(size: size * 0.55))
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

/// "Link a device" (ADR-0015): the code to type, and a QR code with the person's color and avatar.
private struct OfferSheet: View {
    let offer: OfferUi
    let me: PersonRow?
    let onClose: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(L10n.People.offerTitle).font(.headline).accessibilityAddTraits(.isHeader)
            Text(L10n.People.offerText).fixedSize(horizontal: false, vertical: true)
            if let uri = offer.uri, !offer.expired, let image = QrImage.make(uri, accent: Palette.nsColor(me?.colorName())) {
                ZStack {
                    // A white quiet zone keeps the code readable in Dark Mode.
                    Image(nsImage: image).interpolation(.none).resizable().frame(width: 240, height: 240)
                        .padding(16).background(.white, in: RoundedRectangle(cornerRadius: 12))
                    if let emoji = me?.person.emoji {
                        Text(emoji).font(.system(size: 36)).padding(6).background(.white, in: Circle())
                    }
                }
                .frame(maxWidth: .infinity)
                .accessibilityElement()
                .accessibilityLabel(L10n.People.offerQrDescription(me?.person.text ?? ""))
            }
            Text(offer.spacedCode()).font(.system(.largeTitle, design: .monospaced)).textSelection(.enabled)
                .frame(maxWidth: .infinity)
            Text(offer.expired ? L10n.People.offerExpired : L10n.People.offerValidUntil(until))
                .foregroundStyle(offer.expired ? Color.red : Color.secondary)
                .accessibilityAddTraits(.updatesFrequently)
            HStack {
                Spacer()
                Button(L10n.People.actionClose, action: onClose).keyboardShortcut(.defaultAction)
            }
        }
        .padding()
        .frame(width: 420)
    }

    private var until: String {
        Date(timeIntervalSince1970: TimeInterval(offer.expiresEpochSeconds())).formatted(date: .omitted, time: .shortened)
    }
}

/// A QR code from CoreImage, drawn in the accent color. Error correction H keeps it readable
/// with the avatar on top, as the styled code in Compose.
enum QrImage {
    static func make(_ text: String, accent: NSColor?) -> NSImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(text.utf8)
        filter.correctionLevel = "H"
        guard var image = filter.outputImage else { return nil }
        let color = CIFilter.falseColor()
        color.inputImage = image
        color.color0 = CIColor(color: accent ?? .black) ?? CIColor.black
        color.color1 = CIColor.white
        image = color.outputImage ?? image
        let rep = NSCIImageRep(ciImage: image)
        let result = NSImage(size: rep.size)
        result.addRepresentation(rep)
        return result
    }
}

/// My profile: avatar, nickname and color, as `ProfileDialog` in Compose.
private struct ProfileSheet: View {
    let draft: ProfileDraft
    let vm: PeopleViewModel

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(L10n.People.profileTitle).font(.headline).accessibilityAddTraits(.isHeader)
            Text(L10n.People.profileEmoji).font(.subheadline)
            ScrollView {
                AvatarPicker(selected: draft.emoji, taken: draft.taken) { vm.onProfileChange(draft: draft.withEmoji(emoji: $0)) }
            }
            .frame(height: 180)
            BoundField(label: L10n.People.profileNickname, text: draft.nickname) {
                vm.onProfileChange(draft: draft.withNickname(nickname: $0))
            }
            Text(L10n.People.profileNicknameHint).font(.caption).foregroundStyle(.secondary)
            Picker(L10n.People.profileColor, selection: Binding(get: { draft.colorName() },
                                                                set: { vm.onProfileChange(draft: draft.withColor(name: $0)) })) {
                Text(L10n.Ui.colorNone).tag(String?.none)
                ForEach(Palette.names, id: \.self) { name in
                    Label { Text(Palette.colorLabel(name)) } icon: {
                        Image(systemName: "circle.fill").foregroundStyle(Palette.color(name) ?? .secondary)
                    }
                    .tag(String?.some(name))
                }
            }
            HStack {
                Spacer()
                Button(L10n.Ui.actionCancel, action: vm.onDismissProfile).keyboardShortcut(.cancelAction)
                Button(L10n.Ui.actionSave, action: vm.onSaveProfile).keyboardShortcut(.defaultAction).disabled(draft.emoji == nil)
            }
        }
        .padding()
        .frame(width: 460)
    }
}
