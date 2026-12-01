package io.github.tfar.tohoop.feature.settings

import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Koin bindings of the settings screen. Needs `DeviceSettings`, `UpdateChecker` and `UpdateInstaller`. */
public fun settingsModule(): Module =
    module {
        viewModel { SettingsViewModel(get(), get(), get(), get()) }
        viewModel { AboutViewModel(get(), get(), get()) }
    }
