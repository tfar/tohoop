package io.github.tfar.tohoop.desktop

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import io.github.tfar.tohoop.App
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.app_name
import org.jetbrains.compose.resources.stringResource

fun main() =
    application {
        Window(onCloseRequest = ::exitApplication, title = stringResource(Res.string.app_name)) {
            App()
        }
    }
