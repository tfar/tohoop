package io.github.tfar.tohoop.feature.tasks

import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.model.ListId
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Koin bindings of the list detail. Parameters: the connected session and the list id value. */
public fun tasksModule(): Module =
    module {
        // Quick add (ADR-0030): the parameter is the shared or empty text.
        viewModel { params -> QuickAddViewModel(get(), params.get<String>(), get()) }
        viewModel { params ->
            ListDetailViewModel(params.get<SessionState.Connected>(), ListId(params.get<String>()), get(), get())
        }
        // The timer bar (ADR-0053): the parameter is the connected session.
        viewModel { params -> TimerViewModel(params.get<SessionState.Connected>(), get()) }
    }
