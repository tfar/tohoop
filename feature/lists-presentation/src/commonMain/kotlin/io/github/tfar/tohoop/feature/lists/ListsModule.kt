package io.github.tfar.tohoop.feature.lists

import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Koin bindings of the list overview. The app passes the folders to show as a parameter (ADR-0032). */
public fun listsModule(): Module =
    module {
        viewModel { params -> ListsViewModel(params.get<List<FolderSource>>(), get(), get()) }
        // All open tasks of the shown folders (ADR-0035).
        viewModel { params -> AllTasksViewModel(params.get<List<FolderSource>>(), get(), preferences = get()) }
    }
