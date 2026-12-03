package io.github.tfar.tohoop.feature.stats

import io.github.tfar.tohoop.core.data.SessionState
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Koin bindings of the statistics screen. Parameter: the connected session. */
public fun statsModule(): Module =
    module {
        viewModel { params -> StatsViewModel(params.get<SessionState.Connected>(), get(), preferences = get()) }
    }
