package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.FolderLook
import io.github.tfar.tohoop.core.model.FolderLooks
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.Compressor
import io.github.tfar.tohoop.core.sync.RemoteResult
import io.github.tfar.tohoop.core.webdav.NextcloudAccount
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** The state of this install's connection to a repository. */
public sealed interface SessionState {
    /** Not checked yet. */
    public data object Loading : SessionState

    /** No repository is connected. Show the onboarding. */
    public data object NotConnected : SessionState

    public data class Connected(
        val account: AccountSettings,
        val coordinator: SyncCoordinator,
        /** Typed changes. Feature code uses them instead of raw operations. */
        val commands: RepositoryCommands,
        /** Files attached to tasks (ADR-0029). */
        val attachments: AttachmentStore,
        /** The folder's files on the server, for the statistics (ADR-0034). */
        val files: FolderFiles = FolderFiles.None,
    ) : SessionState

    /** Account settings exist, but the app password is missing from the credential store. */
    public data class CredentialsMissing(
        val account: AccountSettings,
    ) : SessionState

    /** The user adds one more shared folder; the others stay connected (ADR-0017). */
    public data object AddingFolder : SessionState
}

/** A shared folder in the folder switcher (ADR-0017). */
public data class FolderInfo(
    val localId: String,
    val name: String,
    val active: Boolean,
    /** Shared description (ADR-0031), or null. */
    val description: String? = null,
    /** Server host and path, to tell folders with the same name apart (ADR-0031). */
    val location: String = "",
    /** The folder's mark in the merged overview (ADR-0032): shared, or picked by the app. */
    val look: FolderLook = FolderLooks.resolve(listOf(null)).single(),
    /** True when [look] is shared in `tohoop.json`, false when the app picked it. */
    val lookChosen: Boolean = false,
)

/** How this install joins a repository (ADR-0015). */
public sealed interface JoinAs {
    /** A new person with this avatar emoji and an optional nickname. */
    public data class NewPerson(
        val emoji: String,
        val nickname: String? = null,
    ) : JoinAs

    /** An existing person, found by link code ([RepositoryConnector.findPerson]). */
    public data class ExistingPerson(
        val user: UserId,
    ) : JoinAs
}

/** Result of looking up a link code in a repository. */
public sealed interface PersonLookup {
    public data class Found(
        val person: PersonLabel,
    ) : PersonLookup

    /** No person has this code. The other device may not have synced yet. */
    public data object NotFound : PersonLookup

    public data object Expired : PersonLookup

    public data class Unavailable(
        val message: String,
    ) : PersonLookup
}

/** Connects this install to a repository. [SessionManager] implements it; tests use a fake. */
public interface RepositoryConnector {
    public suspend fun connect(
        account: NextcloudAccount,
        path: String,
        joinAs: JoinAs,
    )

    /** Finds the person with link [code] (and [expectedUser], from a QR code) in the repository at [path]. */
    public suspend fun findPerson(
        account: NextcloudAccount,
        path: String,
        code: String,
        expectedUser: UserId? = null,
    ): PersonLookup

    /** The avatar emojis that people in the repository at [path] use. Empty if it cannot be read. */
    public suspend fun usedAvatars(
        account: NextcloudAccount,
        path: String,
    ): Set<String>
}

/** Reads and changes the shared name (ADR-0018) and description (ADR-0031) of the folders. */
public interface FolderNaming {
    /** Reads name and description of every connected folder from the server. Offline: keeps the cache. */
    public suspend fun refreshFolderNames()

    /**
     * Sets the shared name and description of the shown folder for everyone in it. A blank
     * [description] removes it. Returns false if the server refused or is offline.
     */
    public suspend fun describeFolder(
        name: String,
        description: String?,
        look: FolderLook? = null,
    ): Boolean
}

/**
 * Opens the shared folders of this install and keeps one [SyncCoordinator] per folder
 * (ADR-0017). [state] is the folder that the UI shows. Use it as a singleton.
 */
public class SessionManager internal constructor(
    private val accounts: AccountStore,
    private val credentials: CredentialStore,
    private val setup: RepositorySetup,
    private val databases: FolderDatabases,
    compressor: Compressor,
    power: PowerState,
    private val platform: PlatformInfo,
    clock: Clock,
    replicaDispatcher: CoroutineDispatcher,
    ids: IdGenerator,
    settings: DeviceSettings,
    uploads: FolderUploadScheduler,
    attachments: AttachmentPlatform,
) : RepositoryConnector {
    private val mutex = Mutex()
    private val stateFlow = MutableStateFlow<SessionState>(SessionState.Loading)
    private val folderFlow = MutableStateFlow<List<FolderInfo>>(emptyList())
    private val factory =
        SessionFactory(setup, compressor, power, clock, replicaDispatcher, ids, settings, uploads, attachments)
    private val reader = FolderReader(setup, compressor, clock)

    // Guarded by mutex.
    private val known = mutableListOf<AccountSettings>()
    private val open = mutableMapOf<String, SessionState.Connected>()
    private var activeId: String? = null
    private var adding = false
    private var loaded = false

    /** The folder that the UI shows. */
    public val state: StateFlow<SessionState> = stateFlow.asStateFlow()

    /** All folders, for the switcher. */
    public val folderList: StateFlow<List<FolderInfo>> = folderFlow.asStateFlow()

    /** Switch, add, remove and rename folders. */
    public val folders: FolderEvents = FolderEvents()

    /** Loads the saved folders. Call on app start; safe to call again. Returns the shown state. */
    public suspend fun open(): SessionState =
        mutex.withLock {
            if (!loaded) load()
            stateFlow.value
        }

    /** All connected folders, for sync and the combined daily summary. */
    public suspend fun allSessions(): List<SessionState.Connected> =
        mutex.withLock {
            if (!loaded) load()
            open.values.toList()
        }

    /**
     * Connects this install to one more shared folder at [path] and registers this device as
     * [joinAs]. The folder becomes the shown one. The repository must exist (see [RepositorySetup]).
     */
    override suspend fun connect(
        account: NextcloudAccount,
        path: String,
        joinAs: JoinAs,
    ): Unit =
        mutex.withLock {
            if (!loaded) load()
            val user = (joinAs as? JoinAs.ExistingPerson)?.user ?: UserId("usr-" + Uuid.random())
            val marker = (setup.inspect(account, path) as? FolderState.Repository)?.marker
            val settings =
                AccountSettings(
                    serverUrl = account.server.toString(),
                    loginName = account.credentials.loginName,
                    repositoryPath = path,
                    userId = user,
                    deviceId = DeviceId("dev-" + Uuid.random()),
                    repoId = marker?.repoId,
                    repoName = marker?.name,
                    repoDescription = marker?.description,
                    repoLook = marker?.look,
                    localId =
                        if (known.none {
                                it.localId == AccountSettings.MAIN_FOLDER
                            }
                        ) {
                            AccountSettings.MAIN_FOLDER
                        } else {
                            Uuid.random().toString()
                        },
                )
            credentials.save(settings.credentialKey, account.credentials.password)
            accounts.save(settings)
            accounts.setActive(settings.localId)
            val session = factory.open(settings, account.credentials.password, databases.open(settings.localId))
            register(session.commands.members, settings, joinAs)
            known += settings
            open[settings.localId] = session
            activeId = settings.localId
            adding = false
            publish()
        }

    override suspend fun findPerson(
        account: NextcloudAccount,
        path: String,
        code: String,
        expectedUser: UserId?,
    ): PersonLookup = reader.findPerson(account, path, code, expectedUser)

    override suspend fun usedAvatars(
        account: NextcloudAccount,
        path: String,
    ): Set<String> = reader.usedAvatars(account, path)

    private suspend fun register(
        members: MemberCommands,
        settings: AccountSettings,
        joinAs: JoinAs,
    ) {
        when (joinAs) {
            is JoinAs.NewPerson -> {
                members.register(
                    settings.userId,
                    settings.deviceId,
                    Profile(joinAs.nickname, joinAs.emoji),
                    platform.name,
                )
            }

            is JoinAs.ExistingPerson -> {
                // Never overwrite the person's profile; only add this device and use up the code.
                members.registerDevice(settings.userId, settings.deviceId, platform.name)
                members.clearLinkCode(settings.userId)
            }
        }
    }

    private suspend fun load() {
        known += accounts.folders.first()
        known.forEach { folder ->
            val secret = credentials.load(folder.credentialKey) ?: return@forEach
            val settings = withRepoId(folder, secret)
            open[folder.localId] = factory.open(settings, secret, databases.open(folder.localId))
        }
        val stored = accounts.active.first()
        activeId = stored?.takeIf { id -> known.any { it.localId == id } } ?: known.firstOrNull()?.localId
        loaded = true
        publish()
    }

    private fun publish() {
        val active = known.firstOrNull { it.localId == activeId }
        stateFlow.value =
            when {
                adding -> SessionState.AddingFolder
                active == null -> SessionState.NotConnected
                else -> open[active.localId] ?: SessionState.CredentialsMissing(active)
            }
        folderFlow.value =
            known.map { open[it.localId]?.account ?: it }.let { accounts ->
                accounts.zip(FolderLooks.resolve(accounts.map { it.repoLook })) { account, look ->
                    FolderInfo(
                        account.localId,
                        account.displayName,
                        account.localId == activeId,
                        account.repoDescription,
                        account.location,
                        look,
                        lookChosen = account.repoLook != null,
                    )
                }
            }
    }

    /** Fills in the repository id for installs from before M5, once. Offline: try again next start. */
    private suspend fun withRepoId(
        settings: AccountSettings,
        secret: String,
    ): AccountSettings {
        if (settings.repoId != null) return settings
        val repoId =
            (
                setup.inspect(
                    settings.nextcloud(secret),
                    settings.repositoryPath,
                ) as? FolderState.Repository
            )?.marker?.repoId
        return settings.copy(repoId = repoId).also { if (repoId != null) accounts.save(it) }
    }

    /** Folder actions of the switcher (ADR-0017) and the shared name (ADR-0018). */
    public inner class FolderEvents internal constructor() : FolderNaming {
        public suspend fun switchTo(localId: String): Unit =
            mutex.withLock {
                if (known.none { it.localId == localId }) return@withLock
                activeId = localId
                adding = false
                accounts.setActive(localId)
                publish()
            }

        /** Shows the onboarding for one more folder. The connected folders keep syncing. */
        public suspend fun startAdding(): Unit = edit { adding = true }

        /** Leaves the onboarding of a new folder without adding one. */
        public suspend fun cancelAdding(): Unit = edit { adding = false }

        /** Removes the folder from this device: its database and app password. The server keeps the data. */
        public suspend fun remove(localId: String): Unit =
            mutex.withLock {
                val folder = known.firstOrNull { it.localId == localId } ?: return@withLock
                known.remove(folder)
                open.remove(localId)
                databases.delete(localId)
                credentials.delete(folder.credentialKey)
                accounts.remove(localId)
                if (activeId == localId) activeId = known.firstOrNull()?.localId
                activeId?.let { accounts.setActive(it) }
                publish()
            }

        override suspend fun refreshFolderNames() {
            val folders = mutex.withLock { known.toList() }
            for (folder in folders) {
                val secret = credentials.load(folder.credentialKey)
                val marker =
                    secret?.let {
                        (setup.inspect(folder.nextcloud(it), folder.repositoryPath) as? FolderState.Repository)?.marker
                    }
                if (marker != null) updateNaming(folder.localId, Shared(marker.name, marker.description, marker.look))
            }
        }

        override suspend fun describeFolder(
            name: String,
            description: String?,
            look: FolderLook?,
        ): Boolean {
            val session = stateFlow.value as? SessionState.Connected ?: return false
            val secret = credentials.load(session.account.credentialKey)
            val text = description?.trim()?.takeIf { it.isNotEmpty() }
            val written =
                secret != null &&
                    setup.describe(
                        session.account.nextcloud(secret),
                        session.account.repositoryPath,
                        name,
                        text,
                        look,
                    ) is RemoteResult.Ok
            if (written) {
                updateNaming(
                    session.account.localId,
                    Shared(
                        name.trim(),
                        text,
                        look ?: session.account.repoLook,
                    ),
                )
            }
            return written
        }

        /** Caches the shared values of the folder [localId] in its settings and the open session. */
        private suspend fun updateNaming(
            localId: String,
            shared: Shared,
        ) {
            val changed =
                mutex.withLock {
                    val stored = known.firstOrNull { it.localId == localId }
                    if (stored == null || shared.matches(stored)) {
                        null
                    } else {
                        val account = shared.applyTo(stored)
                        // A loop, not replaceAll: replaceAll is JVM-only (ADR-0033).
                        for (i in known.indices) if (known[i].localId == localId) known[i] = account
                        open[localId]?.let {
                            open[localId] =
                                it.copy(account = shared.applyTo(it.account))
                        }
                        publish()
                        account
                    }
                }
            changed?.let { accounts.save(it) }
        }

        private suspend fun edit(change: () -> Unit) =
            mutex.withLock {
                change()
                publish()
            }
    }
}

/** The shared values of a folder from `tohoop.json` (ADR-0018, ADR-0031, ADR-0032). */
private class Shared(
    val name: String?,
    val description: String?,
    val look: FolderLook?,
) {
    fun matches(account: AccountSettings): Boolean =
        account.repoName == name && account.repoDescription == description && account.repoLook == look

    fun applyTo(account: AccountSettings): AccountSettings =
        account.copy(repoName = name, repoDescription = description, repoLook = look)
}
