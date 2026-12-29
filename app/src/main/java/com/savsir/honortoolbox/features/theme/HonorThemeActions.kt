package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Your theme is in Theme Manager, here is how to apply it", with numbered steps naming the theme
 * [title] and a button that opens Theme Manager. [note] is shown after the steps, e.g. when the
 * wallpaper was missing.
 */
@Composable
fun ThemeManagerReadyDialog(
    title: String,
    withIcons: Boolean = false,
    note: String? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val body = buildString {
        when {
            withIcons -> append(str(R.string.hnt_steps_colors_icons, title))
            else -> append(str(R.string.hnt_steps_colors, title))
        }
        if (note != null) append("\n\n$note")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    withIcons -> stringResource(R.string.hnt_ready_colors_icons)
                    else -> stringResource(R.string.hnt_ready_colors)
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
 * The wallpaper the Honor colour theme carries: [picked] from the gallery, or null for the
 * current one. Shown by [HonorWallpaperOption].
 */
@Stable
class HonorPackOptions internal constructor() {
    var picked by mutableStateOf<Uri?>(null)

    companion object {
        internal fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        private const val PREFS = "honor_pack_prefs"
    }
}

/**
 * Builds the Honor colour theme (.hnt) from a [ThemeSpec] and copies it into Theme Manager:
 * bundles the user's themed icons, adds the wallpaper, shows progress, then clear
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

    val options = HonorPackOptions()

    /** Areas the Honor theme colours; the others keep the phone's own colour. */
    var groups by mutableStateOf(loadGroups())
        private set

    /** The lock screen clock the theme carries, with its layout and alignment; kept between visits. */
    var clock by mutableStateOf(loadClock())
        private set

    /** The status bar icons the theme carries; kept between visits. */
    var statusIcons by mutableStateOf(StatusBarIcons.of(HonorPackOptions.prefs(context).getString(KEY_STATUS_ICONS, null)))
        private set

    /** The system font the theme carries; kept between visits. */
    var font by mutableStateOf(ThemeFont.of(HonorPackOptions.prefs(context).getString(KEY_FONT, null)))
        private set

    /** The font file picked for [ThemeFont.CUSTOM], or null when there is none (any more). */
    var customFont by mutableStateOf(loadCustomFont())
        private set

    /** The name the last theme was built under, suggested for the next one; kept between visits. */
    var themeName by mutableStateOf(
        HonorPackOptions.prefs(context).getString(KEY_NAME, null)?.takeIf { it.isNotBlank() } ?: HonorColorPack.DEFAULT_TITLE
    )
        private set

    var building by mutableStateOf(false)
        private set

    /** A build waiting for the user to name the theme. */
    private class BuildRequest(val theme: ThemeSpec, val iconStyle: IconStyle, val sharedColor: ActiveColor?)
    private var naming by mutableStateOf<BuildRequest?>(null)

    private var pending by mutableStateOf<ThemeSpec?>(null)
    private var iconProgress by mutableStateOf<Pair<Int, Int>?>(null)
    private var done by mutableStateOf(false)
    private var builtTitle by mutableStateOf(HonorColorPack.DEFAULT_TITLE)

    /** The last theme was built without the wallpaper, which could not be read. */
    private var wallpaperMissing by mutableStateOf(false)

    fun setIncluded(region: ThemeRegion, on: Boolean) {
        groups = if (on) groups + region else groups - region
        val excluded = ThemeRegion.entries.filter { it !in groups }.map { it.id }.toSet()
        HonorPackOptions.prefs(context).edit { putStringSet(KEY_EXCLUDED, excluded) }
    }

    fun pickClock(choice: LockClock) {
        clock = choice
        HonorPackOptions.prefs(context).edit {
            putString(KEY_CLOCK, choice.style.id)
            putString(KEY_CLOCK_LAYOUT, choice.layout.id)
            putString(KEY_CLOCK_ALIGN, choice.align.id)
            putString(KEY_CLOCK_SIZE, choice.size.id)
        }
    }

    private fun loadClock(): LockClock {
        val prefs = HonorPackOptions.prefs(context)
        val id = prefs.getString(KEY_CLOCK, null)
        // The old one-row Metro style is now Metro laid out horizontally
        val layout = prefs.getString(KEY_CLOCK_LAYOUT, null)?.let(ClockLayout::of)
            ?: if (id == ClockStyle.LEGACY_METRO_WIDE) ClockLayout.HORIZONTAL else ClockLayout.VERTICAL
        return LockClock(
            ClockStyle.of(id),
            layout,
            ClockAlign.of(prefs.getString(KEY_CLOCK_ALIGN, null)),
            ClockSize.of(prefs.getString(KEY_CLOCK_SIZE, null)),
        )
    }

    fun pickStatusIcons(icons: StatusBarIcons) {
        statusIcons = icons
        HonorPackOptions.prefs(context).edit { putString(KEY_STATUS_ICONS, icons.id) }
    }

    fun pickFont(choice: ThemeFont) {
        font = choice
        HonorPackOptions.prefs(context).edit { putString(KEY_FONT, choice.id) }
    }

    /** Takes the font file at [uri] and chooses it, or says why it can't be used. */
    fun importFont(uri: Uri) {
        scope.launch {
            runCatching { ThemeFont.importFile(context, uri) }
                .onSuccess { name ->
                    HonorPackOptions.prefs(context).edit { putString(KEY_FONT_NAME, name) }
                    customFont = loadCustomFont()
                    pickFont(ThemeFont.CUSTOM)
                }
                .onFailure { messenger.show(str(R.string.font_import_failed, it.message.orEmpty())) }
        }
    }

    private fun loadCustomFont(): CustomFont? {
        val file = ThemeFont.customFile(context).takeIf { it.isFile } ?: return null
        val name = HonorPackOptions.prefs(context).getString(KEY_FONT_NAME, null) ?: str(R.string.font_custom_unnamed)
        return CustomFont(name, file.lastModified())
    }

    private fun loadGroups(): Set<ThemeRegion> {
        val excluded = HonorPackOptions.prefs(context).getStringSet(KEY_EXCLUDED, emptySet()).orEmpty()
        return HonorColorPack.ALL_REGIONS.filterTo(mutableSetOf()) { it.id !in excluded }
    }

    /** Opens a short sheet for [theme] with the wallpaper choice, then builds it. */
    fun start(theme: ThemeSpec) {
        pending = theme
    }

    /**
     * Asks for the theme's name, then builds [theme] with the current [options] and [groups].
     * Each name is its own theme in Theme Manager; an earlier name replaces that theme.
     * [sharedColor] colours the bundled icons; without it they take the theme's accent.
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
        if (font == ThemeFont.CUSTOM && !ThemeFont.customFile(context).isFile) {
            customFont = null
            messenger.show(str(R.string.font_missing))
            return
        }
        naming = BuildRequest(theme, iconStyle, sharedColor)
    }

    private fun buildNamed(request: BuildRequest, name: String) {
        val title = name.trim().take(HonorColorPack.MAX_TITLE_LENGTH).ifBlank { HonorColorPack.DEFAULT_TITLE }
        themeName = title
        HonorPackOptions.prefs(context).edit { putString(KEY_NAME, title) }
        builtTitle = title
        val theme = request.theme
        val iconStyle = request.iconStyle
        val sharedColor = request.sharedColor
        val wallpaper = options.picked
        val regions = groups
        val clockStyle = clock
        val statusBarIcons = statusIcons
        val themeFont = font
        building = true
        scope.launch {
            var iconBundle: IconPack.IconsBundle? = null
            try {
                runCatching {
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
                        collectPreview = true,
                    ) { d, t -> iconProgress = d to t }
                    iconProgress = null
                    // A whole theme replaces the home wallpaper with its own, so it carries one:
                    // the picked image, else the current wallpaper
                    val jpeg = withContext(Dispatchers.IO) {
                        if (wallpaper != null) {
                            CurrentWallpaper.jpegFromUri(context, wallpaper) ?: error(str(R.string.hnt_image_open_failed))
                        } else CurrentWallpaper.readJpeg(context)
                    }
                    wallpaperMissing = jpeg == null
                    val fontBytes = withContext(Dispatchers.IO) { themeFont.read(context) }
                    ThemeManagerFiles.install(
                        HonorColorPack.build(context, theme, regions, jpeg, iconBundle, clockStyle, title, statusBarIcons, fontBytes)
                    )
                }
                    .onSuccess { r ->
                        if (r.isSuccess) {
                            done = true
                            WallpaperWatch.markThemed(context, ThemeTab.HONOR)
                        } else messenger.result(r)
                    }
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
        naming?.let { request ->
            ThemeNameDialog(
                initial = themeName,
                onDismiss = { naming = null },
                onConfirm = { name ->
                    naming = null
                    buildNamed(request, name)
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
            ThemeManagerReadyDialog(builtTitle, withIcons = true, note = note) { done = false }
        }
    }

    private companion object {
        const val KEY_EXCLUDED = "excluded_regions"
        const val KEY_CLOCK = "clock_style"
        const val KEY_CLOCK_LAYOUT = "clock_layout"
        const val KEY_CLOCK_ALIGN = "clock_align"
        const val KEY_CLOCK_SIZE = "clock_size"
        const val KEY_STATUS_ICONS = "status_icons"
        const val KEY_FONT = "theme_font"
        const val KEY_FONT_NAME = "theme_font_name"
        const val KEY_NAME = "theme_name"
    }
}

/**
 * Asks for the Honor theme's name, filled with [initial] and selected so it is easy to keep or
 * replace. A new name adds another theme to Theme Manager; a used one updates that theme.
 */
@Composable
private fun ThemeNameDialog(initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var field by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val valid = field.text.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.hnt_name_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = field,
                    onValueChange = { if (it.text.length <= HonorColorPack.MAX_TITLE_LENGTH) field = it },
                    label = { Text(stringResource(R.string.hnt_name_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (valid) onConfirm(field.text) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus),
                )
                Text(
                    stringResource(R.string.hnt_name_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(field.text) }, enabled = valid) { Text(stringResource(R.string.hnt_build)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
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
 * The wallpaper the Honor theme carries: the current one, or an image from the gallery.
 * [onChange] hears the user switch between them, e.g. to take the colour from the new one.
 */
@Composable
fun HonorWallpaperOption(
    options: HonorPackOptions,
    showTitle: Boolean = true,
    onChange: (Uri?) -> Unit = {},
) {
    val context = LocalContext.current
    var thumb by remember { mutableStateOf<ImageBitmap?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            options.picked = uri
            onChange(uri)
        }
    }
    val picked = options.picked
    LaunchedEffect(picked) {
        thumb = picked?.let { uri -> withContext(Dispatchers.IO) { CurrentWallpaper.thumbnail(context, uri) }?.asImageBitmap() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showTitle) Text(stringResource(R.string.common_wallpaper), style = MaterialTheme.typography.titleSmall)
        ConnectedChoiceRow(
            options = listOf(false, true),
            selected = picked != null,
            onSelect = { useGallery ->
                if (useGallery) {
                    pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                } else if (picked != null) {
                    options.picked = null
                    onChange(null)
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

/** Last check before building from the theme editor: the wallpaper and the build button. */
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
            Text(
                stringResource(R.string.hnt_icons_included, iconStyle.shape.label, iconStyle.paletteSummary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (onOpenIcons != null) {
                TextButton(onClick = { onDismiss(); onOpenIcons() }) {
                    Text(stringResource(R.string.hnt_all_icon_settings))
                }
            }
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
