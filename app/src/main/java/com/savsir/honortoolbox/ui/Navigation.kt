package com.savsir.honortoolbox.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
    ICONS,
    PERFORMANCE,
    REFRESH_RATE,
    ADS,
    SETTING_HUNTER,
    KEY_DATABASE,
    COMPATIBILITY,
    DEBLOAT,
    TELEMETRY,
    UPDATE_BLOCKER,
    OAID,
    CHINA_ROM,
    NETWORK,
    CALL_RECORDING,
    SHIZUKU_SETUP,
    APP_UPDATE,
}

data class Route(val screen: Screen, val arg: String? = null)

/** A back stack that survives configuration changes and process death. */
@Stable
class Navigator(private val stack: SnapshotStateList<Route>) {
    val current: Route get() = stack.last()
    val depth: Int get() = stack.size
    val canGoBack: Boolean get() = stack.size > 1

    /** Direction of the last move, for the screen transition. */
    var forward by mutableStateOf(true)
        private set

    fun go(screen: Screen, arg: String? = null) {
        forward = true
        stack.add(Route(screen, arg))
    }

    fun back() {
        forward = false
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    /** Replaces the current screen, e.g. after saving a new theme under its name. */
    fun replace(screen: Screen, arg: String? = null) {
        stack[stack.lastIndex] = Route(screen, arg)
    }
}

@Composable
fun rememberNavigator(): Navigator {
    val stack = rememberSaveable(
        saver = listSaver(
            save = { list -> list.map { "${it.screen.name}|${it.arg ?: ""}" } },
            restore = { saved ->
                mutableStateListOf<Route>().apply {
                    saved.forEach { s ->
                        val (name, arg) = s.split('|', limit = 2)
                        val screen = Screen.entries.firstOrNull { it.name == name }
                        if (screen != null) add(Route(screen, arg.ifEmpty { null }))
                    }
                    if (isEmpty()) add(Route(Screen.HOME))
                }
            },
        ),
    ) { mutableStateListOf(Route(Screen.HOME)) }
    return remember(stack) { Navigator(stack) }
}
