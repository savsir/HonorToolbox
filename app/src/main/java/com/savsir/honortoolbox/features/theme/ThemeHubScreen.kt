package com.savsir.honortoolbox.features.theme

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.features.icons.IconsTabDialogs
import com.savsir.honortoolbox.features.icons.rememberIconsTabState
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.ToolScaffold

/** The tabs behind "Tema ve renkler", in tab order; [id] is the route argument. */
enum class ThemeTab(val id: String, @StringRes val label: Int, @StringRes val subtitle: Int) {
    MONET("renk", R.string.theme_tab_monet, R.string.theme_hub_sub_monet),
    HONOR("honor", R.string.theme_tab_honor, R.string.theme_hub_sub_honor),
    SAVED("temalar", R.string.theme_tab_saved, R.string.theme_hub_sub_saved);

    companion object {
        /** "ikon" was the Icons tab, now a part of the Honor tab. */
        fun of(id: String?) = if (id == "ikon") HONOR else entries.firstOrNull { it.id == id } ?: MONET
    }
}

/**
 * "Tema ve renkler", split by where a change lands: the Material You (Monet) palette, the Honor
 * Theme Manager colour and icon themes, and saved themes. Each tab's main action is its floating button.
 */
@Composable
fun ThemeHubScreen(nav: Navigator, initial: String?) {
    var tab by rememberSaveable { mutableStateOf(ThemeTab.of(initial)) }
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    val shizukuReady = status.isReady
    val messenger = LocalMessenger.current
    val activeColor = rememberActiveColor(shizukuReady)
    val iconsState = rememberIconsTabState(activeColor.state)
    val honor = rememberHonorColorsAction()

    val colorState = rememberColorTabState(activeColor, honor, shizukuReady)
    val savedState = rememberSavedThemesState(nav)

    val tabs: @Composable () -> Unit = {
        PrimaryTabRow(selectedTabIndex = tab.ordinal, containerColor = Color.Transparent) {
            ThemeTab.entries.forEach { t ->
                Tab(selected = t == tab, onClick = { tab = t }, text = { Text(stringResource(t.label), maxLines = 1) })
            }
        }
    }

    ToolScaffold(
        needsShizuku = true,
        header = tabs,
        title = stringResource(R.string.home_themes),
        subtitle = stringResource(tab.subtitle),
        onBack = nav::back,
        actions = {
            when (tab) {
                ThemeTab.MONET -> IconButton(onClick = { colorState.techOpen = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Info, contentDescription = stringResource(R.string.common_tech_details))
                }
                ThemeTab.SAVED -> IconButton(
                    onClick = { savedState.openDoc.launch(arrayOf("application/json", "application/octet-stream", "*/*")) },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.FileOpen, contentDescription = stringResource(R.string.theme_open_file))
                }
                else -> Unit
            }
        },
        floatingActionButton = {
            when (tab) {
                ThemeTab.MONET -> ExtendedFloatingActionButton(
                    onClick = { colorState.applySystem(shizukuReady, messenger) },
                    icon = { Icon(Icons.Rounded.PhoneAndroid, null) },
                    text = { Text(stringResource(R.string.theme_apply_phone)) },
                )
                ThemeTab.HONOR -> ExtendedFloatingActionButton(
                    onClick = { colorState.buildHonor(shizukuReady, iconsState.style, messenger) },
                    icon = { Icon(Icons.Rounded.Palette, null) },
                    text = { Text(stringResource(R.string.theme_build_honor)) },
                )
                ThemeTab.SAVED -> ExtendedFloatingActionButton(
                    onClick = { nav.go(Screen.THEME_EDITOR) },
                    icon = { Icon(Icons.Rounded.Add, null) },
                    text = { Text(stringResource(R.string.theme_new)) },
                )
            }
        },
    ) {
        when (tab) {
            ThemeTab.MONET -> monetTabContent(
                state = colorState,
                shizukuReady = shizukuReady,
            )
            ThemeTab.HONOR -> honorTabContent(
                state = colorState,
                icons = iconsState,
                shizukuReady = shizukuReady,
            )
            ThemeTab.SAVED -> savedThemesContent(
                state = savedState,
                nav = nav,
                current = activeColor.state,
                onSaveCurrent = { colorState.saveAsTheme(nav) },
            )
        }
    }

    ColorTabDialogs(colorState)
    IconsTabDialogs(iconsState, activeColor.state)
    honor.Dialogs()
}
