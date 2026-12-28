package com.savsir.honortoolbox.features.settings

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.BuildConfig
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.AppLanguage
import com.savsir.honortoolbox.core.AppSettings
import com.savsir.honortoolbox.core.ThemeMode
import com.savsir.honortoolbox.features.backup.AutoReapply
import com.savsir.honortoolbox.features.theme.WallpaperWatch
import com.savsir.honortoolbox.ui.AboutDialog
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShapedIcon
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.rememberLauncher
import com.savsir.honortoolbox.ui.components.segmentColors
import com.savsir.honortoolbox.ui.components.segmentShape
import com.savsir.honortoolbox.ui.components.urlIntent

/** The app's own preferences: language, look, automatic re-apply and app updates. */
@Composable
fun SettingsScreen(nav: Navigator) {
    val context = LocalContext.current
    val launch = rememberLauncher()
    val themeMode by AppSettings.themeMode.collectAsStateWithLifecycle()
    val dynamicColor by AppSettings.dynamicColor.collectAsStateWithLifecycle()
    val language = remember { AppSettings.language(context) }
    var autoReapply by remember { mutableStateOf(AutoReapply.isEnabled(context)) }
    var wallpaperWatch by remember { mutableStateOf(WallpaperWatch.isEnabled(context)) }
    var showAbout by remember { mutableStateOf(false) }

    // Turning re-apply on asks for notifications; it stays on without them, only silent
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun setAutoReapply(on: Boolean) {
        AutoReapply.setEnabled(context, on)
        autoReapply = on
        if (on && !AutoReapply.canNotify(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun setWallpaperWatch(on: Boolean) {
        WallpaperWatch.setEnabled(context, on)
        wallpaperWatch = on
        if (on && !AutoReapply.canNotify(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val changesCount = if (WallpaperWatch.isSupported) 3 else 2

    val cs = MaterialTheme.colorScheme
    ToolScaffold(
        title = stringResource(R.string.settings_title),
        onBack = nav::back,
        showCommandLog = true,
    ) {
        item(key = "language-header") { SectionHeader(stringResource(R.string.settings_language)) }
        item(key = "language") {
            SegmentCard {
                ConnectedChoiceRow(
                    options = AppLanguage.entries,
                    selected = language,
                    onSelect = { if (it != language) AppSettings.setLanguage(context as Activity, it) },
                ) { it.nativeName ?: stringResource(it.labelRes!!) }
                if (AppSettings.systemLanguageSettings) {
                    CardNote(stringResource(R.string.settings_language_hint))
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        )
                    }) { Text(stringResource(R.string.settings_language_system_screen)) }
                }
            }
        }

        item(key = "look-header") { SectionHeader(stringResource(R.string.settings_appearance)) }
        val lookCount = if (AppSettings.dynamicColorAvailable) 2 else 1
        item(key = "theme") {
            SegmentCard(shape = segmentShape(0, lookCount)) {
                Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleMedium)
                ConnectedChoiceRow(
                    options = ThemeMode.entries,
                    selected = themeMode,
                    onSelect = { AppSettings.setThemeMode(context, it) },
                ) { stringResource(it.labelRes) }
            }
        }
        if (AppSettings.dynamicColorAvailable) item(key = "dynamic") {
            SwitchRow(
                index = 1, count = lookCount,
                icon = Icons.Rounded.ColorLens,
                polygon = MaterialShapes.Flower,
                iconContainer = cs.primaryContainer,
                iconContent = cs.onPrimaryContainer,
                title = stringResource(R.string.settings_dynamic_color),
                subtitle = stringResource(R.string.settings_dynamic_color_sub),
                checked = dynamicColor,
                onChange = { AppSettings.setDynamicColor(context, it) },
            )
        }

        item(key = "changes-header") { SectionHeader(stringResource(R.string.settings_changes)) }
        item(key = "auto-reapply") {
            SwitchRow(
                index = 0, count = changesCount,
                icon = Icons.Rounded.Autorenew,
                polygon = MaterialShapes.Cookie6Sided,
                iconContainer = cs.tertiaryContainer,
                iconContent = cs.onTertiaryContainer,
                title = stringResource(R.string.auto_reapply_title),
                subtitle = stringResource(R.string.settings_auto_reapply_sub),
                checked = autoReapply,
                onChange = ::setAutoReapply,
            )
        }
        if (WallpaperWatch.isSupported) item(key = "wallpaper-watch") {
            SwitchRow(
                index = 1, count = changesCount,
                icon = Icons.Rounded.Wallpaper,
                polygon = MaterialShapes.Clover4Leaf,
                iconContainer = cs.tertiaryContainer,
                iconContent = cs.onTertiaryContainer,
                title = stringResource(R.string.wallpaper_watch_setting),
                subtitle = stringResource(R.string.wallpaper_watch_setting_sub),
                checked = wallpaperWatch,
                onChange = ::setWallpaperWatch,
            )
        }
        item(key = "backup") {
            LinkRow(
                changesCount - 1, changesCount, Icons.Rounded.SettingsBackupRestore,
                MaterialShapes.Cookie9Sided, cs.secondaryContainer, cs.onSecondaryContainer,
                stringResource(R.string.backup_title), null,
            ) { nav.go(Screen.BACKUP) }
        }

        item(key = "app-header") { SectionHeader(stringResource(R.string.settings_app)) }
        item(key = "update") {
            LinkRow(
                0, 4, Icons.Rounded.SystemUpdate,
                MaterialShapes.Cookie6Sided, cs.primaryContainer, cs.onPrimaryContainer,
                stringResource(R.string.app_update_title),
                stringResource(R.string.app_update_version, BuildConfig.VERSION_NAME),
            ) { nav.go(Screen.APP_UPDATE) }
        }
        item(key = "setup") {
            LinkRow(
                1, 4, Icons.Rounded.Build,
                MaterialShapes.Cookie9Sided, cs.secondaryContainer, cs.onSecondaryContainer,
                stringResource(R.string.setup_assistant), null,
            ) { nav.go(Screen.SHIZUKU_SETUP) }
        }
        item(key = "support") {
            LinkRow(
                2, 4, Icons.Rounded.Forum,
                MaterialShapes.Clover4Leaf, cs.tertiaryContainer, cs.onTertiaryContainer,
                stringResource(R.string.support_title),
                stringResource(R.string.support_sub),
            ) { launch(urlIntent(BuildConfig.SUPPORT_URL)) }
        }
        item(key = "about") {
            LinkRow(
                3, 4, Icons.Rounded.Info,
                MaterialShapes.Sunny, cs.secondaryContainer, cs.onSecondaryContainer,
                stringResource(R.string.home_about), null,
            ) { showAbout = true }
        }
    }
    if (showAbout) AboutDialog(onDismiss = { showAbout = false })
}

@Composable
private fun SwitchRow(
    index: Int,
    count: Int,
    icon: ImageVector,
    polygon: RoundedPolygon,
    iconContainer: Color,
    iconContent: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    SegmentedListItem(
        onClick = { onChange(!checked) },
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = segmentColors(),
        leadingContent = { ShapedIcon(icon, polygon = polygon, container = iconContainer, content = iconContent) },
        trailingContent = { ToolSwitch(checked = checked, onCheckedChange = onChange) },
        supportingContent = { Text(subtitle) },
    ) {
        Text(title)
    }
}

@Composable
private fun LinkRow(
    index: Int,
    count: Int,
    icon: ImageVector,
    polygon: RoundedPolygon,
    iconContainer: Color,
    iconContent: Color,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = segmentColors(),
        leadingContent = { ShapedIcon(icon, polygon = polygon, container = iconContainer, content = iconContent) },
        trailingContent = {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(24.dp))
        },
        supportingContent = subtitle?.let { { Text(it) } },
    ) {
        Text(title)
    }
}
