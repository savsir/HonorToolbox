package com.savsir.honortoolbox.features.notiflight

import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.savsir.honortoolbox.HonorToolboxApp
import com.savsir.honortoolbox.core.Packages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator

data class NotifyingApp(
    val packageName: String,
    val label: String,
    val channels: List<AppChannel>,
    /** Part of the system and nothing the user opens. */
    val background: Boolean = false,
)

/** The apps with their categories, and which of them are chosen. */
class NotificationLightViewModel : ViewModel() {

    private val app = HonorToolboxApp.instance

    /** Null until they are read. */
    var apps by mutableStateOf<List<NotifyingApp>?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    var chosen by mutableStateOf(NotificationLight.apps(app))
        private set
    var query by mutableStateOf("")
    var showBackground by mutableStateOf(false)
    private var loading = false
    private val icons = mutableMapOf<String, ImageBitmap>()

    /** Call it once Shizuku is ready. */
    fun reload() {
        if (loading) return
        loading = true
        failed = false
        viewModelScope.launch {
            try {
                val found = load()
                if (found.isEmpty()) failed = true else apps = found
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("HtbNotifLightApp", "could not read the notification categories", e)
                failed = true
            } finally {
                loading = false
            }
        }
    }

    private suspend fun load(): List<NotifyingApp> {
        val channels = NotificationChannels.load()
        return withContext(Dispatchers.IO) {
            val order = Collator.getInstance()
            channels.filterKeys { it != app.packageName }.mapNotNull { (pkg, list) ->
                Packages.label(app, pkg)?.let { label -> NotifyingApp(pkg, label, list, isBackground(pkg)) }
            }.sortedWith { a, b -> order.compare(a.label, b.label) }
        }
    }

    private fun isBackground(pkg: String): Boolean = runCatching {
        val pm = app.packageManager
        pm.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 && pm.getLaunchIntentForPackage(pkg) == null
    }.getOrDefault(false)

    /** The chosen ones among [all], and those that have no categories any more, so that they can be removed. */
    fun chosenApps(all: List<NotifyingApp>): List<NotifyingApp> =
        all.filter { it.packageName in chosen } +
            (chosen.keys - all.mapTo(mutableSetOf()) { it.packageName }).map { NotifyingApp(it, it, emptyList()) }

    /** With every category that has a sound. */
    fun add(item: NotifyingApp) = choose(item, emptySet())

    fun remove(item: NotifyingApp) = choose(item, null)

    /** Turned off, the same categories stay chosen one by one, but none is added later. */
    fun setAll(item: NotifyingApp, on: Boolean) {
        if (on) add(item) else choose(item, item.channels.filter { it.sounding }.mapTo(linkedSetOf()) { it.id }.ifEmpty { null })
    }

    fun isChosen(item: NotifyingApp, channel: AppChannel): Boolean {
        val ids = chosen[item.packageName] ?: return false
        return if (ids.isEmpty()) channel.sounding else channel.id in ids
    }

    /** Changing one category while all are on leaves the others as they are. */
    fun setChannel(item: NotifyingApp, channel: AppChannel, on: Boolean) {
        val ids = item.channels.filter { isChosen(item, it) }.mapTo(linkedSetOf()) { it.id }
        if (on) ids += channel.id else ids -= channel.id
        choose(item, ids.ifEmpty { null })
    }

    private fun choose(item: NotifyingApp, ids: Set<String>?) {
        chosen = if (ids == null) chosen - item.packageName else chosen + (item.packageName to ids)
        NotificationLight.setApps(app, chosen)
    }

    fun cachedIcon(pkg: String): ImageBitmap? = icons[pkg]

    suspend fun icon(pkg: String): ImageBitmap? = cachedIcon(pkg) ?: withContext(Dispatchers.IO) {
        runCatching { app.packageManager.getApplicationIcon(pkg).toBitmap(ICON_PX, ICON_PX).asImageBitmap() }.getOrNull()
    }?.also { icons[pkg] = it }

    private companion object {
        const val ICON_PX = 128
    }
}
