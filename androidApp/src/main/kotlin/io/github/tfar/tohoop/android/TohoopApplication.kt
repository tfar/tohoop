package io.github.tfar.tohoop.android

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import io.github.tfar.tohoop.core.data.AttachmentPlatform
import io.github.tfar.tohoop.core.data.DeviceSettings
import io.github.tfar.tohoop.core.data.FolderUploadScheduler
import io.github.tfar.tohoop.core.data.ReminderNotifier
import io.github.tfar.tohoop.core.data.ReminderScheduler
import io.github.tfar.tohoop.core.data.SummaryNotifier
import io.github.tfar.tohoop.core.data.SummaryScheduler
import io.github.tfar.tohoop.core.data.TimerNotifier
import io.github.tfar.tohoop.core.data.UpdateInstaller
import io.github.tfar.tohoop.core.data.androidDataModule
import io.github.tfar.tohoop.core.model.LicenseCatalog
import io.github.tfar.tohoop.feature.onboarding.UrlOpener
import io.github.tfar.tohoop.sharedModules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.dsl.workerOf
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.qualifier.named
import org.koin.dsl.module

class TohoopApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@TohoopApplication)
            workManagerFactory()
            modules(sharedModules() + androidDataModule(this@TohoopApplication) + androidAppModule)
        }
        planBackgroundSync()
        val koin = GlobalContext.get()
        OutsideSurfaces(this, koin.get(), koin.get()).start(koin.get(named(APP_SCOPE)))
    }

    /** Plans the background work now and again after each change of the sync settings. */
    private fun planBackgroundSync() {
        val koin = GlobalContext.get()
        val settings = koin.get<DeviceSettings>()
        koin.get<CoroutineScope>(named(APP_SCOPE)).launch {
            combine(settings.syncFrequency, settings.onBatteryOnlyOnDemand, ::Pair)
                .distinctUntilChanged()
                .collect { (frequency, onDemand) ->
                    BackgroundSync.schedule(this@TohoopApplication, frequency, onDemand)
                }
        }
    }
}

private val androidAppModule =
    module {
        single<UrlOpener> { BrowserUrlOpener(get()) }
        single<SummaryNotifier> { AndroidSummaryNotifier(get()) }
        single<SummaryScheduler> { WorkManagerSummaryScheduler(get(), get()) }
        single<ReminderNotifier> { AndroidReminderNotifier(get()) }
        single<ReminderScheduler> { AlarmReminderScheduler(get()) }
        single<TimerNotifier> { AndroidTimerNotifier(get()) }
        // Short background work from broadcast receivers. Lives as long as the process.
        single(named(APP_SCOPE)) { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
        single { androidUpdateTarget(get()) }
        // The libraries of this build, generated from the POMs (ADR-0026).
        single { LicenseCatalog { GENERATED_LICENSES } }
        // Attachments (ADR-0029): app storage, photo scaling, file work off the main thread.
        single { AttachmentPlatform(get(), AndroidImageShrinker(), Dispatchers.IO) }
        single<UpdateInstaller> { PackageInstallerUpdateInstaller(get(), Dispatchers.IO) }
        single<FolderUploadScheduler> { WorkManagerUploadScheduler(get(), Dispatchers.IO) }
        workerOf(::SyncWorker)
        workerOf(::ChangeUploadWorker)
        workerOf(::SummaryWorker)
    }

/** Opens the login page in the user's browser. Only HTTPS links come here (ServerUrl). */
private class BrowserUrlOpener(
    private val context: Context,
) : UrlOpener {
    override fun open(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
