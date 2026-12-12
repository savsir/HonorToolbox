package com.savsir.honortoolbox.features.theme

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.savsir.honortoolbox.HonorToolboxApp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.components.UiMessages
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch

/**
 * The theme being edited and the work on it. Applying overlays takes several seconds, so it runs
 * here and its result survives rotation.
 */
class ThemeEditorViewModel(name: String?) : ViewModel() {

    private val repo = HonorToolboxApp.instance.themes
    val messages = UiMessages()

    /** The edited theme; null while it loads. */
    var theme by mutableStateOf<ThemeSpec?>(null)
    /** Name it is stored under, or null when it has not been saved yet. */
    var savedName by mutableStateOf(name)
        private set
    /** Result of the last apply, shown until dismissed. */
    var steps by mutableStateOf<List<OverlayApplier.Step>?>(null)
    var applying by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            theme = name?.let { n -> repo.list().firstOrNull { it.name == n } } ?: ThemeSpec.default()
        }
    }

    fun save(t: ThemeSpec) {
        viewModelScope.launch {
            runCatching {
                val old = savedName
                if (old != null && old != t.name) repo.delete(old)
                repo.save(t)
            }
                .onSuccess {
                    savedName = t.name
                    messages.send(str(R.string.saved))
                }
                .onFailure { messages.send(str(R.string.save_failed, it.message.orEmpty())) }
        }
    }

    fun exportTo(uri: Uri) {
        val t = theme ?: return
        viewModelScope.launch {
            runCatching { repo.exportTo(t, uri) }
                .onSuccess { messages.send(str(R.string.exported)) }
                .onFailure { messages.send(str(R.string.export_failed, it.message.orEmpty())) }
        }
    }

    private fun applyWith(block: suspend () -> List<OverlayApplier.Step>) {
        if (applying) return
        applying = true
        viewModelScope.launch {
            try {
                steps = block()
            } finally {
                applying = false
            }
        }
    }

    /** Without root only the system palette seed can be set: the main colour. */
    fun applySeed(t: ThemeSpec) = applyWith {
        MonetTheme.applySeed(HonorToolboxApp.instance, t.color(ThemeRole.ACCENT, Variant.LIGHT), t.style)
    }

    fun applyOverlays(t: ThemeSpec, roles: Set<ThemeRole>) = applyWith {
        OverlayApplier.apply(HonorToolboxApp.instance, t, roles)
    }

    /** Deletes the saved theme; it finishes even though the screen closes right away. */
    fun delete() {
        val name = savedName ?: return
        viewModelScope.launch(NonCancellable) { repo.delete(name) }
    }
}
