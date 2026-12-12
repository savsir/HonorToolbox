package com.savsir.honortoolbox.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ChangeJournal
import com.savsir.honortoolbox.features.backup.DriftCard
import com.savsir.honortoolbox.features.backup.JournalProblemCard
import com.savsir.honortoolbox.features.backup.rememberDrift
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.ShapedIcon
import com.savsir.honortoolbox.ui.components.ShizukuCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors
import androidx.compose.material3.ListItemDefaults

private data class Entry(
    val screen: Screen,
    val icon: ImageVector,
    @StringRes val title: Int,
    @StringRes val subtitle: Int,
    val arg: String? = null,
)

private data class Section(@StringRes val title: Int, val polygon: RoundedPolygon, val entries: List<Entry>)

private val sections = listOf(
    Section(
        R.string.home_section_look, MaterialShapes.Flower, listOf(
            Entry(Screen.WALLPAPER, Icons.Rounded.Wallpaper, R.string.home_wallpaper, R.string.home_wallpaper_sub),
            Entry(Screen.THEMES, Icons.Rounded.Palette, R.string.home_themes, R.string.home_themes_sub),
        )
    ),
    Section(
        R.string.home_section_system, MaterialShapes.Cookie6Sided, listOf(
            Entry(Screen.PERFORMANCE, Icons.Rounded.Bolt, R.string.home_performance, R.string.home_performance_sub),
            Entry(Screen.NETWORK, Icons.Rounded.SettingsInputAntenna, R.string.home_network, R.string.home_network_sub),
            Entry(Screen.CALL_RECORDING, Icons.Rounded.Call, R.string.home_call_recording, R.string.home_call_recording_sub),
            Entry(Screen.UPDATE_BLOCKER, Icons.Rounded.Block, R.string.home_update_blocker, R.string.home_update_blocker_sub),
        )
    ),
    Section(
        R.string.home_section_privacy, MaterialShapes.Clover4Leaf, listOf(
            Entry(Screen.PRIVACY, Icons.Rounded.Campaign, R.string.home_privacy, R.string.home_privacy_sub),
            Entry(Screen.DEBLOAT, Icons.Rounded.DeleteSweep, R.string.home_debloat, R.string.home_debloat_sub),
        )
    ),
    Section(
        R.string.home_section_advanced, MaterialShapes.Cookie9Sided, listOf(
            Entry(Screen.BACKUP, Icons.Rounded.SettingsBackupRestore, R.string.backup_title, R.string.home_backup_sub),
            Entry(Screen.ADVANCED, Icons.Rounded.Search, R.string.advanced_title, R.string.home_advanced_sub),
        )
    ),
    Section(
        R.string.settings_app, MaterialShapes.Sunny, listOf(
            Entry(Screen.SETTINGS, Icons.Rounded.Settings, R.string.settings_title, R.string.home_settings_sub),
        )
    ),
)

@Composable
fun HomeScreen(nav: Navigator) {
    val device = LocalContext.current.app.device
    val drift = rememberDrift()
    val journalProblem by ChangeJournal.storageProblem.collectAsStateWithLifecycle()

    ToolScaffold(
        title = "Honor Toolbox",
        subtitle = device.summary,
    ) {
        item(key = "shizuku") { ShizukuCard(onOpenSetup = { nav.go(Screen.SHIZUKU_SETUP) }) }
        journalProblem?.let { p -> item(key = "journal-problem") { JournalProblemCard(p) } }
        if (drift.changes.isNotEmpty()) item(key = "drift") { DriftCard(drift, onDetails = { nav.go(Screen.BACKUP) }) }
        sections.forEach { section ->
            item(key = section.title) { SectionHeader(stringResource(section.title)) }
            section.entries.forEachIndexed { i, e ->
                item(key = e.screen.name + (e.arg ?: "")) {
                    SegmentedListItem(
                        onClick = { nav.go(e.screen, e.arg) },
                        shapes = ListItemDefaults.segmentedShapes(i, section.entries.size),
                        colors = segmentColors(),
                        leadingContent = { ShapedIcon(e.icon, polygon = section.polygon, size = 44.dp) },
                        trailingContent = {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(24.dp))
                        },
                        supportingContent = { Text(stringResource(e.subtitle), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    ) {
                        Text(stringResource(e.title))
                    }
                }
            }
        }
    }
}
