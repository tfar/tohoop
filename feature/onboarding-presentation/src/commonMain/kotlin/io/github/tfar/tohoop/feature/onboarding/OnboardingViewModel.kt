package io.github.tfar.tohoop.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tfar.tohoop.core.data.FolderState
import io.github.tfar.tohoop.core.data.JoinAs
import io.github.tfar.tohoop.core.data.PersonLookup
import io.github.tfar.tohoop.core.data.RepositoryConnector
import io.github.tfar.tohoop.core.data.RepositorySetup
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.model.LinkCodes
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.sync.RemoteResult
import io.github.tfar.tohoop.core.webdav.LoginResult
import io.github.tfar.tohoop.core.webdav.LoginSession
import io.github.tfar.tohoop.core.webdav.NextcloudAccount
import io.github.tfar.tohoop.core.webdav.NextcloudLogin
import io.github.tfar.tohoop.core.webdav.ServerUrl
import io.github.tfar.tohoop.core.webdav.ServerUrlProblem
import io.github.tfar.tohoop.core.webdav.ServerUrlResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Opens a web page in the system browser. Platform modules provide it. */
public fun interface UrlOpener {
    public fun open(url: String)
}

/** Errors the onboarding shows. Each one has a localized message. */
public enum class OnboardingError {
    SERVER_EMPTY,
    SERVER_MALFORMED,
    SERVER_NOT_HTTPS,
    SERVER_CONTAINS_CREDENTIALS,
    NETWORK,

    /** The user refused the Android local network permission, which a home server needs. */
    LOCAL_NETWORK_DENIED,
    SERVER_REJECTED,
    LOGIN_TIMEOUT,
    FOLDER_UNAVAILABLE,
    FOLDER_NEWER_FORMAT,

    /** No avatar emoji chosen. The nickname is optional. */
    AVATAR_MISSING,
    SETUP_FAILED,
    CODE_INVALID,
    CODE_NOT_FOUND,
    CODE_EXPIRED,

    /** The scanned QR code belongs to another shared folder. */
    CODE_OTHER_FOLDER,
}

/** Immutable UI state of the onboarding (AGENTS.md §4.2). */
public sealed interface OnboardingUiState {
    /** An existing repository: new person or join an existing one (ADR-0015). */
    public data class ChoosePerson(
        val path: String,
        val repoId: String,
    ) : OnboardingUiState

    public data class JoinPerson(
        val path: String,
        val repoId: String,
        val code: String = "",
        /** Set from a scanned QR code: only this person may match. */
        val expectedUser: UserId? = null,
        val scanning: Boolean = false,
        val found: PersonLookup.Found? = null,
        val error: OnboardingError? = null,
        val busy: Boolean = false,
    ) : OnboardingUiState

    public data class EnterServer(
        val input: String = "",
        val error: OnboardingError? = null,
        val busy: Boolean = false,
    ) : OnboardingUiState

    public data class WaitingForLogin(
        val loginUrl: String,
        val error: OnboardingError? = null,
    ) : OnboardingUiState

    public data class PickFolder(
        /** Path relative to the files root. Empty for the root. */
        val path: String,
        val folders: List<String>,
        val newFolderName: String = "",
        val error: OnboardingError? = null,
        val busy: Boolean = false,
    ) : OnboardingUiState

    /** The new person's avatar emoji (required) and nickname (optional, shown on hover). */
    public data class EnterProfile(
        val path: String,
        val createsRepository: Boolean,
        val emoji: String? = null,
        val nickname: String = "",
        /** Avatars of the people already in the folder. Each person has their own. */
        val taken: Set<String> = emptySet(),
        val error: OnboardingError? = null,
        val busy: Boolean = false,
    ) : OnboardingUiState
}

/**
 * Connects the app to a shared Nextcloud folder (ADR-0008): server address, browser login,
 * folder choice, avatar and nickname. On success [SessionManager] reports a connected session.
 * Events are grouped per step: [server], [folder], [join] and [profile].
 */
public class OnboardingViewModel(
    private val login: NextcloudLogin,
    private val setup: RepositorySetup,
    private val connector: RepositoryConnector,
    private val urlOpener: UrlOpener,
    private val pollInterval: Duration = 2.seconds,
    private val loginTimeout: Duration = 20.minutes,
) : ViewModel() {
    private val stateFlow = MutableStateFlow<OnboardingUiState>(OnboardingUiState.EnterServer())
    public val state: StateFlow<OnboardingUiState> = stateFlow.asStateFlow()

    private var account: NextcloudAccount? = null

    public val server: ServerEvents = ServerEvents()
    public val folder: FolderEvents = FolderEvents()
    public val profile: ProfileEvents = ProfileEvents()
    public val join: JoinEvents = JoinEvents()

    /** Server address and browser login. */
    public inner class ServerEvents internal constructor() {
        private var pollJob: Job? = null

        public fun onInputChange(input: String) {
            stateFlow.update { (it as? OnboardingUiState.EnterServer)?.copy(input = input, error = null) ?: it }
        }

        public fun onSubmit() {
            val current = stateFlow.value as? OnboardingUiState.EnterServer ?: return
            when (val parsed = ServerUrl.parse(current.input)) {
                is ServerUrlResult.Invalid -> {
                    stateFlow.value = current.copy(error = parsed.problem.toError())
                }

                is ServerUrlResult.Valid -> {
                    stateFlow.value = current.copy(busy = true, error = null)
                    viewModelScope.launch {
                        when (val started = login.start(parsed.url)) {
                            is LoginResult.Success -> {
                                beginPolling(started.value)
                            }

                            is LoginResult.NetworkError -> {
                                stateFlow.value =
                                    current.copy(error = OnboardingError.NETWORK)
                            }

                            else -> {
                                stateFlow.value = current.copy(error = OnboardingError.SERVER_REJECTED)
                            }
                        }
                    }
                }
            }
        }

        /**
         * The host of a valid address, so the screen can ask for the local network permission
         * before [onSubmit]. Null if the address is invalid: [onSubmit] then shows the problem.
         */
        public fun hostToCheck(): String? {
            val current = stateFlow.value as? OnboardingUiState.EnterServer ?: return null
            return (ServerUrl.parse(current.input) as? ServerUrlResult.Valid)?.url?.host
        }

        /** The user refused the local network permission. The server cannot be reached without it. */
        public fun onLocalNetworkDenied() {
            stateFlow.update {
                (it as? OnboardingUiState.EnterServer)?.copy(error = OnboardingError.LOCAL_NETWORK_DENIED, busy = false)
                    ?: it
            }
        }

        public fun onOpenLoginPageAgain() {
            (stateFlow.value as? OnboardingUiState.WaitingForLogin)?.let { urlOpener.open(it.loginUrl) }
        }

        public fun onCancelLogin() {
            pollJob?.cancel()
            stateFlow.value = OnboardingUiState.EnterServer()
        }

        private fun beginPolling(session: LoginSession) {
            stateFlow.value = OnboardingUiState.WaitingForLogin(session.loginUrl.toString())
            urlOpener.open(session.loginUrl.toString())
            pollJob?.cancel()
            pollJob = viewModelScope.launch { pollUntilDone(session)?.let { stateFlow.value = it } }
        }

        /** Returns the next state on failure, or null after a successful login. */
        private suspend fun pollUntilDone(session: LoginSession): OnboardingUiState? {
            var waited = Duration.ZERO
            var result: LoginResult<NextcloudAccount> = LoginResult.Pending
            // Network errors count as "not yet": the phone may switch networks during the login.
            while (waited < loginTimeout && (result == LoginResult.Pending || result is LoginResult.NetworkError)) {
                delay(pollInterval)
                waited += pollInterval
                result = login.poll(session)
            }
            return when (result) {
                is LoginResult.Success -> {
                    account = result.value
                    folder.show("")
                    null
                }

                is LoginResult.Rejected -> {
                    OnboardingUiState.EnterServer(error = OnboardingError.SERVER_REJECTED)
                }

                else -> {
                    OnboardingUiState.EnterServer(error = OnboardingError.LOGIN_TIMEOUT)
                }
            }
        }
    }

    /** Folder browsing and choice. */
    public inner class FolderEvents internal constructor() {
        public fun onOpen(name: String) {
            val current = stateFlow.value as? OnboardingUiState.PickFolder ?: return
            show(join(current.path, name))
        }

        public fun onUp() {
            val current = stateFlow.value as? OnboardingUiState.PickFolder ?: return
            show(current.path.substringBeforeLast('/', ""))
        }

        public fun onNewNameChange(name: String) {
            stateFlow.update { (it as? OnboardingUiState.PickFolder)?.copy(newFolderName = name, error = null) ?: it }
        }

        public fun onCreate() {
            val current = stateFlow.value as? OnboardingUiState.PickFolder
            val name = current?.newFolderName?.trim()?.takeIf { it.isNotEmpty() && '/' !in it }
            val account = account
            if (current == null || name == null || account == null) return
            stateFlow.value = current.copy(busy = true)
            viewModelScope.launch {
                val path = join(current.path, name)
                when (setup.createFolder(account, path)) {
                    is RemoteResult.Ok -> show(path)
                    else -> stateFlow.value = current.copy(busy = false, error = OnboardingError.FOLDER_UNAVAILABLE)
                }
            }
        }

        public fun onUse() {
            val current = stateFlow.value as? OnboardingUiState.PickFolder
            val account = account
            if (current == null || account == null) return
            stateFlow.value = current.copy(busy = true, error = null)
            viewModelScope.launch {
                stateFlow.value =
                    when (val folder = setup.inspect(account, current.path)) {
                        FolderState.NotARepository -> {
                            OnboardingUiState.EnterProfile(
                                current.path,
                                createsRepository = true,
                            )
                        }

                        is FolderState.Repository -> {
                            OnboardingUiState.ChoosePerson(current.path, folder.marker.repoId)
                        }

                        is FolderState.NewerFormat -> {
                            current.copy(
                                busy = false,
                                error = OnboardingError.FOLDER_NEWER_FORMAT,
                            )
                        }

                        is FolderState.Unavailable -> {
                            current.copy(
                                busy = false,
                                error = OnboardingError.FOLDER_UNAVAILABLE,
                            )
                        }
                    }
            }
        }

        internal fun show(path: String) {
            val account = account ?: return
            val previous = stateFlow.value as? OnboardingUiState.PickFolder
            stateFlow.value = OnboardingUiState.PickFolder(path, previous?.folders.orEmpty(), busy = true)
            viewModelScope.launch {
                stateFlow.value =
                    when (val result = setup.listFolders(account, path)) {
                        is RemoteResult.Ok -> {
                            OnboardingUiState.PickFolder(path, result.value)
                        }

                        else -> {
                            OnboardingUiState.PickFolder(
                                path,
                                emptyList(),
                                error = OnboardingError.FOLDER_UNAVAILABLE,
                            )
                        }
                    }
            }
        }
    }

    /** New person or join an existing one with a code or QR code (ADR-0015). */
    public inner class JoinEvents internal constructor() {
        public fun onNewPerson() {
            val current = stateFlow.value as? OnboardingUiState.ChoosePerson ?: return
            stateFlow.value = OnboardingUiState.EnterProfile(current.path, createsRepository = false)
            profile.loadTaken(current.path)
        }

        public fun onExistingPerson() {
            val current = stateFlow.value as? OnboardingUiState.ChoosePerson ?: return
            stateFlow.value = OnboardingUiState.JoinPerson(current.path, current.repoId)
        }

        public fun onCodeChange(code: String) {
            stateFlow.update {
                (it as? OnboardingUiState.JoinPerson)?.copy(
                    code = code,
                    expectedUser = null,
                    found = null,
                    error = null,
                )
                    ?: it
            }
        }

        public fun onStartScan() {
            stateFlow.update { (it as? OnboardingUiState.JoinPerson)?.copy(scanning = true, error = null) ?: it }
        }

        public fun onCancelScan() {
            stateFlow.update { (it as? OnboardingUiState.JoinPerson)?.copy(scanning = false) ?: it }
        }

        /** A scanned QR code: it must be a Tohoop link for this folder. */
        public fun onScanned(text: String) {
            val current = stateFlow.value as? OnboardingUiState.JoinPerson ?: return
            val request = LinkCodes.parseUri(text)
            stateFlow.value =
                when {
                    request == null -> {
                        current.copy(scanning = false, error = OnboardingError.CODE_INVALID)
                    }

                    request.repoId != current.repoId -> {
                        current.copy(
                            scanning = false,
                            error = OnboardingError.CODE_OTHER_FOLDER,
                        )
                    }

                    else -> {
                        current.copy(scanning = false, code = request.code, expectedUser = request.user)
                    }
                }
            if (request != null && request.repoId == current.repoId) onFind()
        }

        public fun onFind() {
            val current = stateFlow.value as? OnboardingUiState.JoinPerson
            val account = account
            if (current == null || account == null) return
            val code = LinkCodes.normalize(current.code)
            if (code == null) {
                stateFlow.value = current.copy(error = OnboardingError.CODE_INVALID)
                return
            }
            stateFlow.value = current.copy(busy = true, error = null, found = null)
            viewModelScope.launch {
                val lookup = connector.findPerson(account, current.path, code, current.expectedUser)
                stateFlow.value =
                    when (lookup) {
                        is PersonLookup.Found -> current.copy(busy = false, found = lookup)
                        PersonLookup.NotFound -> current.copy(busy = false, error = OnboardingError.CODE_NOT_FOUND)
                        PersonLookup.Expired -> current.copy(busy = false, error = OnboardingError.CODE_EXPIRED)
                        is PersonLookup.Unavailable -> current.copy(busy = false, error = OnboardingError.NETWORK)
                    }
            }
        }

        public fun onConfirm() {
            val current = stateFlow.value as? OnboardingUiState.JoinPerson
            val found = current?.found
            val account = account
            if (current == null || found == null || account == null) return
            stateFlow.value = current.copy(busy = true)
            viewModelScope.launch { connector.connect(account, current.path, JoinAs.ExistingPerson(found.person.id)) }
        }
    }

    /** Avatar, nickname and the final setup. */
    public inner class ProfileEvents internal constructor() {
        public fun onEmoji(emoji: String) {
            stateFlow.update { state ->
                (state as? OnboardingUiState.EnterProfile)
                    ?.takeIf { emoji !in it.taken }
                    ?.copy(emoji = emoji, error = null) ?: state
            }
        }

        public fun onNicknameChange(nickname: String) {
            stateFlow.update { (it as? OnboardingUiState.EnterProfile)?.copy(nickname = nickname) ?: it }
        }

        /** Reads the avatars in use. A chosen avatar that turns out to be taken is cleared. */
        internal fun loadTaken(path: String) {
            val account = account ?: return
            viewModelScope.launch {
                val taken = connector.usedAvatars(account, path)
                stateFlow.update { state ->
                    (state as? OnboardingUiState.EnterProfile)?.let {
                        it.copy(taken = taken, emoji = it.emoji?.takeIf { emoji -> emoji !in taken })
                    } ?: state
                }
            }
        }

        public fun onFinish() {
            val current = stateFlow.value as? OnboardingUiState.EnterProfile
            val account = account
            if (current == null || account == null) return
            val emoji = current.emoji
            val nickname = current.nickname.trim().takeIf { it.isNotEmpty() }
            if (emoji == null) {
                stateFlow.value = current.copy(error = OnboardingError.AVATAR_MISSING)
            } else {
                stateFlow.value = current.copy(busy = true, error = null)
                viewModelScope.launch {
                    val ready =
                        !current.createsRepository ||
                            setup.createRepository(account, current.path, folderName(current.path)) is RemoteResult.Ok
                    if (ready) {
                        connector.connect(account, current.path, JoinAs.NewPerson(emoji, nickname))
                    } else {
                        stateFlow.value = current.copy(busy = false, error = OnboardingError.SETUP_FAILED)
                    }
                }
            }
        }
    }

    private fun join(
        parent: String,
        name: String,
    ) = if (parent.isEmpty()) name else "$parent/$name"
}

private fun ServerUrlProblem.toError() =
    when (this) {
        ServerUrlProblem.EMPTY -> OnboardingError.SERVER_EMPTY
        ServerUrlProblem.MALFORMED -> OnboardingError.SERVER_MALFORMED
        ServerUrlProblem.NOT_HTTPS -> OnboardingError.SERVER_NOT_HTTPS
        ServerUrlProblem.CONTAINS_CREDENTIALS -> OnboardingError.SERVER_CONTAINS_CREDENTIALS
    }

/** The first shared name of a new folder (ADR-0018): the last part of its path. */
internal fun folderName(path: String): String? = path.trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() }
