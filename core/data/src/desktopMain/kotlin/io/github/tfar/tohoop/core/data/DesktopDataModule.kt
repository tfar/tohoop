package io.github.tfar.tohoop.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.tfar.tohoop.core.data.db.TohoopDatabase
import io.github.tfar.tohoop.core.sync.Compressor
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import okio.Path.Companion.toPath
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import java.io.File
import java.util.Properties
import kotlin.time.Clock

/** Desktop bindings for [dataModule]. Data lives in the per-user application data folder. */
public fun desktopDataModule(): Module =
    module {
        val dir = DesktopOs.current.dataDirectory().also { it.mkdirs() }
        single { HttpClient(Java) { installTimeouts() } }
        single {
            FolderDatabases(
                driver = { name ->
                    JdbcSqliteDriver("jdbc:sqlite:${File(dir, name).absolutePath}", Properties(), TohoopDatabase.Schema)
                },
                deleteFile = { name -> File(dir, name).delete() },
            )
        }
        single<AccountStore> {
            DataStoreAccountStore(
                PreferenceDataStoreFactory.createWithPath {
                    File(dir, "account.preferences_pb").absolutePath.toPath()
                },
            )
        }
        single<CredentialStore> { KeyringCredentialStore(Dispatchers.IO) }
        single<ViewPreferences> {
            DataStoreViewPreferences(
                PreferenceDataStoreFactory.createWithPath {
                    File(dir, "view.preferences_pb").absolutePath.toPath()
                },
            )
        }
        single<DeviceSettings> {
            DataStoreDeviceSettings(
                PreferenceDataStoreFactory.createWithPath {
                    File(dir, "device.preferences_pb").absolutePath.toPath()
                },
            )
        }
        single<UpdateCrypto> { JvmUpdateCrypto() }
        single<DownloadFolder> { SystemDownloadFolder(File(dir, "updates").absolutePath) }
        single<Compressor> { ZstdCompressor() }
        // Attachment files per shared folder (ADR-0029), next to the database.
        single {
            AttachmentStorage { folder ->
                DirectoryAttachmentFiles(
                    DesktopOs.current
                        .dataDirectory()
                        .resolve("attachments/$folder")
                        .absolutePath,
                )
            }
        }
        single<PowerState> { DesktopPowerState(DesktopOs.current) }
        single {
            PlatformInfo(
                DesktopOs.current.displayName,
                System.getProperty("os.version").orEmpty(),
                supportsTray = java.awt.SystemTray.isSupported(),
            )
        }
        single<Clock> { Clock.System }
        single<CoroutineDispatcher>(named(REPLICA_DISPATCHER)) { Dispatchers.IO.limitedParallelism(1) }
    }

/** Installer type of this OS in a release (ADR-0014). Null: no self-update, for example on Linux. */
public fun desktopInstallerSuffix(): String? =
    when (DesktopOs.current) {
        DesktopOs.MAC_OS -> ".dmg"
        DesktopOs.WINDOWS -> ".msi"
        DesktopOs.LINUX -> null
    }

internal enum class DesktopOs(
    val displayName: String,
) {
    MAC_OS("macOS"),
    WINDOWS("Windows"),
    LINUX("Linux"),
    ;

    fun dataDirectory(): File {
        val home = File(System.getProperty("user.home"))
        return when (this) {
            MAC_OS -> File(home, "Library/Application Support/Tohoop")
            WINDOWS -> File(System.getenv("APPDATA")?.let(::File) ?: File(home, "AppData/Roaming"), "Tohoop")
            LINUX -> File(System.getenv("XDG_DATA_HOME")?.let(::File) ?: File(home, ".local/share"), "tohoop")
        }
    }

    companion object {
        val current: DesktopOs
            get() {
                val name = System.getProperty("os.name").orEmpty().lowercase()
                return when {
                    "mac" in name -> MAC_OS
                    "win" in name -> WINDOWS
                    else -> LINUX
                }
            }
    }
}
