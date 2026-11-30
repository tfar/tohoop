package io.github.tfar.tohoop.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.FolderLook
import io.github.tfar.tohoop.core.model.FolderPattern
import io.github.tfar.tohoop.core.model.UserId
import io.ktor.http.Url
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** One shared folder that this install is connected to (ADR-0017). */
public data class AccountSettings(
    val serverUrl: String,
    val loginName: String,
    /** Repository folder, relative to the account's WebDAV files root. */
    val repositoryPath: String,
    val userId: UserId,
    val deviceId: DeviceId,
    /** Id from `tohoop.json`. Null for installs from before M5 until it is fetched once. */
    val repoId: String? = null,
    /** Shared folder name from `tohoop.json` (ADR-0018), cached. Null if the folder has none. */
    val repoName: String? = null,
    /** Local id of the folder on this device. The first folder is [MAIN_FOLDER]. */
    val localId: String = MAIN_FOLDER,
    /** Shared folder description from `tohoop.json` (ADR-0031), cached. Null if the folder has none. */
    val repoDescription: String? = null,
    /** Shared look from `tohoop.json` (ADR-0032), cached. Null: the app picks one. */
    val repoLook: FolderLook? = null,
) {
    /**
     * Key of the app password in the [CredentialStore]. Each folder has its own login (ADR-0017);
     * the first folder keeps the key of installs from before several folders.
     */
    val credentialKey: String
        get() = if (localId == MAIN_FOLDER) "$serverUrl|$loginName" else "$serverUrl|$loginName|$localId"

    /**
     * The shared name, else the last part of the folder path, else (for the root folder of an
     * account) the server host. Never empty: it is the title of the lists screen.
     */
    val displayName: String
        get() =
            repoName?.takeIf { it.isNotBlank() }
                ?: repositoryPath.trimEnd('/').substringAfterLast('/').ifBlank { Url(serverUrl).host }

    /** Server host and folder path, for example "cloud.example.org · /Tohoop" (ADR-0031). */
    val location: String
        get() = "${Url(serverUrl).host} · /${repositoryPath.trim('/')}"

    public companion object {
        /** Local id of the first folder. Its database is `tohoop.db`, as before several folders. */
        public const val MAIN_FOLDER: String = "main"
    }
}

/** The shared folders of this install and the one the UI shows (ADR-0017). */
public interface AccountStore {
    /** All folders, the first one first. */
    public val folders: Flow<List<AccountSettings>>

    /** Local id of the folder that the UI shows. Null or unknown means the first folder. */
    public val active: Flow<String?>

    /** Adds the folder, or replaces the one with the same local id. */
    public suspend fun save(settings: AccountSettings)

    public suspend fun remove(localId: String)

    public suspend fun setActive(localId: String)

    /** Keeps everything in memory. For tests and previews. */
    public class InMemory(
        folders: List<AccountSettings> = emptyList(),
    ) : AccountStore {
        override val folders: MutableStateFlow<List<AccountSettings>> = MutableStateFlow(folders)
        override val active: MutableStateFlow<String?> = MutableStateFlow(null)

        override suspend fun save(settings: AccountSettings) {
            folders.update { list -> list.upsert(settings) }
        }

        override suspend fun remove(localId: String) {
            folders.update { list -> list.filterNot { it.localId == localId } }
        }

        override suspend fun setActive(localId: String) {
            active.value = localId
        }
    }
}

internal fun List<AccountSettings>.upsert(settings: AccountSettings): List<AccountSettings> =
    if (any { it.localId == settings.localId }) {
        map {
            if (it.localId ==
                settings.localId
            ) {
                settings
            } else {
                it
            }
        }
    } else {
        this + settings
    }

/**
 * The first folder keeps the keys of installs from before several folders. More folders are a
 * JSON list in one key.
 */
internal class DataStoreAccountStore(
    private val store: DataStore<Preferences>,
) : AccountStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val listSerializer = ListSerializer(FolderDto.serializer())

    override val folders: Flow<List<AccountSettings>> =
        store.data.map { prefs -> listOfNotNull(main(prefs)) + extras(prefs).map { it.toSettings() } }

    override val active: Flow<String?> = store.data.map { it[ACTIVE] }

    override suspend fun save(settings: AccountSettings) {
        store.edit { prefs ->
            if (settings.localId == AccountSettings.MAIN_FOLDER) {
                prefs.writeMain(settings)
            } else {
                val extras = extras(prefs).map { it.toSettings() }.upsert(settings).map(FolderDto::of)
                prefs[EXTRAS] = json.encodeToString(listSerializer, extras)
            }
        }
    }

    override suspend fun remove(localId: String) {
        store.edit { prefs ->
            if (localId == AccountSettings.MAIN_FOLDER) {
                MAIN_KEYS.forEach { prefs.remove(it) }
            } else {
                prefs[EXTRAS] = json.encodeToString(listSerializer, extras(prefs).filterNot { it.localId == localId })
            }
            if (prefs[ACTIVE] == localId) prefs.remove(ACTIVE)
        }
    }

    override suspend fun setActive(localId: String) {
        store.edit { it[ACTIVE] = localId }
    }

    /** All five values or no folder: a partly written record counts as none. */
    private fun main(prefs: Preferences): AccountSettings? {
        val values = listOf(SERVER, LOGIN, PATH, USER, DEVICE).associateWith { prefs[it] }
        if (values.values.any { it == null }) return null
        val value = { key: Preferences.Key<String> -> checkNotNull(values[key]) }
        return AccountSettings(
            value(SERVER),
            value(LOGIN),
            value(PATH),
            UserId(value(USER)),
            DeviceId(value(DEVICE)),
            prefs[REPO],
            prefs[REPO_NAME],
            repoDescription = prefs[REPO_DESCRIPTION],
            repoLook = look(prefs[REPO_COLOR], prefs[REPO_PATTERN]),
        )
    }

    private fun MutablePreferences.writeMain(settings: AccountSettings) {
        this[SERVER] = settings.serverUrl
        this[LOGIN] = settings.loginName
        this[PATH] = settings.repositoryPath
        this[USER] = settings.userId.value
        this[DEVICE] = settings.deviceId.value
        settings.repoId?.let { this[REPO] = it }
        if (settings.repoName != null) this[REPO_NAME] = settings.repoName else remove(REPO_NAME)
        if (settings.repoDescription !=
            null
        ) {
            this[REPO_DESCRIPTION] = settings.repoDescription
        } else {
            remove(REPO_DESCRIPTION)
        }
        writeLook(settings.repoLook)
    }

    private fun MutablePreferences.writeLook(look: FolderLook?) {
        if (look != null) {
            this[REPO_COLOR] = look.color.key
            this[REPO_PATTERN] = look.pattern.wire
        } else {
            remove(REPO_COLOR)
            remove(REPO_PATTERN)
        }
    }

    private fun extras(prefs: Preferences): List<FolderDto> =
        prefs[EXTRAS]
            ?.let {
                try {
                    json.decodeFromString(listSerializer, it)
                } catch (expected: SerializationException) {
                    emptyList()
                }
            }.orEmpty()

    @Serializable
    private data class FolderDto(
        val localId: String,
        val server: String,
        val login: String,
        val path: String,
        val user: String,
        val device: String,
        val repoId: String? = null,
        val repoName: String? = null,
        val repoDescription: String? = null,
        val repoColor: String? = null,
        val repoPattern: String? = null,
    ) {
        fun toSettings() =
            AccountSettings(
                server,
                login,
                path,
                UserId(user),
                DeviceId(device),
                repoId,
                repoName,
                localId,
                repoDescription,
                look(repoColor, repoPattern),
            )

        companion object {
            fun of(s: AccountSettings) =
                FolderDto(
                    s.localId,
                    s.serverUrl,
                    s.loginName,
                    s.repositoryPath,
                    s.userId.value,
                    s.deviceId.value,
                    s.repoId,
                    s.repoName,
                    s.repoDescription,
                    s.repoLook?.color?.key,
                    s.repoLook?.pattern?.wire,
                )
        }
    }

    private companion object {
        val SERVER = stringPreferencesKey("server_url")
        val LOGIN = stringPreferencesKey("login_name")
        val PATH = stringPreferencesKey("repository_path")
        val USER = stringPreferencesKey("user_id")
        val DEVICE = stringPreferencesKey("device_id")
        val REPO = stringPreferencesKey("repo_id")
        val REPO_NAME = stringPreferencesKey("repo_name")
        val REPO_DESCRIPTION = stringPreferencesKey("repo_description")
        val REPO_COLOR = stringPreferencesKey("repo_color")
        val REPO_PATTERN = stringPreferencesKey("repo_pattern")
        val EXTRAS = stringPreferencesKey("extra_folders")
        val ACTIVE = stringPreferencesKey("active_folder")
        val MAIN_KEYS =
            listOf(SERVER, LOGIN, PATH, USER, DEVICE, REPO, REPO_NAME, REPO_DESCRIPTION, REPO_COLOR, REPO_PATTERN)
    }
}

/** A cached look, or null when a part is missing or unknown. */
private fun look(
    color: String?,
    pattern: String?,
): FolderLook? {
    val shape = FolderPattern.fromWire(pattern)
    return if (color.isNullOrBlank() || shape == null) null else FolderLook(ColorToken(color), shape)
}
