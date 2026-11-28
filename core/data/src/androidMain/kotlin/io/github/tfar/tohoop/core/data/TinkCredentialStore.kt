package io.github.tfar.tohoop.core.data

import android.content.Context
import android.util.Base64
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.security.GeneralSecurityException

/**
 * Encrypts secrets with Tink AES-256-GCM. The Tink keyset is encrypted with a key in the
 * Android Keystore (AGENTS.md §7.4). Ciphertexts are stored in DataStore.
 */
internal class TinkCredentialStore(
    private val context: Context,
    private val store: DataStore<Preferences>,
    private val ioDispatcher: CoroutineDispatcher,
) : CredentialStore {
    private val aead: Aead by lazy {
        AeadConfig.register()
        AndroidKeysetManager
            .Builder()
            .withSharedPref(context, KEYSET_NAME, KEYSET_PREFERENCES)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    override suspend fun save(
        key: String,
        secret: String,
    ) {
        val encrypted = withContext(ioDispatcher) { aead.encrypt(secret.encodeToByteArray(), key.encodeToByteArray()) }
        store.edit { it[stringPreferencesKey(key)] = Base64.encodeToString(encrypted, Base64.NO_WRAP) }
    }

    override suspend fun load(key: String): String? {
        val encoded = store.data.first()[stringPreferencesKey(key)] ?: return null
        return withContext(ioDispatcher) {
            try {
                // The key name is the associated data, so a ciphertext cannot be moved to another key.
                aead.decrypt(Base64.decode(encoded, Base64.NO_WRAP), key.encodeToByteArray()).decodeToString()
            } catch (e: GeneralSecurityException) {
                // For example after a device change: the Keystore key is gone. Ask for a new login.
                Log.w(TAG, "Stored credential cannot be decrypted: ${e::class.java.simpleName}")
                null
            }
        }
    }

    override suspend fun delete(key: String) {
        store.edit { it.remove(stringPreferencesKey(key)) }
    }

    private companion object {
        const val TAG = "TinkCredentialStore"
        const val KEYSET_NAME = "tohoop_credentials_keyset"
        const val KEYSET_PREFERENCES = "tohoop_credentials_keyset_prefs"
        const val MASTER_KEY_URI = "android-keystore://tohoop_credentials_master_key"
    }
}
