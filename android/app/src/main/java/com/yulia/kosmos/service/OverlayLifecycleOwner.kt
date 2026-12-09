package com.yulia.kosmos.service

import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner

/** Minimal ViewModelStoreOwner + SavedStateRegistryOwner so a ComposeView can be
 *  attached directly to the WindowManager from a Service (no Activity around it).
 *  FloatingOverlayService already gets a Lifecycle for free from LifecycleService. */
class OverlayViewModelAndStateOwner(
    private val lifecycleOwner: androidx.lifecycle.LifecycleOwner
) : ViewModelStoreOwner, SavedStateRegistryOwner {

    override val viewModelStore: ViewModelStore = ViewModelStore()

    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle get() = lifecycleOwner.lifecycle
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    fun performRestore() {
        savedStateRegistryController.performRestore(null)
    }
}
