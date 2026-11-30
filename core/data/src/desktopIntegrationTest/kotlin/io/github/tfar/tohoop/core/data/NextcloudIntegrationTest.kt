package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.ListId
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.CompactionResult
import io.github.tfar.tohoop.core.sync.Compactor
import io.github.tfar.tohoop.core.sync.EntityRef
import io.github.tfar.tohoop.core.sync.EntityType
import io.github.tfar.tohoop.core.sync.FieldValues
import io.github.tfar.tohoop.core.sync.Fields
import io.github.tfar.tohoop.core.sync.RemoteResult
import io.github.tfar.tohoop.core.sync.Replica
import io.github.tfar.tohoop.core.sync.RepositoryLayout
import io.github.tfar.tohoop.core.sync.SyncEngine
import io.github.tfar.tohoop.core.sync.SyncResult
import io.github.tfar.tohoop.core.sync.TaggedContent
import io.github.tfar.tohoop.core.sync.materialize
import io.github.tfar.tohoop.core.webdav.DavCredentials
import io.github.tfar.tohoop.core.webdav.NextcloudAccount
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.request.basicAuth
import io.ktor.client.request.request
import io.ktor.http.HttpMethod
import io.ktor.http.Url
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.Uuid

/**
 * Checks the server behavior that the sync design relies on (ADR-0002, ADR-0003, ADR-0007):
 * `If-None-Match: *` refuses overwrites, folder ETags change when files below change, and
 * zstd segments travel between two devices. Runs against a throwaway server only.
 */
class NextcloudIntegrationTest {
    private val url = requireEnv("TOHOOP_IT_URL")
    private val user = requireEnv("TOHOOP_IT_USER")
    private val password = requireEnv("TOHOOP_IT_PASSWORD")

    private val http = HttpClient(Java) { installTimeouts() }
    private val account = NextcloudAccount(Url(url), DavCredentials(user, password))
    private val folder = "tohoop-it-" + Uuid.random()
    private val setup = RepositorySetup(http)

    @Test
    fun twoDevicesSyncThroughNextcloud() =
        runTest {
            try {
                syncThroughNextcloud()
            } finally {
                http.request(RepositorySetup.folderUrl(account.filesRoot, folder)) {
                    method = HttpMethod.Delete
                    basicAuth(user, password)
                }
            }
        }

    private suspend fun syncThroughNextcloud() {
        assertIs<RemoteResult.Ok<Unit>>(setup.createFolder(account, folder))
        assertIs<RemoteResult.Ok<*>>(setup.createRepository(account, folder))
        // If-None-Match: * must refuse a second marker.
        assertEquals(RemoteResult.AlreadyExists, setup.createRepository(account, folder))
        assertIs<FolderState.Repository>(setup.inspect(account, folder))

        val remote = setup.repositoryClient(account, folder)
        val anna = Replica(DeviceId("dev-anna"), UserId("anna"), Clock.System)
        val ben = Replica(DeviceId("dev-ben"), UserId("ben"), Clock.System)
        val annaEngine = SyncEngine(remote, ZstdCompressor())
        val benEngine = SyncEngine(setup.repositoryClient(account, folder), ZstdCompressor())

        val tagBefore = (remote.folderTag(RepositoryLayout.ROOT) as RemoteResult.Ok).value
        anna.setFields(EntityRef(EntityType.LIST, "kitchen"), mapOf(Fields.NAME to FieldValues.string("Küche 🍳")))
        anna.setFields(
            EntityRef(EntityType.TASK, "sink"),
            mapOf(Fields.LIST_ID to FieldValues.string("kitchen"), Fields.TITLE to FieldValues.string("Spüle")),
        )
        assertEquals(2, (annaEngine.sync(anna) as SyncResult.Success).report.uploadedOps)
        val tagAfter = (remote.folderTag(RepositoryLayout.ROOT) as RemoteResult.Ok).value
        assertNotEquals(tagBefore, tagAfter, "folder ETag must change when a file below changes")

        assertEquals(2, (benEngine.sync(ben) as SyncResult.Success).report.appliedOps)
        assertEquals(
            "Küche 🍳",
            ben.state
                .materialize()
                .lists
                .getValue(ListId("kitchen"))
                .name,
        )

        // Nothing changed: Ben's next sync stops after the folder ETag check.
        assertTrue((benEngine.sync(ben) as SyncResult.Success).report.remoteUnchanged)

        ben.complete(TaskId("sink"))
        benEngine.sync(ben)
        annaEngine.sync(anna)
        assertEquals(
            listOf(UserId("ben")),
            anna.state
                .materialize()
                .completions
                .map { it.userId },
        )

        // Segments on the server are zstd frames, not plain JSON.
        val segment = (remote.read(RepositoryLayout.segmentPath(DeviceId("dev-anna"), 1)) as RemoteResult.Ok).value
        assertEquals(listOf<Byte>(0x28, 0xB5.toByte(), 0x2F, 0xFD.toByte()), segment.take(4))
    }

    /**
     * ADR-0003 rule 2 needs `If-Match` on `HEAD.json`, so that two compacting devices cannot both
     * win. Nextcloud's ETag of a file on local storage depends on its size and its modification
     * time in seconds. Two writes of the same size in the same second keep the ETag, so the writes
     * here differ in size. The compactor reads HEAD back to cover that case (Compactor.headIs).
     */
    @Test
    fun headUpdatesNeedTheCurrentEntityTag() =
        runTest {
            try {
                assertIs<RemoteResult.Ok<Unit>>(setup.createFolder(account, folder))
                val remote = setup.repositoryClient(account, folder)
                val head = RepositoryLayout.HEAD
                assertEquals(RemoteResult.Ok(Unit), remote.replace(head, "1".encodeToByteArray(), ifMatch = null))
                assertEquals(
                    RemoteResult.PreconditionFailed,
                    remote.replace(head, "x".encodeToByteArray(), ifMatch = null),
                )

                val first = assertIs<RemoteResult.Ok<TaggedContent>>(remote.readTagged(head)).value
                val tag = checkNotNull(first.tag) { "Nextcloud must send an ETag" }
                assertEquals(RemoteResult.Ok(Unit), remote.replace(head, "22".encodeToByteArray(), ifMatch = tag))
                // The second device still holds the old tag: it must lose.
                assertEquals(
                    RemoteResult.PreconditionFailed,
                    remote.replace(head, "333".encodeToByteArray(), ifMatch = tag),
                )
                val second = assertIs<RemoteResult.Ok<TaggedContent>>(remote.readTagged(head)).value
                assertEquals("22", second.content.decodeToString())

                assertEquals(RemoteResult.Ok(Unit), remote.delete(head))
                assertEquals(RemoteResult.NotFound, remote.delete(head))
            } finally {
                http.request(RepositorySetup.folderUrl(account.filesRoot, folder)) {
                    method = HttpMethod.Delete
                    basicAuth(user, password)
                }
            }
        }

    /** ADR-0003 end to end: a snapshot on Nextcloud lets a new device skip the old segments. */
    @Test
    fun aNewDeviceStartsFromTheSnapshot() =
        runTest {
            try {
                assertIs<RemoteResult.Ok<Unit>>(setup.createFolder(account, folder))
                assertIs<RemoteResult.Ok<*>>(setup.createRepository(account, folder))
                val remote = setup.repositoryClient(account, folder)
                val anna = Replica(DeviceId("dev-anna"), UserId("anna"), Clock.System)
                anna.setFields(EntityRef(EntityType.LIST, "kitchen"), mapOf(Fields.NAME to FieldValues.string("Küche")))
                SyncEngine(remote, ZstdCompressor()).sync(anna)
                anna.setFields(EntityRef(EntityType.LIST, "garden"), mapOf(Fields.NAME to FieldValues.string("Garten")))
                SyncEngine(remote, ZstdCompressor()).sync(anna)
                assertIs<CompactionResult.Compacted>(
                    Compactor(remote, ZstdCompressor(), Clock.System).compact(anna, cleanup = false),
                )

                val ben = Replica(DeviceId("dev-ben"), UserId("ben"), Clock.System)
                val report =
                    (
                        SyncEngine(
                            setup.repositoryClient(account, folder),
                            ZstdCompressor(),
                        ).sync(ben) as SyncResult.Success
                    ).report
                assertEquals(0, report.appliedOps, "both segments come from the snapshot")
                assertEquals(anna.state.materialize(), ben.state.materialize())
            } finally {
                http.request(RepositorySetup.folderUrl(account.filesRoot, folder)) {
                    method = HttpMethod.Delete
                    basicAuth(user, password)
                }
            }
        }

    @Test
    fun secondDeviceJoinsAPersonWithALinkCode() =
        runTest {
            try {
                assertIs<RemoteResult.Ok<Unit>>(setup.createFolder(account, folder))
                assertIs<RemoteResult.Ok<*>>(setup.createRepository(account, folder))
                val phone = sessionManager()
                phone.connect(account, folder, JoinAs.NewPerson(emoji = "🌻", nickname = "Anna"))
                val anna = phone.state.value as SessionState.Connected
                val offer =
                    anna.commands.members.createLinkCode(
                        anna.account.userId,
                        Clock.System.now(),
                        kotlin.random.Random,
                    )
                val upload = assertIs<SyncOutcome.Completed>(anna.coordinator.sync(SyncTrigger.MANUAL))
                assertIs<SyncResult.Success>(upload.result)

                val laptop = sessionManager()
                assertEquals(PersonLookup.NotFound, laptop.findPerson(account, folder, "AAAAAA"))
                val found = laptop.findPerson(account, folder, offer.code, expectedUser = anna.account.userId)
                assertEquals(
                    PersonLookup.Found(
                        io.github.tfar.tohoop.core.model
                            .PersonLabel(anna.account.userId, "Anna", "🌻", null),
                    ),
                    found,
                )
                assertEquals(setOf("🌻"), laptop.usedAvatars(account, folder))
                laptop.connect(account, folder, JoinAs.ExistingPerson(anna.account.userId))
                val joined = laptop.state.value as SessionState.Connected
                joined.coordinator.sync(SyncTrigger.MANUAL)

                val view = joined.coordinator.view.value
                assertEquals(anna.account.userId, joined.account.userId)
                assertEquals("Anna", view.users.getValue(anna.account.userId).nickname)
                assertEquals(2, view.devices.values.count { it.userId == anna.account.userId })
                assertEquals(null, view.linkOffers[anna.account.userId], "the code is used up")
            } finally {
                http.request(RepositorySetup.folderUrl(account.filesRoot, folder)) {
                    method = HttpMethod.Delete
                    basicAuth(user, password)
                }
            }
        }

    @Test
    fun nameAndDescriptionReachTheOtherDevice() =
        runTest {
            try {
                assertIs<RemoteResult.Ok<Unit>>(setup.createFolder(account, folder))
                assertIs<RemoteResult.Ok<*>>(setup.createRepository(account, folder))
                val phone = sessionManager()
                phone.connect(account, folder, JoinAs.NewPerson(emoji = "🌻"))
                val laptop = sessionManager()
                laptop.connect(account, folder, JoinAs.NewPerson(emoji = "🦊"))

                // ADR-0031: one device writes both; the other reads them with the If-Match write in between.
                assertEquals(true, phone.folders.describeFolder("Familie Müller", "Einkauf und Haushalt"))
                laptop.folders.refreshFolderNames()
                val seen = laptop.folderList.value.single()
                assertEquals("Familie Müller" to "Einkauf und Haushalt", seen.name to seen.description)

                assertEquals(true, laptop.folders.describeFolder("Familie Müller", " "))
                phone.folders.refreshFolderNames()
                assertEquals(
                    null,
                    phone.folderList.value
                        .single()
                        .description,
                    "a blank description is removed",
                )
            } finally {
                http.request(RepositorySetup.folderUrl(account.filesRoot, folder)) {
                    method = HttpMethod.Delete
                    basicAuth(user, password)
                }
            }
        }

    /** A session manager with its own in-memory database and stores, like a separate device. */
    private fun sessionManager(): SessionManager {
        val driver =
            app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver(
                app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver.IN_MEMORY,
            )
        io.github.tfar.tohoop.core.data.db.TohoopDatabase.Schema
            .create(driver)
        val accounts =
            AccountStore.InMemory()
        val secrets = mutableMapOf<String, String>()
        val credentials =
            object : CredentialStore {
                override suspend fun save(
                    key: String,
                    secret: String,
                ) {
                    secrets[key] = secret
                }

                override suspend fun load(key: String): String? = secrets[key]

                override suspend fun delete(key: String) {
                    secrets.remove(key)
                }
            }
        return SessionManager(
            accounts,
            credentials,
            setup,
            FolderDatabases(driver = { driver }, deleteFile = {}),
            ZstdCompressor(),
            PowerState { false },
            PlatformInfo("Integration test"),
            Clock.System,
            kotlinx.coroutines.Dispatchers.IO,
            {
                kotlin.uuid.Uuid
                    .random()
                    .toString()
            },
            DeviceSettings.InMemory(),
            { _, _ -> },
            AttachmentPlatform({ AttachmentFiles.InMemory() }, { _, _, _ -> null }, kotlinx.coroutines.Dispatchers.IO),
        )
    }

    private companion object {
        fun requireEnv(name: String): String =
            checkNotNull(System.getenv(name)) { "Set $name. Run scripts/nextcloud-integration-test.sh." }
    }
}
