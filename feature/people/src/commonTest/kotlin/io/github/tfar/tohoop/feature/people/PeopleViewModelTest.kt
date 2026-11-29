package io.github.tfar.tohoop.feature.people

import io.github.tfar.tohoop.core.data.Profile
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.LinkCodes
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

// Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.
@OptIn(ExperimentalCoroutinesApi::class)
class PeopleViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = FakeClock()
    private val ticker = MutableStateFlow(clock.now)
    private var nextId = 0
    private val anna = UserId("anna")
    private val session =
        inMemorySession(
            FakeRemoteStore.withRepository(),
            clock,
            dispatcher,
            { "id${++nextId}" },
            anna,
            DeviceId("phone"),
        )

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun registerPeople() {
        val members = session.commands.members
        members.register(anna, DeviceId("phone"), Profile("Anna", "🌻"), "Android")
        members.registerDevice(anna, DeviceId("laptop"), "macOS")
        members.register(UserId("ben"), DeviceId("ben-phone"), Profile("Ben", "🦊"), "Android")
    }

    @Test
    fun meFirstWithThisDeviceFirst() =
        runTest(dispatcher) {
            registerPeople()
            val viewModel = PeopleViewModel(session, clock, Random(1), ticker)
            advanceUntilIdle()
            val people = viewModel.state.value.people
            assertEquals(listOf("Anna" to true, "Ben" to false), people.map { it.person.nickname to it.isMe })
            assertEquals(
                listOf("phone" to true, "laptop" to false),
                people.first().devices.map {
                    it.id.value to
                        it.isThisDevice
                },
            )
        }

    @Test
    fun profileEditing() =
        runTest(dispatcher) {
            registerPeople()
            val viewModel = PeopleViewModel(session, clock, Random(1), ticker)
            viewModel.onEditProfile()
            advanceUntilIdle()
            val draft = checkNotNull(viewModel.state.value.profile)
            assertEquals(setOf("🦊"), draft.taken, "Ben's avatar is taken")
            viewModel.onProfileChange(draft.copy(emoji = "🦊"))
            viewModel.onSaveProfile()
            advanceUntilIdle()
            assertEquals(
                "🦊",
                viewModel.state.value.profile
                    ?.emoji,
                "a taken avatar is not saved",
            )
            viewModel.onProfileChange(draft.copy(nickname = "Anna B.", emoji = "🐢", color = ColorToken("green")))
            viewModel.onSaveProfile()
            advanceUntilIdle()
            val me =
                viewModel.state.value.people
                    .first()
                    .person
            assertEquals(Triple("Anna B.", "🐢", ColorToken("green")), Triple(me.nickname, me.emoji, me.color))
            assertNull(viewModel.state.value.profile)
        }

    @Test
    fun theNicknameIsOptional() =
        runTest(dispatcher) {
            registerPeople()
            val viewModel = PeopleViewModel(session, clock, Random(1), ticker)
            viewModel.onEditProfile()
            advanceUntilIdle()
            viewModel.onProfileChange(checkNotNull(viewModel.state.value.profile).copy(nickname = " "))
            viewModel.onSaveProfile()
            advanceUntilIdle()
            val me =
                viewModel.state.value.people
                    .first()
                    .person
            assertEquals(null, me.nickname)
            assertEquals("🌻", me.text, "screen readers hear the emoji")
        }

    @Test
    fun addDeviceShowsACodeThatExpiresAndCloses() =
        runTest(dispatcher) {
            registerPeople()
            val viewModel = PeopleViewModel(session, clock, Random(1), ticker)
            viewModel.onAddDevice()
            advanceUntilIdle()
            val offer = checkNotNull(viewModel.state.value.offer)
            assertEquals(
                offer.code,
                session.coordinator.view.value.linkOffers
                    .getValue(anna)
                    .code,
            )
            // The in-memory session has no repository id, so there is no QR code, only the typed code.
            assertNull(offer.uri)
            assertEquals(offer.code, LinkCodes.normalize(offer.code))

            ticker.value = clock.now + 16.minutes
            advanceUntilIdle()
            assertTrue(checkNotNull(viewModel.state.value.offer).expired)

            viewModel.onCloseOffer()
            advanceUntilIdle()
            assertNull(viewModel.state.value.offer)
            assertNull(session.coordinator.view.value.linkOffers[anna])
        }

    @Test
    fun removingADeviceNeedsConfirmationAndNeverThisDevice() =
        runTest(dispatcher) {
            registerPeople()
            val viewModel = PeopleViewModel(session, clock, Random(1), ticker)
            advanceUntilIdle()
            val (phone, laptop) =
                viewModel.state.value.people
                    .first()
                    .devices
            viewModel.onRemoveDevice(phone)
            assertNull(viewModel.state.value.confirmRemove)
            viewModel.onRemoveDevice(laptop)
            advanceUntilIdle()
            assertEquals(laptop, viewModel.state.value.confirmRemove)
            viewModel.onConfirmRemove()
            advanceUntilIdle()
            assertEquals(
                listOf("phone"),
                viewModel.state.value.people
                    .first()
                    .devices
                    .map { it.id.value },
            )
        }
}
