package io.github.tfar.tohoop.feature.people

import io.github.tfar.tohoop.core.data.SessionState
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Koin bindings of the people screen. Parameter: the connected session. */
public fun peopleModule(): Module =
    module {
        viewModel { params -> PeopleViewModel(params.get<SessionState.Connected>(), get()) }
    }
