package com.savsir.honortoolbox.features.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FileOpen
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.features.icons.IconsTabDialogs
import com.savsir.honortoolbox.features.icons.iconsTabContent
import com.savsir.honortoolbox.features.icons.rememberIconsTabState
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.ToolScaffold

/** The tabs behind "Tema ve renkler", in tab order; [id] is the route argument. */
enum class ThemeTab(val id: String, val label: String) {
    COLOR("renk", "Renkler"),
    ICONS("ikon", "İkonlar"),
    SAVED("temalar", "Temalarım");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: COLOR
    }
}

/** System and Honor app colours, the icon theme and saved themes inside one shared scaffold. */
@Composable
fun ThemeHubScreen(nav: Navigator, initial: String?) {
    var tab by rememberSaveable { mutableStateOf(ThemeTab.of(initial)) }
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    val shizukuReady = status.isReady
    val activeColor = rememberActiveColor(shizukuReady)
    val iconsState = rememberIconsTabState(activeColor.state)
    val honor = rememberHonorColorsAction(
        onOpenIcons = { tab = ThemeTab.ICONS },
        onIconStyleChanged = { iconsState.style = it },
    )

    val colorState = rememberColorTabState(activeColor, honor, shizukuReady)
    val savedState = rememberSavedThemesState(nav)

    val tabs: @Composable () -> Unit = {
        PrimaryTabRow(selectedTabIndex = tab.ordinal, containerColor = Color.Transparent) {
            ThemeTab.entries.forEach { t ->
                Tab(selected = t == tab, onClick = { tab = t }, text = { Text(t.label) })
            }
        }
    }

    val subtitle = when (tab) {
        ThemeTab.COLOR -> "Telefonun ve Honor uygulamalarının rengini değiştirin"
        ThemeTab.ICONS -> "Tüm uygulama ikonlarını tek renkle temalandırın"
        ThemeTab.SAVED -> "Kaydettiğiniz ve içe aktardığınız temalar"
    }

    ToolScaffold(
        needsShizuku = true,
        header = tabs,
        title = THEME_HUB_TITLE,
        subtitle = subtitle,
        onBack = nav::back,
        actions = {
            if (tab == ThemeTab.SAVED) {
                IconButton(
                    onClick = { savedState.openDoc.launch(arrayOf("application/json", "application/octet-stream", "*/*")) },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.FileOpen, contentDescription = "Tema dosyası aç")
                }
            }
        },
        floatingActionButton = {
            if (tab == ThemeTab.SAVED) {
                ExtendedFloatingActionButton(
                    onClick = { nav.go(Screen.THEME_EDITOR) },
                    icon = { Icon(Icons.Rounded.Add, null) },
                    text = { Text("Yeni tema") },
                )
            }
        },
    ) {
        when (tab) {
            ThemeTab.COLOR -> colorTabContent(
                state = colorState,
                nav = nav,
                shizukuReady = shizukuReady,
                onOpenSaved = { tab = ThemeTab.SAVED },
            )
            ThemeTab.ICONS -> iconsTabContent(
                state = iconsState,
                sharedColor = activeColor.state,
                shizukuReady = shizukuReady,
            )
            ThemeTab.SAVED -> savedThemesContent(
                state = savedState,
                nav = nav,
            )
        }
    }

    ColorTabDialogs(colorState)
    IconsTabDialogs(iconsState, activeColor.state)
    honor.Dialogs()
}
