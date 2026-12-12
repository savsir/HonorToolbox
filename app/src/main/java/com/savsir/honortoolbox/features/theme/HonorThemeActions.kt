package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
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
import androidx.compose.ui.graphics.Color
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
import com.savsir.honortoolbox.features.icons.IconPalette
import com.savsir.honortoolbox.features.icons.IconShape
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
 * Builds the Honor colour theme (.hnt) from a [ThemeSpec] and copies it into Theme Manager:
 * optionally bundles and configures the user's themed icons, picks the wallpaper, shows progress,
 * then clear numbered steps to apply. Call [Dialogs] once in the screen.
 */
@Stable
class HonorColorsAction internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val messenger: Messenger,
    private val onOpenIcons: (() -> Unit)? = null,
    private val onIconStyleChanged: ((IconStyle) -> Unit)? = null,
) {
    /** Honor's Theme Manager is installed, so a colour theme can be added. */
    val available: Boolean = ThemeManagerFiles.isInstalled(context)

    var building by mutableStateOf(false)
        private set

    private data class Request(
        val theme: ThemeSpec,
        val showRoles: Boolean,
        val sharedColor: ActiveColor?,
    )

    private var pending by mutableStateOf<Request?>(null)
    private var iconProgress by mutableStateOf<Pair<Int, Int>?>(null)
    private var done by mutableStateOf(false)
    private var builtWithIcons by mutableStateOf(false)

    /** The last theme was built without the wallpaper, which could not be read. */
    private var wallpaperMissing by mutableStateOf(false)

    private fun prefs() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Opens the Honor pack sheet for [theme]. [showRoles] names each group's role (useful in the
     * theme editor).
     */
    fun start(
        theme: ThemeSpec,
        showRoles: Boolean = false,
        sharedColor: ActiveColor? = null,
    ) {
        pending = Request(theme, showRoles, sharedColor)
    }

    /** [wallpaper] is an image picked from the gallery; null takes the current wallpaper. */
    private fun build(
        theme: ThemeSpec,
        groups: Set<ThemeRegion>,
        wallpaper: Uri?,
        includeIcons: Boolean,
        iconStyle: IconStyle,
        sharedColor: ActiveColor?,
    ) {
        prefs().edit { putBoolean(KEY_INCLUDE_ICONS, includeIcons) }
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
                    ThemeManagerFiles.install(HonorColorPack.build(context, theme, groups, jpeg, iconBundle))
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
        pending?.let { req ->
            val savedIncludeIcons = remember(req) { prefs().getBoolean(KEY_INCLUDE_ICONS, false) }
            HonorPackSheet(
                theme = req.theme,
                showRoles = req.showRoles,
                initialGroups = HonorColorPack.ALL_REGIONS,
                initialIncludeIcons = savedIncludeIcons,
                onIconStyleChanged = onIconStyleChanged,
                onOpenIcons = onOpenIcons,
                onDismiss = { pending = null },
                onBuild = { groups, wallpaper, includeIcons, iconStyle ->
                    pending = null
                    build(req.theme, groups, wallpaper, includeIcons, iconStyle, req.sharedColor)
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

    companion object {
        private const val PREFS = "honor_pack_prefs"
        private const val KEY_INCLUDE_ICONS = "include_icons"
    }
}

@Composable
fun rememberHonorColorsAction(
    onOpenIcons: (() -> Unit)? = null,
    onIconStyleChanged: ((IconStyle) -> Unit)? = null,
): HonorColorsAction {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messenger = LocalMessenger.current
    return remember(context, scope, messenger, onOpenIcons, onIconStyleChanged) {
        HonorColorsAction(context, scope, messenger, onOpenIcons, onIconStyleChanged)
    }
}

@Composable
private fun HonorPackSheet(
    theme: ThemeSpec,
    showRoles: Boolean,
    initialGroups: Set<ThemeRegion>,
    initialIncludeIcons: Boolean,
    onIconStyleChanged: ((IconStyle) -> Unit)?,
    onOpenIcons: (() -> Unit)?,
    onDismiss: () -> Unit,
    onBuild: (Set<ThemeRegion>, Uri?, Boolean, IconStyle) -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var iconStyle by remember { mutableStateOf(IconStyle.load(context)) }
    var includeIcons by remember { mutableStateOf(initialIncludeIcons) }
    var groups by remember { mutableStateOf(initialGroups) }
    var groupsExpanded by remember { mutableStateOf(showRoles) }
    var picked by remember { mutableStateOf<Uri?>(null) }
    var thumb by remember { mutableStateOf<ImageBitmap?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) picked = uri
    }
    LaunchedEffect(picked) {
        thumb = picked?.let { uri -> withContext(Dispatchers.IO) { CurrentWallpaper.thumbnail(context, uri) }?.asImageBitmap() }
    }

    fun updateIconStyle(next: IconStyle) {
        iconStyle = next
        next.save(context)
        onIconStyleChanged?.invoke(next)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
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

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { includeIcons = !includeIcons },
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
                        ToolSwitch(checked = includeIcons, onCheckedChange = { includeIcons = it })
                    }

                    AnimatedVisibility(includeIcons) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(R.string.icons_shape_label, iconStyle.shape.label), style = MaterialTheme.typography.labelMedium)
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(IconShape.entries, key = { it.name }) { shape ->
                                    val selected = shape == iconStyle.shape
                                    val outline = shape.polygon.toShape()
                                    Box(
                                        Modifier
                                            .size(38.dp)
                                            .background(
                                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                                                outline,
                                            )
                                            .then(
                                                if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, outline)
                                                else Modifier
                                            )
                                            .clip(outline)
                                            .clickable { updateIconStyle(iconStyle.copy(shape = shape)) }
                                    )
                                }
                            }
                            Text(stringResource(R.string.icons_style), style = MaterialTheme.typography.labelMedium)
                            ConnectedChoiceRow(
                                IconPalette.entries,
                                iconStyle.palette,
                                { updateIconStyle(iconStyle.copy(palette = it)) },
                            ) { it.label }
                            if (iconStyle.palette != IconPalette.CUSTOM) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        stringResource(R.string.icons_vivid),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    ToolSwitch(iconStyle.vivid) { updateIconStyle(iconStyle.copy(vivid = it)) }
                                }
                            }
                        }
                    }

                    if (onOpenIcons != null) {
                        TextButton(
                            onClick = {
                                onDismiss()
                                onOpenIcons()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.hnt_all_icon_settings))
                        }
                    }
                }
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
                            picked = null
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

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = { groupsExpanded = !groupsExpanded },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        (if (groupsExpanded) "▾ " else "▸ ") +
                            stringResource(R.string.hnt_customise_groups, groups.size, ThemeRegion.entries.size),
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AnimatedVisibility(groupsExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ThemeRegion.entries.groupBy { it.category }.forEach { (category, regions) ->
                            Text(
                                category.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                            )
                            regions.forEach { g ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { groups = if (g in groups) groups - g else groups + g }
                                        .padding(vertical = 4.dp),
                                ) {
                                    Checkbox(
                                        checked = g in groups,
                                        onCheckedChange = { groups = if (it) groups + g else groups - g },
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(g.label, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            if (showRoles) "${g.description} · ${g.fallbackRole.label}" else g.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    (if (g.singleVariant) listOf(Variant.LIGHT) else Variant.entries).forEach { v ->
                                        Box(
                                            Modifier
                                                .padding(start = 4.dp)
                                                .size(18.dp)
                                                .background(Color(g.color(theme, v).toInt()), CircleShape)
                                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = { onBuild(groups, picked, includeIcons, iconStyle) },
                enabled = groups.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.hnt_build))
            }
        }
    }
}
