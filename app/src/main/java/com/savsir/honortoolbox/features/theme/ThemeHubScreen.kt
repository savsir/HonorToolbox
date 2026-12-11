package com.savsir.honortoolbox.features.theme

import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.savsir.honortoolbox.features.icons.IconsScreen
import com.savsir.honortoolbox.ui.Navigator

/** The tabs behind "Tema ve renkler", in tab order; [id] is the route argument. */
enum class ThemeTab(val id: String, val label: String) {
    COLOR("renk", "Renk"),
    ICONS("ikon", "İkonlar"),
    SAVED("temalar", "Temalarım");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: COLOR
    }
}

/** System and Honor app colours, the icon theme and saved themes as tabs of one screen. */
@Composable
fun ThemeHubScreen(nav: Navigator, initial: String?) {
    var tab by rememberSaveable { mutableStateOf(ThemeTab.of(initial)) }
    val tabs: @Composable () -> Unit = {
        PrimaryTabRow(selectedTabIndex = tab.ordinal, containerColor = Color.Transparent) {
            ThemeTab.entries.forEach { t ->
                Tab(selected = t == tab, onClick = { tab = t }, text = { Text(t.label) })
            }
        }
    }
    when (tab) {
        ThemeTab.COLOR -> ColorTab(nav, tabs, onOpenSaved = { tab = ThemeTab.SAVED })
        ThemeTab.ICONS -> IconsScreen(nav, tabs)
        ThemeTab.SAVED -> SavedThemesTab(nav, tabs)
    }
}
