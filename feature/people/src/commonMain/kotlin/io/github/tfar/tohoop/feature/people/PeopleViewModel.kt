package io.github.tfar.tohoop.feature.people

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SyncTrigger
import io.github.tfar.tohoop.core.model.AvatarEmojis
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.LinkCodes
import io.github.tfar.tohoop.core.model.LinkRequest
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.sync.RepositoryView
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

public data class DeviceRow(
    val id: DeviceId,
    val name: String,
    val isThisDevice: Boolean,
    /** Minutes the device's clock is off against the server; 0 when right (ADR-0027). */
    val clockOffsetMinutes: Int = 0,
)

public data class PersonRow(
    val person: PersonLabel,
    val isMe: Boolean,
    val devices: List<DeviceRow>,
)

/** The profile being edited. The avatar is required, the nickname optional (shown on hover). */
public data class ProfileDraft(
    val nickname: String,
    val emoji: String?,
    val color: ColorToken?,
    /** Avatars of the other people. Each person has their own. */
    val taken: Set<String> = emptySet(),
)

/** The open "Add a device" offer (ADR-0015). [uri] is null if the repository id is unknown. */
public data class OfferUi(
    val code: String,
    val uri: String?,
    val expires: Instant,
    val expired: Boolean,
)

public data class PeopleUiState(
    val people: List<PersonRow> = emptyList(),
    val profile: ProfileDraft? = null,
    val offer: OfferUi? = null,
    val confirmRemove: DeviceRow? = null,
)

/** People and devices of the repository (ADR-0004, ADR-0015). */
public class PeopleViewModel(
    private val session: SessionState.Connected,
    private val clock: Clock,
    private val random: Random = Random.Default,
    /** Emits the current time. The offer shows as expired when it passes. Tests pass a fixed flow. */
    ticker: Flow<Instant> = secondTicker(clock),
) : ViewModel() {
    private val local = MutableStateFlow(PeopleUiState())
    private val me = session.account.userId
    private val members get() = session.commands.members

    public val state: StateFlow<PeopleUiState> =
        combine(session.coordinator.view, local, ticker) { view, localState, now ->
            localState.copy(
                people = people(view),
                offer = localState.offer?.let { it.copy(expired = now >= it.expires) },
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, PeopleUiState())

    public fun onEditProfile() {
        val users = session.coordinator.view.value.users
        val user = users[me]
        val taken = AvatarEmojis.taken(users.values, me)
        // An avatar that someone else also chose (at the same time, on another device) must change.
        val emoji = user?.avatarEmoji?.takeIf { it.isNotBlank() && it !in taken }
        local.update { it.copy(profile = ProfileDraft(user?.nickname.orEmpty(), emoji, user?.color, taken)) }
    }

    public fun onProfileChange(draft: ProfileDraft) {
        local.update { it.copy(profile = draft) }
    }

    public fun onSaveProfile() {
        val draft = local.value.profile ?: return
        if (draft.emoji == null || draft.emoji in draft.taken) return
        local.update { it.copy(profile = null) }
        viewModelScope.launch { members.updateProfile(me, draft.nickname, draft.emoji, draft.color) }
    }

    public fun onDismissProfile() {
        local.update { it.copy(profile = null) }
    }

    /** Creates a link code and syncs at once, so the new device can find it (ADR-0015). */
    public fun onAddDevice() {
        viewModelScope.launch {
            val offer = members.createLinkCode(me, clock.now(), random)
            val uri = session.account.repoId?.let { LinkCodes.toUri(LinkRequest(it, me, offer.code)) }
            local.update { it.copy(offer = OfferUi(offer.code, uri, offer.expires, expired = false)) }
            session.coordinator.sync(SyncTrigger.MANUAL)
        }
    }

    public fun onCloseOffer() {
        local.update { it.copy(offer = null) }
        viewModelScope.launch {
            members.clearLinkCode(me)
            session.coordinator.sync(SyncTrigger.MANUAL)
        }
    }

    public fun onRemoveDevice(device: DeviceRow) {
        if (device.isThisDevice) return
        local.update { it.copy(confirmRemove = device) }
    }

    public fun onConfirmRemove() {
        val device = local.value.confirmRemove ?: return
        local.update { it.copy(confirmRemove = null) }
        viewModelScope.launch { members.removeDevice(device.id) }
    }

    public fun onDismissRemove() {
        local.update { it.copy(confirmRemove = null) }
    }

    private fun people(view: RepositoryView): List<PersonRow> {
        val thisDevice = session.account.deviceId
        return view.users.values
            .map { user ->
                val devices =
                    view.devices.values
                        .filter { it.userId == user.id }
                        .sortedBy { it.id != thisDevice }
                        .map { DeviceRow(it.id, it.name, it.id == thisDevice, it.clockOffsetMinutes) }
                PersonRow(PersonLabel.of(user.id, user), user.id == me, devices)
            }.sortedWith(compareBy<PersonRow>({ !it.isMe }, { it.person.text.lowercase() }))
    }
}

internal fun secondTicker(clock: Clock): Flow<Instant> =
    flow {
        while (true) {
            emit(clock.now())
            delay(1.seconds)
        }
    }
