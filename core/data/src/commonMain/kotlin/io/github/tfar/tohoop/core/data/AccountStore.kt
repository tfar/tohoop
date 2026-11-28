package io.github.tfar.tohoop.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.tfar.tohoop.core.model.DeviceId
import io.github.tfar.tohoop.core.model.UserId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** The connected repository of this install (ADR-0008: one repository per install). */
public data class AccountSettings(
    val serverUrl: String,
    val loginName: String,
    /** Repository folder, relative to the account's WebDAV files root. */
    val repositoryPath: String,
    val userId: UserId,
    val deviceId: DeviceId,
) {
    /** Key of the app password in the [CredentialStore]. */
    val credentialKey: String get() = "$serverUrl|$loginName"
}

public interface AccountStore {
    public val account: Flow<AccountSettings?>

    public suspend fun current(): AccountSettings? = account.first()

    public suspend fun save(settings: AccountSettings)

    public suspend fun clear()
}

internal class DataStoreAccountStore(
    private val store: DataStore<Preferences>,
) : AccountStore {
    override val account: Flow<AccountSettings?> =
        store.data.map { prefs ->
            // All five values or no account: a partly written record counts as none.
            val server = prefs[SERVER] ?: return@map null
            val login = prefs[LOGIN] ?: return@map null
            val path = prefs[PATH] ?: return@map null
            val user = prefs[USER] ?: return@map null
            val device = prefs[DEVICE] ?: return@map null
            AccountSettings(server, login, path, UserId(user), DeviceId(device))
        }

    override suspend fun save(settings: AccountSettings) {
        store.edit {
            it[SERVER] = settings.serverUrl
            it[LOGIN] = settings.loginName
            it[PATH] = settings.repositoryPath
            it[USER] = settings.userId.value
            it[DEVICE] = settings.deviceId.value
        }
    }

    override suspend fun clear() {
        store.edit { prefs -> KEYS.forEach { prefs.remove(it) } }
    }

    private companion object {
        val SERVER = stringPreferencesKey("server_url")
        val LOGIN = stringPreferencesKey("login_name")
        val PATH = stringPreferencesKey("repository_path")
        val USER = stringPreferencesKey("user_id")
        val DEVICE = stringPreferencesKey("device_id")
        val KEYS = listOf(SERVER, LOGIN, PATH, USER, DEVICE)
    }
}
