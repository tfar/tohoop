package io.github.tfar.tohoop.android

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import io.github.tfar.tohoop.core.data.AppVersion
import io.github.tfar.tohoop.core.data.UpdateInstaller
import io.github.tfar.tohoop.core.data.UpdateTarget
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File

/** This app's version and installer type (ADR-0014). */
internal fun androidUpdateTarget(context: Context): UpdateTarget {
    val name =
        context.packageManager
            .getPackageInfo(context.packageName, 0)
            .versionName
            .orEmpty()
    return UpdateTarget(AppVersion.parse(name) ?: AppVersion(0, 0, 0), ".apk")
}

/**
 * Installs a verified APK with [PackageInstaller] (ADR-0014). Android shows its own
 * confirmation and refuses an APK signed with another key.
 */
internal class PackageInstallerUpdateInstaller(
    private val context: Context,
    private val io: CoroutineDispatcher,
) : UpdateInstaller {
    override suspend fun install(path: String): Unit =
        withContext(io) {
            val installer = context.packageManager.packageInstaller
            val params =
                PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(context.packageName)
                }
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                val file = File(path)
                file.inputStream().use { input ->
                    session.openWrite("tohoop.apk", 0, file.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
                // Mutable: the installer adds the status extras. The intent is explicit.
                val callback =
                    PendingIntent.getBroadcast(
                        context,
                        id,
                        Intent(context, InstallResultReceiver::class.java),
                        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                session.commit(callback.intentSender)
            }
            File(path).delete()
        }
}

/** Shows the system confirmation when the installer asks the user. */
internal class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            intent
                .getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ?.let(context::startActivity)
        }
    }
}
