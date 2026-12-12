package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.features.icons.IconStyle
import com.savsir.honortoolbox.features.icons.IconsTabState
import com.savsir.honortoolbox.features.icons.iconsTabContent
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.Messenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.WarningCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Where the main colour is picked from in the System tab. */
enum class ColorSource(@StringRes val label: Int) {
    WALLPAPER(R.string.color_source_wallpaper),
    PRESET(R.string.color_source_preset),
    CUSTOM(R.string.color_source_custom),
}

/** State behind the System and Honor tabs: the shared colour, applying it and undoing it. */
@Stable
class ColorTabState internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val messenger: Messenger,
    val activeColor: ActiveColorController,
    val honor: HonorColorsAction,
) {
    var editingDark by mutableStateOf(false)
    var overlays by mutableStateOf<List<Pair<String, Boolean>>>(emptyList())
    var hasMonetBackup by mutableStateOf(MonetTheme.hasBackup(context))
    var steps by mutableStateOf<List<OverlayApplier.Step>?>(null)
    var busy by mutableStateOf<String?>(null)
    var techOpen by mutableStateOf(false)

    /** The phone's colours were changed with this app, so there is something to undo. */
    val changed: Boolean get() = overlays.isNotEmpty() || hasMonetBackup

    fun reload() {
        scope.launch {
            overlays = if (ShizukuManager.status.value.isReady) OverlayApplier.installed() else emptyList()
            hasMonetBackup = MonetTheme.hasBackup(context)
        }
    }

    fun applyToPhone(exact: Boolean) {
        val c = activeColor.state
        val theme = c.toThemeSpec()
        busy = str(R.string.theme_applying_color)
        scope.launch {
            try {
                steps = if (exact) OverlayApplier.apply(context, theme, setOf(ThemeRole.ACCENT))
                else MonetTheme.applySeed(context, c.light, c.style)
            } finally {
                busy = null
            }
            reload()
        }
    }

    fun resetColors() {
        busy = str(R.string.theme_resetting)
        scope.launch {
            val r = try {
                val monet = if (MonetTheme.hasBackup(context)) {
                    listOf(OverlayApplier.Step(str(R.string.theme_step_palette_reset), "settings put secure", MonetTheme.reset(context)))
                } else emptyList()
                monet + OverlayApplier.removeAll()
            } finally {
                busy = null
            }
            activeColor.resetToSystem()
            reload()
            when {
                r.isEmpty() -> messenger.show(str(R.string.theme_already_system))
                r.all { it.result.isSuccess } -> messenger.show(str(R.string.theme_reset_done))
                else -> steps = r
            }
        }
    }

    /** Takes the main colour from [uri]'s best colour, or the current wallpaper's when null. */
    fun useWallpaper(uri: Uri?) {
        scope.launch {
            val seeds = if (uri != null) WallpaperPalette.seeds(context, uri) else WallpaperPalette.seeds(context)
            seeds.firstOrNull()?.let(activeColor::pickWallpaperSeed)
        }
    }
}

@Composable
fun rememberColorTabState(
    activeColor: ActiveColorController,
    honor: HonorColorsAction,
    shizukuReady: Boolean,
): ColorTabState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messenger = LocalMessenger.current
    val state = remember(context, scope, messenger, activeColor, honor) {
        ColorTabState(context, scope, messenger, activeColor, honor)
    }
    LaunchedEffect(shizukuReady) {
        state.reload()
    }
    return state
}

/** Exact overlays can be written (root), so light and dark get their own colour. */
private fun exactColors(shizukuReady: Boolean) = shizukuReady && MonetTheme.overlaysPossible

/**
 * Monet tab: what Material You is, the colour its palette is made from and the palette style,
 * applied system-wide with the floating button.
 */
fun LazyListScope.monetTabContent(
    state: ColorTabState,
    shizukuReady: Boolean,
) {
    val exact = exactColors(shizukuReady)
    val c = state.activeColor.state

    if (!OverlayApplier.isSupported) {
        item(key = "monet-compat") {
            InfoText(stringResource(R.string.theme_needs_android12))
        }
    }

    item(key = "monet-info") {
        InfoCard(
            title = stringResource(R.string.monet_info_title),
            body = stringResource(R.string.monet_info_body) + "\n" +
                stringResource(if (exact) R.string.theme_system_exact else R.string.theme_system_monet),
        )
    }

    item(key = "monet-color-header") { SectionHeader(stringResource(R.string.theme_color_choice)) }
    item(key = "monet-color") { ColorChoiceCard(state, exact) }

    item(key = "monet-style-header") { SectionHeader(stringResource(R.string.theme_styles)) }
    item(key = "monet-style") {
        SegmentCard {
            MonetStyleChooser(
                seed = c.effectiveSeed(),
                selected = c.style,
                onSelect = { state.activeColor.setStyle(it, exact) },
            )
        }
    }

    item(key = "monet-status-header") { SectionHeader(stringResource(R.string.theme_status_header)) }
    item(key = "monet-status") {
        StatusCard(state, shizukuReady)
    }
}

/** A short explanation at the top of a tab: an info icon, a title and a few lines. */
@Composable
private fun InfoCard(title: String, body: String) {
    SegmentCard(modifier = Modifier.padding(top = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * The shared colour, picked from the wallpaper ([wallpaper] when an image stands in for it), a
 * ready-made swatch or a custom picker; with exact overlays (root) light and dark are picked
 * separately.
 */
@Composable
private fun ColorChoiceCard(state: ColorTabState, exact: Boolean, wallpaper: Uri? = null) {
    val c = state.activeColor.state
    var source by rememberSaveable { mutableStateOf(ColorSource.WALLPAPER) }
    SegmentCard {
        ConnectedChoiceRow(ColorSource.entries, source, { source = it }) { stringResource(it.label) }
        if (exact) {
            ConnectedChoiceRow(listOf(false, true), state.editingDark, { state.editingDark = it }) {
                stringResource(if (it) R.string.theme_dark else R.string.theme_light)
            }
        }
        val argb = if (exact && state.editingDark) c.dark else c.light
        val pick: (Long) -> Unit = { state.activeColor.pickColor(it, state.editingDark, exact) }
        when (source) {
            ColorSource.WALLPAPER -> WallpaperColorChooser(
                onPick = { seed -> state.activeColor.pickWallpaperSeed(seed) },
                selectedSeed = c.seed,
                style = c.style,
                source = wallpaper,
            )
            ColorSource.PRESET -> SwatchesRow(argb = argb, onSelect = pick)
            ColorSource.CUSTOM -> ColorPicker(argb = argb, onChange = pick, showAlpha = false, showSwatches = false)
        }
        if (source != ColorSource.CUSTOM) CurrentColorLine(argb)
    }
}

/** What the phone uses right now, with the way back when this app changed it. */
@Composable
private fun StatusCard(state: ColorTabState, shizukuReady: Boolean) {
    SegmentCard(
        color = if (state.changed) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(if (state.changed) R.string.theme_status_changed else R.string.theme_status_system),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (state.changed) {
                TextButton(enabled = shizukuReady, onClick = state::resetColors) {
                    Text(stringResource(R.string.theme_reset_short))
                }
            }
        }
    }
}

@Composable
private fun CurrentColorLine(argb: Long) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ColorPreviewSwatch(argb = argb, showAlpha = false, size = 28.dp)
        Text(formatColorHex(argb, false), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * Honor tab: everything that goes into the Theme Manager colour theme — the wallpaper, the
 * colour (shared with the Monet tab, taken from that wallpaper), how it is spread over the areas,
 * each area's own colour and the icons, which are always bundled. It is built with the floating
 * button.
 */
fun LazyListScope.honorTabContent(
    state: ColorTabState,
    icons: IconsTabState,
    shizukuReady: Boolean,
) {
    val honor = state.honor
    val controller = state.activeColor
    val c = controller.state
    val colorTheme = c.toThemeSpec()
    val exact = exactColors(shizukuReady)

    if (!honor.available) {
        item(key = "honor-missing") {
            WarningCard(stringResource(R.string.icons_no_theme_manager), stringResource(R.string.theme_honor_missing))
        }
    }
    item(key = "honor-info") {
        InfoCard(
            title = stringResource(R.string.honor_info_title),
            body = stringResource(R.string.theme_honor_body),
        )
    }

    item(key = "honor-wallpaper-header") { SectionHeader(stringResource(R.string.common_wallpaper)) }
    item(key = "honor-wallpaper") {
        SegmentCard {
            HonorWallpaperOption(honor.options, showTitle = false, onChange = state::useWallpaper)
            Text(
                stringResource(R.string.hnt_wallpaper_colors),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    item(key = "honor-color-header") { SectionHeader(stringResource(R.string.theme_color_choice)) }
    item(key = "honor-color") { ColorChoiceCard(state, exact, wallpaper = honor.options.picked) }

    item(key = "honor-style-header") { SectionHeader(stringResource(R.string.theme_styles)) }
    item(key = "honor-style") {
        SegmentCard {
            HarmonyChooser(c, c.harmony, controller::setHarmony)
        }
    }

    item(key = "honor-regions-header") { SectionHeader(stringResource(R.string.regions_header)) }
    item(key = "honor-regions") {
        SegmentCard {
            RegionColorsContent(
                theme = colorTheme,
                canReset = c.regions.isNotEmpty() || c.harmony != null,
                onSetColor = { region, argb, dark -> controller.setRegionColor(region, argb, dark, exact = dark) },
                onClear = controller::clearRegion,
                onClearAll = controller::clearRegions,
                included = honor.groups,
                onIncluded = honor::setIncluded,
            )
        }
    }

    item(key = "honor-icons-header") { SectionHeader(stringResource(R.string.theme_tab_icons)) }
    iconsTabContent(
        state = icons,
        sharedColor = c,
        shizukuReady = shizukuReady,
    )
    if (!shizukuReady) {
        item(key = "honor-shizuku") { InfoText(stringResource(R.string.hnt_needs_shizuku)) }
    }
}

/** Builds the Honor theme from the shared colour, or says why it can't yet. */
fun ColorTabState.buildHonor(shizukuReady: Boolean, iconStyle: IconStyle, messenger: Messenger) {
    when {
        !honor.available -> messenger.show(str(R.string.theme_honor_missing))
        !shizukuReady -> messenger.show(str(R.string.hnt_needs_shizuku))
        honor.building -> Unit
        else -> honor.build(activeColor.state.toThemeSpec(), iconStyle, activeColor.state)
    }
}

/** Applies the main colour system-wide, or says why it can't. */
fun ColorTabState.applySystem(shizukuReady: Boolean, messenger: Messenger) {
    when {
        !OverlayApplier.isSupported -> messenger.show(str(R.string.theme_needs_android12))
        !shizukuReady -> messenger.show(str(R.string.theme_needs_shizuku))
        else -> applyToPhone(exactColors(shizukuReady))
    }
}

@Composable
fun ColorTabDialogs(state: ColorTabState) {
    state.busy?.let { ApplyingDialog(it) }
    state.steps?.let { StepsDialog(it) { state.steps = null } }
    if (state.techOpen) TechDialog(state) { state.techOpen = false }
}

/** How the colour reaches the system, the command it runs and the overlays this app installed. */
@Composable
private fun TechDialog(state: ColorTabState, onDismiss: () -> Unit) {
    val c = state.activeColor.state
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.common_tech_details)) },
        text = {
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.theme_tech_body), style = MaterialTheme.typography.bodySmall)
                    Text(
                        "cmd overlay fabricate --user 0 --target android --name htb_accent_light_0 " +
                            "android:color/accent_device_default_light 0x1c 0x%08x".format(c.light and 0xFFFFFFFF),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (state.overlays.isNotEmpty()) {
                        Text(stringResource(R.string.theme_active_overlays), style = MaterialTheme.typography.titleSmall)
                        state.overlays.forEach { (id, on) ->
                            Text("${if (on) "●" else "○"} $id", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } },
    )
}
