package com.savsir.honortoolbox.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList

/** Every screen of the app. [arg] carries a screen parameter, e.g. the theme being edited. */
enum class Screen {
    HOME,
    WALLPAPER,
    THEMES,
    THEME_EDITOR,
    TRANSPARENCY,
    AOD,
    PRIVACY,
    ADVANCED,
    BACKUP,
    DEBLOAT,
    WORK_PROFILE,
    UPDATE_BLOCKER,
    NETWORK,
    VOLUME_SKIP,
    QUICK_TILES,
    ISLAND_LIGHT,
    NOTIFICATION_LIGHT,
    THEME_SCHEDULE,
    SHIZUKU_SETUP,
    APP_UPDATE,
    SETTINGS,
}

data class Route(val screen: Screen, val arg: String? = null, val id: Long = 0L)

/** A back stack that survives configuration changes and process death. */
@Stable
class Navigator(
    private val stack: SnapshotStateList<Route>,
    initialNextId: Long = (stack.maxOfOrNull { it.id } ?: 0L) + 1L,
) {
    internal var nextId: Long = initialNextId
        private set

    val current: Route get() = stack.last()
    val entries: List<Route> get() = stack
    val depth: Int get() = stack.size
    val canGoBack: Boolean get() = stack.size > 1

    /** Direction of the last move, for the screen transition. */
    var forward by mutableStateOf(true)
        private set

    fun go(screen: Screen, arg: String? = null) {
        forward = true
        stack.add(Route(screen, arg, nextId++))
    }

    fun back() {
        forward = false
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    /** Replaces the current screen, e.g. after saving a new theme under its name. */
    fun replace(screen: Screen, arg: String? = null) {
        stack[stack.lastIndex] = Route(screen, arg, nextId++)
    }
}

internal fun saveNavigatorState(nav: Navigator): List<String> =
    listOf(nav.nextId.toString()) + nav.entries.map { "${it.id}|${it.screen.name}|${it.arg ?: ""}" }

internal fun restoreNavigatorState(saved: List<String>): Navigator {
    val savedNextId = saved.firstOrNull()?.toLongOrNull() ?: 1L
    val stack = mutableStateListOf<Route>().apply {
        saved.drop(1).forEach { s ->
            val parts = s.split('|', limit = 3)
            if (parts.size >= 2) {
                val id = parts[0].toLongOrNull() ?: return@forEach
                val screen = Screen.entries.firstOrNull { it.name == parts[1] } ?: return@forEach
                val arg = parts.getOrNull(2)?.ifEmpty { null }
                add(Route(screen, arg, id))
            }
        }
        if (isEmpty()) add(Route(Screen.HOME, id = 0L))
    }
    val safeNextId = maxOf(savedNextId, (stack.maxOfOrNull { it.id } ?: 0L) + 1L)
    return Navigator(stack, safeNextId)
}

@Composable
fun rememberNavigator(): Navigator = rememberSaveable(
    saver = listSaver(
        save = { saveNavigatorState(it) },
        restore = { restoreNavigatorState(it) },
    ),
) {
    Navigator(mutableStateListOf(Route(Screen.HOME, id = 0L)), initialNextId = 1L)
}
