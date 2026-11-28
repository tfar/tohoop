package io.github.tfar.tohoop.core.data

import android.content.Context
import android.os.PowerManager
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import io.github.tfar.tohoop.core.data.db.TohoopDatabase
import io.github.tfar.tohoop.core.sync.Compressor
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import okio.Path.Companion.toPath
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import kotlin.time.Clock

/** Android bindings for [dataModule]. */
public fun androidDataModule(context: Context): Module =
    module {
        val app = context.applicationContext
        single { HttpClient(OkHttp) { installTimeouts() } }
        single<SqlDriver> { AndroidSqliteDriver(TohoopDatabase.Schema, app, DATABASE_NAME) }
        single<AccountStore> {
            DataStoreAccountStore(
                PreferenceDataStoreFactory.createWithPath {
                    app.filesDir
                        .resolve(ACCOUNT_FILE)
                        .absolutePath
                        .toPath()
                },
            )
        }
        single<CredentialStore> {
            TinkCredentialStore(
                app,
                PreferenceDataStoreFactory.createWithPath {
                    app.filesDir
                        .resolve(
                            CREDENTIALS_FILE,
                        ).absolutePath
                        .toPath()
                },
                Dispatchers.IO,
            )
        }
        single<ViewPreferences> {
            DataStoreViewPreferences(
                PreferenceDataStoreFactory.createWithPath {
                    app.filesDir
                        .resolve(VIEW_FILE)
                        .absolutePath
                        .toPath()
                },
            )
        }
        single<DeviceSettings> {
            DataStoreDeviceSettings(
                PreferenceDataStoreFactory.createWithPath {
                    app.filesDir
                        .resolve(DEVICE_SETTINGS_FILE)
                        .absolutePath
                        .toPath()
                },
            )
        }
        single<UpdateCrypto> { JvmUpdateCrypto() }
        single<DownloadFolder> { SystemDownloadFolder(app.cacheDir.resolve("updates").absolutePath) }
        single<Compressor> { ZstdCompressor() }
        single<PowerState> {
            val powerManager = app.getSystemService(PowerManager::class.java)
            PowerState { powerManager?.isPowerSaveMode == true }
        }
        single { PlatformInfo("Android") }
        single<Clock> { Clock.System }
        single<CoroutineDispatcher>(named(REPLICA_DISPATCHER)) { Dispatchers.IO.limitedParallelism(1) }
    }

private const val DATABASE_NAME = "tohoop.db"
private const val ACCOUNT_FILE = "account.preferences_pb"
private const val DEVICE_SETTINGS_FILE = "device.preferences_pb"
private const val CREDENTIALS_FILE = "credentials.preferences_pb"
private const val VIEW_FILE = "view.preferences_pb"
