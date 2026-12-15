package com.savsir.honortoolbox.features.keys

import androidx.annotation.StringRes
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FabPosition
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.ExpressiveFloatingTabBar
import com.savsir.honortoolbox.ui.components.FloatingTabItem
import com.savsir.honortoolbox.ui.components.ToolScaffold

/** The tools behind "Gelişmiş araçlar", in tab order; [id] is the route argument. */
enum class AdvancedTab(
    val id: String,
    @StringRes val label: Int,
    @StringRes val subtitle: Int,
    val icon: ImageVector,
) {
    HUNTER("hunter", R.string.hunter_title, R.string.hunter_subtitle, Icons.Rounded.Search),
    KEYS("keys", R.string.keys_tab, R.string.keys_subtitle, Icons.Rounded.Key),
    COMPAT("compat", R.string.compat_tab, R.string.compat_subtitle, Icons.Rounded.FactCheck);

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: HUNTER
    }
}

/** Setting hunter, key database and compatibility scan inside one unified scaffold with a floating pill tab bar. */
@Composable
fun AdvancedScreen(nav: Navigator, initial: String?) {
    var tab by rememberSaveable { mutableStateOf(AdvancedTab.of(initial)) }
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    val hunterState = rememberSettingHunterState(active = tab == AdvancedTab.HUNTER)
    val keysState = rememberKeyDatabaseState()
    val compatState = rememberCompatibilityState()

    val hunterListState = rememberLazyListState()
    val keysListState = rememberLazyListState()
    val compatListState = rememberLazyListState()
    val topBarState = rememberTopAppBarState()

    val activeListState = when (tab) {
        AdvancedTab.HUNTER -> hunterListState
        AdvancedTab.KEYS -> keysListState
        AdvancedTab.COMPAT -> compatListState
    }

    ToolScaffold(
        needsShizuku = tab != AdvancedTab.KEYS,
        showCommandLog = true,
        title = stringResource(R.string.advanced_title),
        subtitle = stringResource(tab.subtitle),
        onBack = nav::back,
        listState = activeListState,
        topBarState = topBarState,
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            ExpressiveFloatingTabBar(
                items = AdvancedTab.entries.map { FloatingTabItem(it, stringResource(it.label), it.icon) },
                selected = tab,
                onSelect = { tab = it },
            )
        },
    ) {
        when (tab) {
            AdvancedTab.HUNTER -> settingHunterItems(hunterState, ready = status.isReady)
            AdvancedTab.KEYS -> keyDatabaseItems(keysState)
            AdvancedTab.COMPAT -> compatibilityItems(compatState, ready = status.isReady)
        }
    }

    SettingHunterDialogs(hunterState)
}
