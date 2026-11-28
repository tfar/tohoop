package io.github.tfar.tohoop.feature.onboarding

import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Koin bindings of the onboarding. The platform module provides [UrlOpener]. */
public fun onboardingModule(): Module =
    module {
        viewModel { OnboardingViewModel(get(), get(), get(), get()) }
    }
