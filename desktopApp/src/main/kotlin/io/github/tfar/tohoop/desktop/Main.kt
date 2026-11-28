package io.github.tfar.tohoop.desktop

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import io.github.tfar.tohoop.App
import io.github.tfar.tohoop.core.data.desktopDataModule
import io.github.tfar.tohoop.feature.onboarding.UrlOpener
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.app_name
import io.github.tfar.tohoop.sharedModules
import org.jetbrains.compose.resources.stringResource
import org.koin.core.context.startKoin
import org.koin.dsl.module
import java.awt.Desktop
import java.net.URI

fun main() {
    startKoin {
        modules(sharedModules() + desktopDataModule() + module { single<UrlOpener> { BrowserUrlOpener } })
    }
    application {
        Window(onCloseRequest = ::exitApplication, title = stringResource(Res.string.app_name)) {
            App()
        }
    }
}

/** Opens the login page in the default browser. Only HTTPS links come here (ServerUrl). */
private object BrowserUrlOpener : UrlOpener {
    override fun open(url: String) {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(URI(url))
        }
    }
}
