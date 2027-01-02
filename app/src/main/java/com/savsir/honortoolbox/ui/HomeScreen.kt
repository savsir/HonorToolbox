package com.savsir.honortoolbox.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

private data class Entry(
    val screen: Screen,
    val icon: ImageVector,
    @StringRes val title: Int,
    @StringRes val subtitle: Int,
    val arg: String? = null,
)

private enum class SectionTone { PRIMARY, SECONDARY, TERTIARY }

private data class Section(
    @StringRes val title: Int,
    val polygon: RoundedPolygon,
    val tone: SectionTone,
    val entries: List<Entry>,
)

/** Listed under the theme and wallpaper cards. */
private val lookSection = Section(
    R.string.home_section_look, MaterialShapes.Flower, SectionTone.PRIMARY, listOf(
        Entry(Screen.TRANSPARENCY, Icons.Rounded.BlurOn, R.string.glass_title, R.string.home_glass_sub),
        Entry(Screen.AOD, Icons.Rounded.AccessTime, R.string.aod_title, R.string.home_aod_sub),
        Entry(Screen.ISLAND_LIGHT, Icons.Rounded.AutoAwesome, R.string.island_title, R.string.home_island_sub),
        Entry(Screen.NOTIFICATION_LIGHT, Icons.Rounded.NotificationsActive, R.string.notif_light_title, R.string.home_notif_light_sub),
        Entry(Screen.THEME_SCHEDULE, Icons.Rounded.Brightness4, R.string.theme_schedule_title, R.string.home_theme_schedule_sub),
    )
)

private val sections = listOf(
    Section(
        R.string.home_section_system, MaterialShapes.Cookie6Sided, SectionTone.PRIMARY, listOf(
            Entry(Screen.NETWORK, Icons.Rounded.SettingsInputAntenna, R.string.home_network, R.string.home_network_sub),
            Entry(Screen.VOLUME_SKIP, Icons.Rounded.MusicNote, R.string.volume_skip_title, R.string.home_volume_skip_sub),
            Entry(Screen.QUICK_TILES, Icons.Rounded.DashboardCustomize, R.string.quick_tiles_title, R.string.home_quick_tiles_sub),
            Entry(Screen.UPDATE_BLOCKER, Icons.Rounded.Block, R.string.home_update_blocker, R.string.home_update_blocker_sub),
        )
    ),
    Section(
        R.string.home_section_privacy, MaterialShapes.Clover4Leaf, SectionTone.TERTIARY, listOf(
            Entry(Screen.PRIVACY, Icons.Rounded.Campaign, R.string.home_privacy, R.string.home_privacy_sub),
            Entry(Screen.DEBLOAT, Icons.Rounded.DeleteSweep, R.string.home_debloat, R.string.home_debloat_sub),
            Entry(Screen.WORK_PROFILE, Icons.Rounded.Work, R.string.profile_title, R.string.home_profile_sub),
        )
    ),
    Section(
        R.string.home_section_advanced, MaterialShapes.Cookie9Sided, SectionTone.SECONDARY, listOf(
            Entry(Screen.BACKUP, Icons.Rounded.SettingsBackupRestore, R.string.backup_title, R.string.home_backup_sub),
            Entry(Screen.ADVANCED, Icons.Rounded.Search, R.string.advanced_title, R.string.home_advanced_sub),
        )
    ),
)

@Composable
fun HomeScreen(nav: Navigator) {
    val device = LocalContext.current.app.device
    val drift = rememberDrift()
    val journalProblem by ChangeJournal.storageProblem.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme

    ToolScaffold(
        title = "Honor Toolbox",
        subtitle = device.summary,
        showCommandLog = false,
        actions = {
            IconButton(
                onClick = { nav.go(Screen.SETTINGS) },
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.settings_title))
            }
        },
    ) {
        item(key = "shizuku") { ShizukuCard(onOpenSetup = { nav.go(Screen.SHIZUKU_SETUP) }) }
        journalProblem?.let { p -> item(key = "journal-problem") { JournalProblemCard(p) } }
        if (drift.changes.isNotEmpty()) item(key = "drift") { DriftCard(drift, onDetails = { nav.go(Screen.BACKUP) }) }

        item(key = "look-header") { SectionHeader(stringResource(lookSection.title)) }
        item(key = "look-bento") {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HeroToolCard(
                    title = stringResource(R.string.home_themes),
                    subtitle = stringResource(R.string.home_themes_sub),
                    icon = Icons.Rounded.Palette,
                    polygon = MaterialShapes.Flower,
                    container = cs.primaryContainer,
                    contentColor = cs.onPrimaryContainer,
                    iconContainer = cs.primary,
                    iconContent = cs.onPrimary,
                    onClick = { nav.go(Screen.THEMES) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                HeroToolCard(
                    title = stringResource(R.string.home_wallpaper),
                    subtitle = stringResource(R.string.home_wallpaper_sub),
                    icon = Icons.Rounded.Wallpaper,
                    polygon = MaterialShapes.Clover4Leaf,
                    container = cs.tertiaryContainer,
                    contentColor = cs.onTertiaryContainer,
                    iconContainer = cs.tertiary,
                    iconContent = cs.onTertiary,
                    onClick = { nav.go(Screen.WALLPAPER) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }

        sectionEntries(lookSection, nav)

        sections.forEach { section ->
            item(key = section.title) { SectionHeader(stringResource(section.title)) }
            sectionEntries(section, nav)
        }
    }
}

private fun LazyListScope.sectionEntries(section: Section, nav: Navigator) {
    section.entries.forEachIndexed { i, e ->
        item(key = e.screen.name + (e.arg ?: "")) {
            val cs = MaterialTheme.colorScheme
            val (iconBg, iconFg) = when (section.tone) {
                SectionTone.PRIMARY -> cs.primaryContainer to cs.onPrimaryContainer
                SectionTone.SECONDARY -> cs.secondaryContainer to cs.onSecondaryContainer
                SectionTone.TERTIARY -> cs.tertiaryContainer to cs.onTertiaryContainer
            }
            SegmentedListItem(
                onClick = { nav.go(e.screen, e.arg) },
                shapes = ListItemDefaults.segmentedShapes(i, section.entries.size),
                colors = segmentColors(),
                leadingContent = {
                    ShapedIcon(
                        e.icon,
                        polygon = section.polygon,
                        container = iconBg,
                        content = iconFg,
                        size = 44.dp,
                    )
                },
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

@Composable
private fun HeroToolCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    polygon: RoundedPolygon,
    container: Color,
    contentColor: Color,
    iconContainer: Color,
    iconContent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        color = container,
        contentColor = contentColor,
        modifier = modifier.heightIn(min = 152.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxHeight().padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                ShapedIcon(
                    icon = icon,
                    polygon = polygon,
                    container = iconContainer,
                    content = iconContent,
                    size = 46.dp,
                )
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = contentColor.copy(alpha = 0.65f),
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.82f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
