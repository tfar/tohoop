package io.github.tfar.tohoop

import io.github.tfar.tohoop.core.data.AppVersion
import io.github.tfar.tohoop.core.data.DeviceSettings
import io.github.tfar.tohoop.core.data.DownloadFolder
import io.github.tfar.tohoop.core.data.DownloadSink
import io.github.tfar.tohoop.core.data.ListDraft
import io.github.tfar.tohoop.core.data.Profile
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.Sha256
import io.github.tfar.tohoop.core.data.TagDraft
import io.github.tfar.tohoop.core.data.TaskDraft
import io.github.tfar.tohoop.core.data.UpdateChecker
import io.github.tfar.tohoop.core.data.UpdateCrypto
import io.github.tfar.tohoop.core.data.UpdateTarget
import io.github.tfar.tohoop.core.data.ViewPreferences
import io.github.tfar.tohoop.core.data.inMemorySession
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.ListKind
import io.github.tfar.tohoop.core.model.Recurrence
import io.github.tfar.tohoop.core.model.TagKind
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.testing.FakeClock
import io.github.tfar.tohoop.core.testing.FakeRemoteStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/** A repository with lists, a shopping list and household tasks, for screenshot and UI tests. */
internal class SampleData(
    dispatcher: CoroutineDispatcher,
) {
    val clock = FakeClock(Instant.parse("2026-11-28T10:00:00Z"))
    private var nextId = 0
    val session: SessionState.Connected =
        inMemorySession(
            FakeRemoteStore.withRepository(),
            clock,
            dispatcher,
            { "id${++nextId}" },
            repoId = "4f1c2d3e-aaaa-bbbb-cccc-1234567890ab",
        )
    val preferences = MemoryViewPreferences()
    var household: ListId = ListId("")
        private set
    var shopping: ListId = ListId("")
        private set

    suspend fun fill() {
        val c = session.commands
        c.members.register(session.account.userId, session.account.deviceId, Profile("Anna", "🌻"), "Android")
        c.members.updateProfile(session.account.userId, "Anna", "🌻", ColorToken("green"))
        c.members.registerDevice(session.account.userId, DeviceId("laptop"), "macOS")
        c.members.register(UserId("ben"), DeviceId("ben-phone"), Profile("Ben", "🦊"), "Android")
        c.members.updateProfile(UserId("ben"), "Ben", "🦊", ColorToken("orange"))
        household = c.lists.create(ListDraft("Haushalt", "🏠", ColorToken("teal"), ListKind.HOUSEHOLD))
        val kitchen = c.lists.create(ListDraft("Küche", "🍳", ColorToken("orange"), ListKind.HOUSEHOLD), household)
        c.lists.create(ListDraft("Bad", "🛁", ColorToken("blue"), ListKind.HOUSEHOLD), household)
        shopping = c.lists.create(ListDraft("Einkauf", "🛒", ColorToken("green"), ListKind.SHOPPING))
        c.lists.setFavorite(session.account.userId, shopping, true)

        val sink = c.tasks.create(household, TaskDraft("Spüle putzen"))
        val floor = c.tasks.create(household, TaskDraft("Boden wischen"))
        c.tasks.create(kitchen, TaskDraft("Kühlschrank abtauen"))
        c.completions.setRecurrence(sink, Recurrence.Floating(2))
        c.completions.setRecurrence(floor, Recurrence.Floating(7))
        // Older history for the statistics heat map. The newest completions below set the due dates.
        for (day in HISTORY_DAYS) c.completions.complete(if (day % 2 == 0) sink else floor, clock.now - day.days)
        c.completions.complete(sink, clock.now - 4.days)
        c.completions.complete(floor, clock.now - 1.days)

        val bakery = c.tags.create(TagDraft("Bäckerei", TagKind.SHOP))
        val bread = c.tasks.create(shopping, TaskDraft("Brot"))
        c.tasks.create(shopping, TaskDraft("Salz"))
        val milk = c.tasks.create(shopping, TaskDraft("Milch", quantity = "2 l"))
        c.tasks.setTagged(bread, bakery, true)
        c.tasks.setDone(milk, true)
    }
}

internal class MemoryViewPreferences : ViewPreferences {
    override val flatOverrides = MutableStateFlow<Map<ListId, Boolean>>(emptyMap())

    override suspend fun setFlatOverride(
        list: ListId,
        flat: Boolean?,
    ) {
        flatOverrides.value = if (flat == null) flatOverrides.value - list else flatOverrides.value + (list to flat)
    }
}

// Days before "now" with an older completion: denser in recent weeks.
private val HISTORY_DAYS = listOf(5, 6, 8, 9, 11, 13, 16, 20, 22, 27, 30, 34, 41, 48, 55, 62, 70, 77, 84)

/** An update checker without network, for screens that show the update section. */
internal fun offlineUpdateChecker(clock: FakeClock): UpdateChecker =
    UpdateChecker(
        HttpClient(MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }),
        object : UpdateCrypto {
            override fun verifyEd25519(
                publicKey: ByteArray,
                data: ByteArray,
                signature: ByteArray,
            ) = false

            override fun sha256(): Sha256 = error("No downloads in previews")
        },
        DeviceSettings.InMemory(),
        clock,
        UpdateTarget(AppVersion(1, 2, 0), ".apk"),
        object : DownloadFolder {
            override fun create(name: String): DownloadSink = error("No downloads in previews")

            override fun rename(
                from: String,
                to: String,
            ): String = error("No downloads in previews")

            override fun delete(name: String) = Unit
        },
    )
