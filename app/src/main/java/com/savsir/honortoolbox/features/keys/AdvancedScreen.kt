package com.savsir.honortoolbox.features.keys

import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.savsir.honortoolbox.ui.Navigator

/** The tools behind "Gelişmiş araçlar", in tab order; [id] is the route argument. */
enum class AdvancedTab(val id: String, val label: String) {
    HUNTER("hunter", "Ayar avcısı"),
    KEYS("keys", "Ayar listesi"),
    COMPAT("compat", "Uyumluluk");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: HUNTER
    }
}

/** Setting hunter, key database and compatibility scan as tabs of one screen. */
@Composable
fun AdvancedScreen(nav: Navigator, initial: String?) {
    var tab by rememberSaveable { mutableStateOf(AdvancedTab.of(initial)) }
    val tabs: @Composable () -> Unit = {
        PrimaryTabRow(selectedTabIndex = tab.ordinal, containerColor = Color.Transparent) {
            AdvancedTab.entries.forEach { t ->
                Tab(selected = t == tab, onClick = { tab = t }, text = { Text(t.label) })
            }
        }
    }
    when (tab) {
        AdvancedTab.HUNTER -> SettingHunterScreen(nav, tabs)
        AdvancedTab.KEYS -> KeyDatabaseScreen(nav, tabs)
        AdvancedTab.COMPAT -> CompatibilityScreen(nav, tabs)
    }
}
