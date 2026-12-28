package com.savsir.honortoolbox.features.profile

import android.content.ComponentName
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.savsir.honortoolbox.HonorToolboxApp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.components.UiMessages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal sealed interface ProfileState {
    data object Loading : ProfileState
    data object Missing : ProfileState
    data class Failed(val message: String) : ProfileState
    data class Present(val profile: WorkProfile, val apps: List<ProfileApp>) : ProfileState
}

/** State and work of the work profile screen; changes keep running when the screen is rotated. */
class WorkProfileViewModel : ViewModel() {

    private val app = HonorToolboxApp.instance
    val messages = UiMessages()

    internal var state by mutableStateOf<ProfileState>(ProfileState.Loading)
        private set
    /** Reading the profile, or changing the profile itself. */
    var busy by mutableStateOf(false)
        private set
    /** Packages being added or removed; only their own rows wait. */
    var working by mutableStateOf<Set<String>>(emptySet())
        private set
    var query by mutableStateOf("")
    var notPlayOnly by mutableStateOf(false)
    private val icons = mutableMapOf<String, ImageBitmap>()

    /** Reads the profile again; call it once Shizuku is ready. */
    fun reload() = work {}

    private fun work(block: suspend () -> Unit) {
        if (busy || working.isNotEmpty()) return
        busy = true
        viewModelScope.launch {
            try {
                block()
                state = load()
            } finally {
                busy = false
            }
        }
    }

    private suspend fun load(): ProfileState = try {
        val profile = WorkProfiles.find()
        if (profile == null) ProfileState.Missing
        else ProfileState.Present(profile, WorkProfiles.apps(app, profile))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ProfileState.Failed(e.message.orEmpty())
    }

    private fun run(success: String, command: suspend () -> ShellResult) = work { messages.result(command(), success) }

    fun create() = run(str(R.string.profile_created)) { WorkProfiles.create() }

    fun prepare(profile: WorkProfile) = run(str(R.string.profile_started)) { WorkProfiles.prepare(profile.id) }

    fun delete(profile: WorkProfile) = run(str(R.string.profile_deleted)) { WorkProfiles.delete(profile.id) }

    fun add(profile: WorkProfile, item: ProfileApp) = change(item, R.string.profile_app_added) {
        val r = WorkProfiles.add(profile.id, item.packageName)
        r to item.copy(inProfile = true, launch = WorkProfiles.launchComponent(app, profile.id, item.packageName))
    }

    fun remove(profile: WorkProfile, item: ProfileApp) = change(item, R.string.profile_app_removed) {
        val r = WorkProfiles.remove(profile.id, item.packageName)
        r to item.copy(inProfile = false, launch = null).takeIf { it.inPersonal }
    }

    /** Runs [block] for one app, then puts the item it returns in the list (null: the app is gone). */
    private fun change(item: ProfileApp, @StringRes done: Int, block: suspend () -> Pair<ShellResult, ProfileApp?>) {
        if (busy || item.packageName in working) return
        working = working + item.packageName
        viewModelScope.launch {
            try {
                val (result, changed) = block()
                messages.result(result, str(done, item.label))
                val now = state
                if (result.isSuccess && now is ProfileState.Present) {
                    state = now.copy(apps = now.apps.mapNotNull { if (it.packageName == item.packageName) changed else it })
                }
            } finally {
                working = working - item.packageName
            }
        }
    }

    fun open(profile: WorkProfile, component: ComponentName) {
        if (!WorkProfiles.open(app, profile.id, component)) messages.send(str(R.string.profile_open_failed))
    }

    internal fun cachedIcon(item: ProfileApp): ImageBitmap? = icons[item.packageName]

    internal suspend fun icon(profile: WorkProfile, item: ProfileApp): ImageBitmap? =
        cachedIcon(item) ?: WorkProfiles.icon(app, profile.id, item)?.asImageBitmap()?.also { icons[item.packageName] = it }
}
