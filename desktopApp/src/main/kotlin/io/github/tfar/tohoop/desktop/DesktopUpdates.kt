package io.github.tfar.tohoop.desktop

import io.github.tfar.tohoop.core.data.AppVersion
import io.github.tfar.tohoop.core.data.UpdateInstaller
import io.github.tfar.tohoop.core.data.UpdateTarget
import io.github.tfar.tohoop.core.data.desktopInstallerSuffix
import java.awt.Desktop
import java.io.File

/** The version comes from the build (`-Dtohoop.version`), the installer type from the OS (ADR-0014). */
internal fun desktopUpdateTarget(): UpdateTarget {
    val version = AppVersion.parse(System.getProperty(VERSION_PROPERTY).orEmpty()) ?: AppVersion(0, 0, 0)
    return UpdateTarget(version, desktopInstallerSuffix())
}

/** Opens the verified installer, then quits, so the installer can replace the app (ADR-0014). */
internal class OpenInstallerUpdateInstaller(
    private val quit: () -> Unit,
) : UpdateInstaller {
    override suspend fun install(path: String) {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            Desktop.getDesktop().open(File(path))
            quit()
        }
    }
}

private const val VERSION_PROPERTY = "tohoop.version"
