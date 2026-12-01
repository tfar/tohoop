package io.github.tfar.tohoop.apple

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.StateFlow

/**
 * One ViewModel for one SwiftUI screen, with its UI state as [state]. Swift calls [close]
 * when the screen goes away: that clears the ViewModel and stops its coroutines, as leaving
 * a screen does on Android.
 *
 * The state type is a class parameter on purpose: Objective-C keeps the type arguments of
 * generic classes, but not of generic functions (ADR-0033).
 */
public class Screen<VM : ViewModel, S : Any> internal constructor(
    public val viewModel: VM,
    public val state: FlowWatcher<S>,
    private val store: ViewModelStore,
) {
    public fun close(): Unit = store.clear()

    internal companion object {
        /** Creates the ViewModel in its own store, so [close] can clear it. */
        inline fun <reified VM : ViewModel, S : Any> of(
            dispatcher: CoroutineDispatcher,
            crossinline create: () -> VM,
            state: (VM) -> StateFlow<S>,
        ): Screen<VM, S> {
            val store = ViewModelStore()
            val factory = viewModelFactory { initializer { create() } }
            val viewModel = ViewModelProvider.create(store, factory)[VM::class]
            return Screen(viewModel, FlowWatcher(state(viewModel), dispatcher), store)
        }
    }
}
