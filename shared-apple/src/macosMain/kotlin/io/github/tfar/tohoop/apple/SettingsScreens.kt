package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.feature.settings.NotificationSettingsUi
import io.github.tfar.tohoop.feature.settings.NotificationSettingsViewModel

/** My notifications of each shared folder, in the Settings window. Swift calls it `notifications()`. */
public fun Screens.notifications(): Screen<NotificationSettingsViewModel, NotificationSettingsUi> =
    Screen.of(main, { koin.get() }) { it.state }
