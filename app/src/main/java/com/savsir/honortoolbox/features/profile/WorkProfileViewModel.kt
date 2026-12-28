package com.savsir.honortoolbox.features.profile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.savsir.honortoolbox.HonorToolboxApp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.components.UiMessages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal enum class AppFilter { NOT_PLAY, IN_PROFILE, ALL }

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
    var busy by mutableStateOf(false)
        private set
    var query by mutableStateOf("")
    internal var filter by mutableStateOf(AppFilter.NOT_PLAY)

    /** Reads the profile again; call it once Shizuku is ready. */
    fun reload() = work {}

    private fun work(block: suspend () -> Unit) {
        if (busy) return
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

    fun add(profile: WorkProfile, item: ProfileApp) =
        run(str(R.string.profile_app_added, item.label)) { WorkProfiles.add(profile.id, item.packageName) }

    fun remove(profile: WorkProfile, item: ProfileApp) =
        run(str(R.string.profile_app_removed, item.label)) { WorkProfiles.remove(profile.id, item.packageName) }
}
