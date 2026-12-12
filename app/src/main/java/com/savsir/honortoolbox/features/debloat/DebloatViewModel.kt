package com.savsir.honortoolbox.features.debloat

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.savsir.honortoolbox.HonorToolboxApp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.data.Debloat
import com.savsir.honortoolbox.data.DebloatItem
import com.savsir.honortoolbox.data.DebloatPreset
import com.savsir.honortoolbox.data.Risk
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.components.UiMessages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What to do with one package. All of them can be undone. */
internal enum class PkgAction(@StringRes private val labelRes: Int) {
    DISABLE(R.string.pkg_action_disable),
    ENABLE(R.string.pkg_action_enable),
    UNINSTALL(R.string.common_remove),
    RESTORE(R.string.pkg_action_restore);

    val label: String get() = str(labelRes)
}

private suspend fun execute(action: PkgAction, pkg: String): ShellResult = when (action) {
    PkgAction.DISABLE -> Packages.disable(pkg)
    PkgAction.ENABLE -> Packages.enable(pkg)
    PkgAction.UNINSTALL -> Packages.uninstallForUser(pkg)
    PkgAction.RESTORE -> Packages.restore(pkg)
}

/** Safe to include in "turn off all safe apps": safe tier, on, not locked and breaking nothing known. */
internal fun batchSafe(it: DebloatItem) =
    it.entry.risk == Risk.SAFE && it.state == Packages.State.ENABLED && !it.protected && it.entry.breaks.isEmpty()

/** A debloat list read from a file, waiting for the user to confirm it. */
internal data class PendingPreset(val preset: DebloatPreset, val changes: List<Pair<DebloatItem, Packages.State>>)

/** State and work of the debloat screen; package changes keep running when the screen is rotated. */
class DebloatViewModel : ViewModel() {

    private val app = HonorToolboxApp.instance
    val messages = UiMessages()

    var items by mutableStateOf<List<DebloatItem>?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var chinaOnly by mutableStateOf(app.device.isChinaRom)
    var risks by mutableStateOf(setOf(Risk.SAFE, Risk.MEDIUM))
    var query by mutableStateOf("")
    var includeUnknown by mutableStateOf(false)
        private set
    internal var pendingPreset by mutableStateOf<PendingPreset?>(null)
        private set

    init {
        reload()
    }

    fun showUnknown(on: Boolean) {
        includeUnknown = on
        reload()
    }

    private fun reload() {
        viewModelScope.launch { items = Debloat.scan(app, includeUnknown) }
    }

    private fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                block()
            } finally {
                items = Debloat.scan(app, includeUnknown)
                busy = false
            }
        }
    }

    internal fun perform(item: DebloatItem, action: PkgAction) = work {
        val r = execute(action, item.entry.packageName)
        messages.result(r, "${item.entry.name}: ${action.label.lowercase()}")
    }

    fun disableSafe() = work {
        val targets = items.orEmpty().filter(::batchSafe)
        val ok = targets.count { Packages.disable(it.entry.packageName).isSuccess }
        messages.send(str(R.string.debloat_batch_done, ok, targets.size))
    }

    /** Writes the apps currently off or removed to [uri]. */
    fun exportTo(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                // Include unknown packages, so ones turned off with that filter are saved too
                val all = Debloat.scan(app, includeUnknown = true)
                val preset = DebloatPreset.of(all, app.device.model)
                require(preset.packages.isNotEmpty()) { str(R.string.debloat_export_empty) }
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(preset.toJson().toByteArray()) }
                        ?: error(str(R.string.file_open_failed))
                }
                preset.packages.size
            }
                .onSuccess { messages.send(str(R.string.debloat_exported, it)) }
                .onFailure { messages.send(str(R.string.export_failed, it.message.orEmpty())) }
        }
    }

    /** Reads a list from [uri] and asks for confirmation of what it would change. */
    fun importFrom(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val text = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                } ?: error(str(R.string.file_open_failed))
                val preset = DebloatPreset.parse(text)
                PendingPreset(preset, preset.changesFor(Debloat.scan(app, includeUnknown = true)))
            }
                .onSuccess {
                    if (it.changes.isEmpty()) messages.send(str(R.string.debloat_import_nothing))
                    else pendingPreset = it
                }
                .onFailure { messages.send(str(R.string.import_failed, it.message.orEmpty())) }
        }
    }

    fun dismissPreset() {
        pendingPreset = null
    }

    fun applyPreset() {
        val pending = pendingPreset ?: return
        pendingPreset = null
        work {
            val ok = pending.changes.count { (item, state) ->
                val pkg = item.entry.packageName
                val r = if (state == Packages.State.UNINSTALLED) Packages.uninstallForUser(pkg) else Packages.disable(pkg)
                r.isSuccess
            }
            messages.send(str(R.string.debloat_import_done, ok, pending.changes.size))
        }
    }
}
