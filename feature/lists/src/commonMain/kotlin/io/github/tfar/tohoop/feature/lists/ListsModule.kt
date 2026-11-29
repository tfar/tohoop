package io.github.tfar.tohoop.feature.lists

import io.github.tfar.tohoop.core.data.SessionState
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Koin bindings of the list overview. The app passes the connected session as a parameter. */
public fun listsModule(): Module =
    module {
        viewModel { params -> ListsViewModel(params.get<SessionState.Connected>(), get()) }
    }
