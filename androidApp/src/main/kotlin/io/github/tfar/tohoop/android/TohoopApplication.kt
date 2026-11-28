package io.github.tfar.tohoop.android

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import io.github.tfar.tohoop.core.data.SummaryNotifier
import io.github.tfar.tohoop.core.data.SummaryScheduler
import io.github.tfar.tohoop.core.data.UpdateInstaller
import io.github.tfar.tohoop.core.data.androidDataModule
import io.github.tfar.tohoop.feature.onboarding.UrlOpener
import io.github.tfar.tohoop.sharedModules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.dsl.workerOf
import org.koin.androidx.workmanager.koin.workManagerFactory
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
        BackgroundSync.schedule(this)
    }
}

private val androidAppModule =
    module {
        single<UrlOpener> { BrowserUrlOpener(get()) }
        single<SummaryNotifier> { AndroidSummaryNotifier(get()) }
        single<SummaryScheduler> { WorkManagerSummaryScheduler(get(), get()) }
        // Short background work from broadcast receivers. Lives as long as the process.
        single(named(APP_SCOPE)) { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
        single { androidUpdateTarget(get()) }
        single<UpdateInstaller> { PackageInstallerUpdateInstaller(get(), Dispatchers.IO) }
        workerOf(::SyncWorker)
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
