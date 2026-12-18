package com.liquidfloat.app

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/** Compose di dalam Service/WindowManager butuh lifecycle owner buatan sendiri. */
class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val reg = LifecycleRegistry(this)
    private val ssc = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle get() = reg
    override val savedStateRegistry: SavedStateRegistry get() = ssc.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    init {
        ssc.performAttach()
        ssc.performRestore(null)
        reg.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        reg.handleLifecycleEvent(Lifecycle.Event.ON_START)
        reg.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun destroy() {
        reg.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        reg.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        reg.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }

    fun compose(ctx: Context, content: @Composable () -> Unit): ComposeView = ComposeView(ctx).apply {
        setViewTreeLifecycleOwner(this@OverlayOwner)
        setViewTreeViewModelStoreOwner(this@OverlayOwner)
        setViewTreeSavedStateRegistryOwner(this@OverlayOwner)
        setContent(content)
    }
}
