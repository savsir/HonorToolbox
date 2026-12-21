@file:SuppressLint("RestrictedApi")

package com.savsir.honortoolbox.features.theme

import android.annotation.SuppressLint
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.android.material.color.utilities.DynamicColor
import com.google.android.material.color.utilities.DynamicScheme
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.MaterialDynamicColors
import com.google.android.material.color.utilities.QuantizerCelebi
import com.google.android.material.color.utilities.SchemeExpressive
import com.google.android.material.color.utilities.SchemeMonochrome
import com.google.android.material.color.utilities.SchemeNeutral
import com.google.android.material.color.utilities.SchemeTonalSpot
import com.google.android.material.color.utilities.SchemeVibrant
import com.google.android.material.color.utilities.Score
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.features.wallpaper.CurrentWallpaper
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.PlaceholderSwatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * Material You colours from the current wallpaper. Like ColorBlendr, the wallpaper image itself is
 * scaled down and quantized with Material's Celebi quantizer, then the clusters are ranked with
 * [Score]: more candidates than the three [WallpaperColors] keeps, and it works for the lock
 * screen too (read through Shizuku). Live wallpapers fall back to their thumbnail and then to the
 * colours the system reports.
 */
object WallpaperPalette {
    /** [WallpaperManager.getWallpaperColors] exists from Android 8.1. */
    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1

    /** Material's fallback seed (Google blue), used when the wallpaper has no colourful area. */
    private const val FALLBACK_SEED = 0xFF4285F4.toInt()
    private const val MAX_SEEDS = 8

    /** Longest side the wallpaper is scaled to before quantizing, and the cluster count. */
    private const val QUANTIZE_SIDE = 112
    private const val QUANTIZE_COLORS = 128

    /**
     * Up to [MAX_SEEDS] seed colours from the wallpaper on [which] (`FLAG_SYSTEM` for the home
     * screen, `FLAG_LOCK` for the lock screen), best first. Empty when unreadable.
     */
    suspend fun seeds(context: Context, which: Int = WallpaperManager.FLAG_SYSTEM): List<Int> = withContext(Dispatchers.IO) {
        if (!isSupported) return@withContext emptyList()
        val wm = WallpaperManager.getInstance(context)
        val colors = runCatching { wm.getWallpaperColors(which) }.getOrNull()
        val bitmap = CurrentWallpaper.readBitmap(context, which) ?: liveThumbnail(context, wm, which)
        val fromImage = bitmap?.let { b -> try { seedsOf(b, colors) } finally { b.recycle() } }.orEmpty()
        fromImage.ifEmpty { colors?.let(::seedsOf).orEmpty() }
    }

    /** Up to [MAX_SEEDS] seed colours from the image at [uri], e.g. a wallpaper picked from the gallery. */
    suspend fun seeds(context: Context, uri: Uri): List<Int> = withContext(Dispatchers.IO) {
        if (!isSupported) return@withContext emptyList()
        val bitmap = CurrentWallpaper.thumbnail(context, uri) ?: return@withContext emptyList()
        try {
            seedsOf(bitmap, null)
        } finally {
            bitmap.recycle()
        }
    }

    /** The preview image of a live wallpaper shown on [which], or null for a still one. */
    private fun liveThumbnail(context: Context, wm: WallpaperManager, which: Int): Bitmap? = runCatching {
        val info = (
            if (which == WallpaperManager.FLAG_LOCK && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                wm.getWallpaperInfo(which)
            } else {
                wm.wallpaperInfo
            }
            ) ?: return null
        val drawable = info.loadThumbnail(context.packageManager) ?: return null
        val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: QUANTIZE_SIDE
        val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: QUANTIZE_SIDE
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            drawable.setBounds(0, 0, w, h)
            drawable.draw(android.graphics.Canvas(it))
        }
    }.getOrNull()

    /**
     * Seeds from the pixels of [bitmap]: scaled to at most [QUANTIZE_SIDE], quantized into
     * [QUANTIZE_COLORS] clusters and scored. A grey image scores nothing but the fallback, so its
     * most common clusters (or the system's [colors]) are offered after it.
     */
    private fun seedsOf(bitmap: Bitmap, colors: WallpaperColors?): List<Int> {
        val scale = QUANTIZE_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height)
        val small = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else bitmap
        val pixels = IntArray(small.width * small.height)
        val soft = if (small.config == Bitmap.Config.HARDWARE) small.copy(Bitmap.Config.ARGB_8888, false) else small
        soft.getPixels(pixels, 0, soft.width, 0, 0, soft.width, soft.height)
        if (soft !== small) soft.recycle()
        if (small !== bitmap) small.recycle()

        val population = runCatching { QuantizerCelebi.quantize(pixels, QUANTIZE_COLORS) }.getOrNull()
            ?.filterKeys { (it ushr 24) == 0xFF }
            ?.takeIf { it.isNotEmpty() } ?: return emptyList()
        val ranked = Score.score(population, MAX_SEEDS, FALLBACK_SEED, true)
        if (ranked != listOf(FALLBACK_SEED)) return ranked.take(MAX_SEEDS)
        val common = population.entries.sortedByDescending { it.value }.map { it.key }.take(3)
        val main = colors?.let { listOfNotNull(it.primaryColor, it.secondaryColor, it.tertiaryColor).map { c -> c.toArgb() } }.orEmpty()
        return (ranked + main + common).distinct().take(MAX_SEEDS)
    }

    private fun seedsOf(colors: WallpaperColors): List<Int> {
        val main = listOfNotNull(colors.primaryColor, colors.secondaryColor, colors.tertiaryColor)
            .map { it.toArgb() }
        // Android 12+ keeps the whole quantized population; earlier releases only the three main colours.
        val population: Map<Int, Int> = allColors(colors)?.takeIf { it.isNotEmpty() }
            ?: main.withIndex().associate { (i, c) -> c to (main.size - i) }
        if (population.isEmpty()) return emptyList()

        val ranked = Score.score(population, MAX_SEEDS, FALLBACK_SEED, true)
        // A grey wallpaper scores nothing but the fallback; still offer its own colours after it.
        return (ranked + main).distinct().take(MAX_SEEDS)
    }

    @Suppress("UNCHECKED_CAST")
    private fun allColors(colors: WallpaperColors): Map<Int, Int>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return runCatching {
            HiddenApiBypass.invoke(WallpaperColors::class.java, colors, "getAllColors") as? Map<Int, Int>
        }.getOrNull()
    }

    /**
     * The three colours a palette circle shows for [seed] in [style]: the light accent, the dark
     * accent and the light container tone. Builds two schemes, so call it off the main thread.
     */
    fun swatchColors(seed: Int, style: MonetTheme.Style): List<Long> {
        val light = roleColors(seed, false, style)
        val dark = roleColors(seed, true, style)
        return listOf(
            light.getValue(ThemeRole.ACCENT),
            dark.getValue(ThemeRole.ACCENT),
            light.getValue(ThemeRole.FLOATING),
        )
    }

    internal fun schemeFor(seed: Int, dark: Boolean, style: MonetTheme.Style): DynamicScheme {
        val hct = Hct.fromInt(seed)
        return when (style) {
            MonetTheme.Style.TONAL_SPOT -> SchemeTonalSpot(hct, dark, 0.0)
            MonetTheme.Style.VIBRANT -> SchemeVibrant(hct, dark, 0.0)
            MonetTheme.Style.EXPRESSIVE -> SchemeExpressive(hct, dark, 0.0)
            MonetTheme.Style.SPRITZ -> SchemeNeutral(hct, dark, 0.0)
            MonetTheme.Style.MONOCHROMATIC -> SchemeMonochrome(hct, dark, 0.0)
        }
    }

    /** Material You colours of [seed] for every theme role in [style]. */
    fun roleColors(
        seed: Int,
        dark: Boolean,
        style: MonetTheme.Style = MonetTheme.Style.TONAL_SPOT,
    ): Map<ThemeRole, Long> {
        val scheme = schemeFor(seed, dark, style)
        val m = MaterialDynamicColors()
        fun argb(c: DynamicColor): Long = c.getArgb(scheme).toLong() and 0xFFFFFFFF
        val page = argb(if (dark) m.surface() else m.surfaceContainerHigh())
        return mapOf(
            ThemeRole.ACCENT to argb(m.primary()),
            ThemeRole.CARD to argb(if (dark) m.surfaceContainerHigh() else m.surfaceContainerLow()),
            ThemeRole.PAGE to page,
            ThemeRole.BAR to page,
            ThemeRole.FLOATING to argb(m.primaryContainer()),
            ThemeRole.CONTROL_CENTER to argb(m.primary()),
            ThemeRole.SETTINGS_ICON to argb(m.primary()),
        )
    }

    /** Accent colour of [seed] for the light and the dark theme. */
    fun accent(seed: Int, style: MonetTheme.Style = MonetTheme.Style.TONAL_SPOT): Pair<Long, Long> =
        roleColors(seed, false, style).getValue(ThemeRole.ACCENT) to
            roleColors(seed, true, style).getValue(ThemeRole.ACCENT)

    /** HCT tone of the plate of light (not vivid) themed icons. */
    private const val LIGHT_ICON_TONE = 90

    /** HCT tone of the glyph on that plate. */
    private const val LIGHT_ICON_GLYPH_TONE = 30

    /**
     * [argb] at the tone of the light themed icons' plate ([MonetIconTones.lightBg]). Pass a theme's
     * night accent: it always comes from the Material You palette the icons use, while the light
     * one may be the raw colour the user picked.
     */
    fun lightIconTone(argb: Long): Long = atTone(argb, LIGHT_ICON_TONE)

    /** The glyph colour ([MonetIconTones.lightFg]) that goes with [lightIconTone] of the same [argb]. */
    fun lightIconGlyphTone(argb: Long): Long = atTone(argb, LIGHT_ICON_GLYPH_TONE)

    private fun atTone(argb: Long, tone: Int): Long {
        val hct = Hct.fromInt((argb or 0xFF000000L).toInt())
        return Hct.from(hct.hue, hct.chroma, tone.toDouble()).toInt().toLong() and 0xFFFFFFFFL
    }

    /** Background/foreground tone pairs Android's Material You themed icons use for a Monet seed. */
    data class MonetIconTones(
        val lightBg: Int,
        val lightFg: Int,
        val lightVividBg: Int,
        val lightVividFg: Int,
        val darkBg: Int,
        val darkFg: Int,
        val darkVividBg: Int,
        val darkVividFg: Int,
    )

    /** Computes Material You icon tones from [seed] using [style]. */
    fun monetIconTones(seed: Int, style: MonetTheme.Style = MonetTheme.Style.TONAL_SPOT): MonetIconTones {
        val scheme = schemeFor(seed, false, style)
        val a100 = scheme.primaryPalette.tone(LIGHT_ICON_TONE)
        val a300 = scheme.primaryPalette.tone(70)
        val a700 = scheme.primaryPalette.tone(LIGHT_ICON_GLYPH_TONE)
        val a750 = scheme.primaryPalette.tone(25)
        val a900 = scheme.primaryPalette.tone(10)
        val n800 = scheme.neutralVariantPalette.tone(20)
        return MonetIconTones(
            lightBg = a100,
            lightFg = a700,
            lightVividBg = a300,
            lightVividFg = a900,
            darkBg = n800,
            darkFg = a100,
            darkVividBg = a750,
            darkVividFg = a100,
        )
    }
}

/** Every role of this theme, light and dark, taken from the Material You scheme of [seed] in [style]. */
fun ThemeSpec.withWallpaperSeed(seed: Int, style: MonetTheme.Style = this.style): ThemeSpec = copy(
    light = light + WallpaperPalette.roleColors(seed, dark = false, style = style),
    dark = dark + WallpaperPalette.roleColors(seed, dark = true, style = style),
    style = style,
)

/**
 * The wallpaper's Material You colour options as tappable circles. Each circle shows the light
 * accent, its dark accent and a container tone, like the system's own wallpaper colour picker.
 */
@Composable
fun WallpaperColorChooser(
    onPick: (seed: Int) -> Unit,
    modifier: Modifier = Modifier,
    selectedSeed: Int? = null,
    style: MonetTheme.Style = MonetTheme.Style.TONAL_SPOT,
    /** An image to take the colours from instead of the current wallpaper. */
    source: Uri? = null,
) {
    val context = LocalContext.current
    var seeds by remember { mutableStateOf<List<Int>?>(null) }
    var selected by remember { mutableStateOf(selectedSeed) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var lockScreen by remember { mutableStateOf(false) }
    LaunchedEffect(selectedSeed) { selected = selectedSeed }
    LaunchedEffect(reloadTick, source, lockScreen) {
        seeds = null
        seeds = when {
            source != null -> WallpaperPalette.seeds(context, source)
            lockScreen -> WallpaperPalette.seeds(context, WallpaperManager.FLAG_LOCK)
            else -> WallpaperPalette.seeds(context)
        }
    }
    // Each circle's colours come from two Material You schemes: worked out off the main thread.
    val swatches by produceState<List<List<Long>>?>(null, seeds, style) {
        val list = seeds
        value = if (list == null) null
        else withContext(Dispatchers.Default) { list.map { WallpaperPalette.swatchColors(it, style) } }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.palette_from_wallpaper),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = { reloadTick++ },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.palette_refresh), modifier = Modifier.size(18.dp))
            }
        }
        if (source == null && WallpaperPalette.isSupported) {
            ConnectedChoiceRow(listOf(false, true), lockScreen, { lockScreen = it }) {
                stringResource(if (it) R.string.wallpaper_lock else R.string.wallpaper_home)
            }
        }
        val list = seeds
        val colors = swatches
        if (!WallpaperPalette.isSupported) {
            Text(stringResource(R.string.palette_unsupported), style = MaterialTheme.typography.bodySmall)
        } else {
            // Reading the wallpaper takes a moment: pulse in the circles' place until it is done.
            val phase = when {
                list == null || (list.isNotEmpty() && colors?.size != list.size) -> SeedsPhase.LOADING
                list.isEmpty() -> SeedsPhase.EMPTY
                else -> SeedsPhase.READY
            }
            Crossfade(phase, label = "wallpaperSeeds") { p ->
                when {
                    p == SeedsPhase.EMPTY -> Text(
                        stringResource(R.string.palette_unreadable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    p == SeedsPhase.READY && list != null && colors != null && colors.size == list.size ->
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            list.forEachIndexed { i, seed ->
                                SeedSwatch(
                                    colors = colors[i],
                                    selected = seed == selected,
                                    description = stringResource(R.string.palette_color_n, i + 1),
                                    onClick = { selected = seed; onPick(seed) },
                                )
                            }
                        }
                    else -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        repeat(PLACEHOLDER_SEEDS) { PlaceholderSwatch() }
                    }
                }
            }
        }
    }
}

private enum class SeedsPhase { LOADING, EMPTY, READY }

private const val PLACEHOLDER_SEEDS = 4

@Composable
private fun SeedSwatch(
    colors: List<Long>,
    selected: Boolean,
    description: String,
    onClick: () -> Unit,
) {
    PaletteSwatch(
        colors = colors,
        selected = selected,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
    )
}
