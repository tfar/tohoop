package io.github.tfar.tohoop.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration
import io.github.tfar.tohoop.core.data.db.TohoopDatabase
import io.github.tfar.tohoop.core.sync.Compressor
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import okio.Path.Companion.toPath
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import kotlin.time.Clock

/**
 * macOS bindings for [dataModule] in the native app (ADR-0033). The Swift app gives
 * [updateCrypto]: Ed25519 is in CryptoKit, which only Swift can call.
 *
 * Data lives in the same folder as in the JVM desktop app. The native app replaces it on
 * macOS, so lists, settings and accounts carry over.
 */
public fun macosDataModule(
    updateCrypto: UpdateCrypto,
    /** Where data lives. Tests and development builds give a separate folder. */
    dataDirectory: String = macosDataDirectory(),
    /**
     * Development runs only: credentials in a file in [dataDirectory], not in the keychain,
     * which asks after each rebuild of the unsigned debug app (AGENTS.md §3).
     */
    testCredentials: Boolean = false,
): Module =
    module {
        val dir = dataDirectory.also { SystemFileSystem.createDirectories(Path(it)) }
        single { HttpClient(Darwin) { installTimeouts() } }
        single {
            FolderDatabases(
                driver = { name ->
                    NativeSqliteDriver(TohoopDatabase.Schema, name, onConfiguration = { it.inDirectory(dir) })
                },
                deleteFile = { name -> SystemFileSystem.delete(Path(dir, name), mustExist = false) },
            )
        }
        single<AccountStore> { DataStoreAccountStore(preferences("$dir/account.preferences_pb")) }
        single<CredentialStore> {
            val keychain = KeychainCredentialStore(Dispatchers.IO)
            if (testCredentials) testCredentialStore("$dir/test-credentials.json", keychain) else keychain
        }
        single<ViewPreferences> { DataStoreViewPreferences(preferences("$dir/view.preferences_pb")) }
        single<DeviceSettings> { DataStoreDeviceSettings(preferences("$dir/device.preferences_pb")) }
        single { updateCrypto }
        single<DownloadFolder> { SystemDownloadFolder("$dir/updates") }
        single<Compressor> { ZstdCompressor() }
        // Attachment files per shared folder (ADR-0029), next to the database.
        single { AttachmentStorage { folder -> DirectoryAttachmentFiles("$dir/attachments/$folder") } }
        single<PowerState> { MacosPowerState() }
        // The native app has a menu bar extra in place of a tray icon (ADR-0025).
        single { PlatformInfo("macOS", macosVersion(), supportsTray = true) }
        single<Clock> { Clock.System }
        single<CoroutineDispatcher>(named(REPLICA_DISPATCHER)) { Dispatchers.IO.limitedParallelism(1) }
    }

private fun preferences(path: String) = PreferenceDataStoreFactory.createWithPath { path.toPath() }

/** `~/Library/Application Support/Tohoop`, as in the JVM desktop app. */
private fun macosDataDirectory(): String {
    val support =
        NSFileManager.defaultManager.URLsForDirectory(NSApplicationSupportDirectory, NSUserDomainMask).first() as NSURL
    return checkNotNull(support.path) { "No Application Support folder" } + "/Tohoop"
}

// NSOperatingSystemVersion is a C struct. Kotlin/Native marks C interop as experimental.
@OptIn(ExperimentalForeignApi::class)
private fun macosVersion(): String =
    NSProcessInfo.processInfo.operatingSystemVersion.useContents {
        if (patchVersion > 0) "$majorVersion.$minorVersion.$patchVersion" else "$majorVersion.$minorVersion"
    }

private fun DatabaseConfiguration.inDirectory(dir: String): DatabaseConfiguration =
    copy(extendedConfig = extendedConfig.copy(basePath = dir))
