package com.savsir.honortoolbox.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner

/**
 * One ViewModelStore per back stack entry, kept by the activity. A screen's ViewModels survive
 * rotation and returning to it from a sub-screen, and are cleared once the entry leaves the stack.
 */
class RouteViewModels : ViewModel() {

    private val stores = mutableMapOf<Long, ViewModelStore>()

    fun owner(routeId: Long): ViewModelStoreOwner {
        val store = stores.getOrPut(routeId) { ViewModelStore() }
        return object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = store
        }
    }

    fun clear(routeId: Long) {
        stores.remove(routeId)?.clear()
    }

    override fun onCleared() {
        stores.values.forEach { it.clear() }
        stores.clear()
    }
}
