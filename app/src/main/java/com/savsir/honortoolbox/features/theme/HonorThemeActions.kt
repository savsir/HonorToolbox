package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.features.icons.IconPack
import com.savsir.honortoolbox.features.icons.IconStyle
import com.savsir.honortoolbox.features.wallpaper.CurrentWallpaper
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.Messenger
import com.savsir.honortoolbox.ui.components.ToolSwitch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The two kinds of .hnt file this app puts into Honor's Theme Manager. */
enum class HntKind(val title: String) {
    COLORS(HonorColorPack.TITLE),
    ICONS(IconPack.TITLE);
}

/**
 * "Your theme is in Theme Manager, here is how to apply it", with numbered steps and a button
 * that opens Theme Manager. [note] is shown after the steps, e.g. when the wallpaper was missing.
 */
@Composable
fun ThemeManagerReadyDialog(
    kind: HntKind,
    withIcons: Boolean = false,
    note: String? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val body = buildString {
        when {
            kind == HntKind.COLORS && withIcons -> {
                append(str(R.string.hnt_steps_colors_icons, kind.title))
            }
            kind == HntKind.COLORS -> {
                append(str(R.string.hnt_steps_colors, kind.title))
            }
            else -> {
                append(str(R.string.hnt_steps_icons, kind.title))
            }
        }
        if (note != null) append("\n\n$note")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    kind == HntKind.COLORS && withIcons -> stringResource(R.string.hnt_ready_colors_icons)
                    kind == HntKind.COLORS -> stringResource(R.string.hnt_ready_colors)
                    else -> stringResource(R.string.hnt_ready_icons)
                }
            )
        },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                if (!ThemeManagerFiles.open(context)) messenger.show(str(R.string.hnt_open_failed))
            }) { Text(stringResource(R.string.hnt_open_theme_manager)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } },
    )
}

/**
 * What goes into the Honor colour theme besides its colours: whether the user's themed icons are
 * bundled (remembered between builds) and which wallpaper it carries ([picked] from the gallery,
 * null for the current one). Shown by [HonorIconsOption] and [HonorWallpaperOption].
 */
@Stable
class HonorPackOptions internal constructor(private val context: Context) {
    var includeIcons by mutableStateOf(prefs(context).getBoolean(KEY_INCLUDE_ICONS, false))
        private set
    var picked by mutableStateOf<Uri?>(null)

    fun changeIncludeIcons(on: Boolean) {
        includeIcons = on
        prefs(context).edit { putBoolean(KEY_INCLUDE_ICONS, on) }
    }

    companion object {
        internal fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        internal const val PREFS = "honor_pack_prefs"
        private const val KEY_INCLUDE_ICONS = "include_icons"
    }
}

/**
 * Builds the Honor colour theme (.hnt) from a [ThemeSpec] and copies it into Theme Manager:
 * optionally bundles the user's themed icons, adds the wallpaper, shows progress, then clear
 * numbered steps to apply. [groups] are the areas the theme colours; they are chosen next to the
 * area colours and kept between visits. Call [Dialogs] once in the screen.
 */
@Stable
class HonorColorsAction internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val messenger: Messenger,
    private val onOpenIcons: (() -> Unit)? = null,
) {
    /** Honor's Theme Manager is installed, so a colour theme can be added. */
    val available: Boolean = ThemeManagerFiles.isInstalled(context)

    val options = HonorPackOptions(context)

    /** Areas the Honor theme colours; the others keep the phone's own colour. */
    var groups by mutableStateOf(loadGroups())
        private set

    var building by mutableStateOf(false)
        private set

    private var pending by mutableStateOf<ThemeSpec?>(null)
    private var iconProgress by mutableStateOf<Pair<Int, Int>?>(null)
    private var done by mutableStateOf(false)
    private var builtWithIcons by mutableStateOf(false)

    /** The last theme was built without the wallpaper, which could not be read. */
    private var wallpaperMissing by mutableStateOf(false)

    fun setIncluded(region: ThemeRegion, on: Boolean) {
        groups = if (on) groups + region else groups - region
        val excluded = ThemeRegion.entries.filter { it !in groups }.map { it.id }.toSet()
        HonorPackOptions.prefs(context).edit { putStringSet(KEY_EXCLUDED, excluded) }
    }

    private fun loadGroups(): Set<ThemeRegion> {
        val excluded = HonorPackOptions.prefs(context).getStringSet(KEY_EXCLUDED, emptySet()).orEmpty()
        return HonorColorPack.ALL_REGIONS.filterTo(mutableSetOf()) { it.id !in excluded }
    }

    /** Opens a short sheet for [theme] with the icon and wallpaper options, then builds it. */
    fun start(theme: ThemeSpec) {
        pending = theme
    }

    /**
     * Builds [theme] with the current [options] and [groups] at once. [sharedColor] colours the
     * bundled icons; without it they take the theme's accent.
     */
    fun build(
        theme: ThemeSpec,
        iconStyle: IconStyle = IconStyle.load(context),
        sharedColor: ActiveColor? = null,
    ) {
        if (groups.isEmpty()) {
            messenger.show(str(R.string.hnt_no_groups))
            return
        }
        val includeIcons = options.includeIcons
        val wallpaper = options.picked
        val regions = groups
        building = true
        builtWithIcons = includeIcons
        scope.launch {
            var iconBundle: IconPack.IconsBundle? = null
            try {
                runCatching {
                    if (includeIcons) {
                        val effectiveShared = sharedColor ?: ActiveColor(
                            light = theme.color(ThemeRole.ACCENT, Variant.LIGHT),
                            dark = theme.color(ThemeRole.ACCENT, Variant.DARK),
                            style = theme.style,
                            seed = theme.color(ThemeRole.ACCENT, Variant.LIGHT).toInt(),
                            hasUserSelection = true,
                        )
                        iconProgress = 0 to 0
                        iconBundle = IconPack.buildIconsBundle(
                            context = context,
                            style = iconStyle,
                            shared = effectiveShared,
                            collectPreview = false,
                        ) { d, t -> iconProgress = d to t }
                        iconProgress = null
                    }
                    // A whole theme replaces the home wallpaper with its own, so it carries one:
                    // the picked image, else the current wallpaper
                    val jpeg = withContext(Dispatchers.IO) {
                        if (wallpaper != null) {
                            CurrentWallpaper.jpegFromUri(context, wallpaper) ?: error(str(R.string.hnt_image_open_failed))
                        } else CurrentWallpaper.readJpeg(context)
                    }
                    wallpaperMissing = jpeg == null
                    ThemeManagerFiles.install(HonorColorPack.build(context, theme, regions, jpeg, iconBundle))
                }
                    .onSuccess { r -> if (r.isSuccess) done = true else messenger.result(r) }
                    .onFailure { messenger.show(str(R.string.hnt_build_failed, it.message.orEmpty())) }
            } finally {
                iconProgress = null
                iconBundle?.recyclePreviews()
                building = false
            }
        }
    }

    @Composable
    fun Dialogs() {
        pending?.let { theme ->
            HonorPackSheet(
                action = this,
                onOpenIcons = onOpenIcons,
                onDismiss = { pending = null },
                onBuild = {
                    pending = null
                    build(theme)
                },
            )
        }
        val prog = iconProgress
        if (prog != null) {
            val (d, t) = prog
            AlertDialog(
                onDismissRequest = {},
                confirmButton = {},
                title = { Text(stringResource(R.string.icons_drawing)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        LinearWavyProgressIndicator(
                            progress = { if (t == 0) 0f else d / t.toFloat() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(if (t == 0) stringResource(R.string.icons_reading_apps) else "$d / $t", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
            )
        } else if (building) {
            ApplyingDialog(stringResource(R.string.hnt_packaging))
        }
        if (done) {
            val note = if (wallpaperMissing) {
                stringResource(R.string.hnt_wallpaper_missing)
            } else null
            ThemeManagerReadyDialog(HntKind.COLORS, withIcons = builtWithIcons, note = note) { done = false }
        }
    }

    private companion object {
        const val KEY_EXCLUDED = "excluded_regions"
    }
}

@Composable
fun rememberHonorColorsAction(onOpenIcons: (() -> Unit)? = null): HonorColorsAction {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messenger = LocalMessenger.current
    return remember(context, scope, messenger, onOpenIcons) {
        HonorColorsAction(context, scope, messenger, onOpenIcons)
    }
}

/**
 * The "add my icons" switch with a summary of the icon style and, when on, a few of the icons
 * that will be bundled ([preview]). The style itself is set in the Icons section of the Honor
 * tab; [onOpenIcons] adds a button that goes there, for screens outside it.
 */
@Composable
fun HonorIconsOption(
    options: HonorPackOptions,
    iconStyle: IconStyle,
    preview: List<ImageBitmap> = emptyList(),
    onOpenIcons: (() -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { options.changeIncludeIcons(!options.includeIcons) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.hnt_include_icons), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.hnt_include_icons_body, iconStyle.shape.label, iconStyle.paletteSummary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ToolSwitch(checked = options.includeIcons, onCheckedChange = { options.changeIncludeIcons(it) })
        }
        AnimatedVisibility(options.includeIcons && preview.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                preview.take(6).forEach { Image(it, contentDescription = null, modifier = Modifier.size(40.dp)) }
            }
        }
        if (onOpenIcons != null) {
            TextButton(onClick = onOpenIcons) {
                Text(stringResource(R.string.hnt_all_icon_settings))
            }
        } else {
            Text(
                stringResource(R.string.hnt_icons_set_in_tab),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The wallpaper the Honor theme carries: the current one, or an image from the gallery. */
@Composable
fun HonorWallpaperOption(options: HonorPackOptions) {
    val context = LocalContext.current
    var thumb by remember { mutableStateOf<ImageBitmap?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) options.picked = uri
    }
    val picked = options.picked
    LaunchedEffect(picked) {
        thumb = picked?.let { uri -> withContext(Dispatchers.IO) { CurrentWallpaper.thumbnail(context, uri) }?.asImageBitmap() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.common_wallpaper), style = MaterialTheme.typography.titleSmall)
        ConnectedChoiceRow(
            options = listOf(false, true),
            selected = picked != null,
            onSelect = { useGallery ->
                if (useGallery) {
                    pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                } else {
                    options.picked = null
                }
            },
        ) { stringResource(if (it) R.string.hnt_pick_gallery else R.string.hnt_current) }
        if (picked != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    .padding(vertical = 4.dp),
            ) {
                thumb?.let {
                    Image(
                        it,
                        contentDescription = stringResource(R.string.hnt_picked_wallpaper),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp, 64.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
                    )
                }
                Text(
                    stringResource(R.string.hnt_picked_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/** Last check before building from the theme editor: icons, wallpaper and the build button. */
@Composable
private fun HonorPackSheet(
    action: HonorColorsAction,
    onOpenIcons: (() -> Unit)?,
    onDismiss: () -> Unit,
    onBuild: () -> Unit,
) {
    val context = LocalContext.current
    val iconStyle = remember { IconStyle.load(context) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.theme_build_honor), style = MaterialTheme.typography.titleLarge)
            HonorIconsOption(
                options = action.options,
                iconStyle = iconStyle,
                onOpenIcons = onOpenIcons?.let { open -> { onDismiss(); open() } },
            )
            HonorWallpaperOption(action.options)
            Text(
                stringResource(R.string.hnt_groups_summary, action.groups.size, ThemeRegion.entries.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onBuild,
                enabled = action.groups.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.hnt_build))
            }
        }
    }
}
