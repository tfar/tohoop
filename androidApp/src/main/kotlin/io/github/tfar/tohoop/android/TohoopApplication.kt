package io.github.tfar.tohoop.android

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import io.github.tfar.tohoop.core.data.androidDataModule
import io.github.tfar.tohoop.feature.onboarding.UrlOpener
import io.github.tfar.tohoop.sharedModules
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.dsl.workerOf
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.startKoin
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
        workerOf(::SyncWorker)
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
