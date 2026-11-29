package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MemberCommandsTest {
    private val clock = FakeClock()
    private var nextId = 0

    @Test
    fun linkCodeIsVisibleUntilCleared() =
        runTest {
            val anna = UserId("anna")
            val session =
                inMemorySession(FakeRemoteStore.withRepository(), clock, StandardTestDispatcher(testScheduler), {
                    "id${++nextId}"
                }, anna)
            session.commands.members.register(anna, session.account.deviceId, Profile("Anna", "🌻"), "Test")
            val offer = session.commands.members.createLinkCode(anna, clock.now, Random(1))
            assertEquals(offer, session.coordinator.view.value.linkOffers[anna])
            session.commands.members.clearLinkCode(anna)
            assertNull(session.coordinator.view.value.linkOffers[anna])
        }
}
