package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.features.icons.IconsTabState
import com.savsir.honortoolbox.features.wallpaper.CurrentWallpaper
import com.savsir.honortoolbox.ui.components.PlaceholderSwatch
import com.savsir.honortoolbox.ui.components.segmentColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** The parts of the Honor theme, each a card in the Honor tab's grid and the page it opens into. */
enum class HonorSection(@StringRes val label: Int) {
    WALLPAPER(R.string.common_wallpaper),
    CLOCK(R.string.honor_card_clock),
    ICONS(R.string.theme_tab_icons),
    COLOR(R.string.honor_card_color),
    REGIONS(R.string.honor_card_regions),
    FONT(R.string.honor_card_font),
    STATUS_BAR(R.string.honor_card_status_bar),
}

/** Corner of a grid card, also the clip while it grows into its page. */
val HonorCardShape = RoundedCornerShape(28.dp)

private val GAP = 12.dp
private val CLOCK_HEIGHT = 168.dp
private val ICONS_HEIGHT = 184.dp
private val SMALL_HEIGHT = 128.dp

/**
 * The Honor theme as a grid of live previews: the wallpaper, the lock screen clock on it, the
 * icons, the colour with the harmony spreading it, how it lands on Settings and Control
 * Center, the system font and the status bar icons. Tapping a card calls [onOpen]; [cardBounds] ties each card to the page it grows into.
 */
@Composable
fun HonorGrid(
    state: ColorTabState,
    icons: IconsTabState,
    wallpaper: ImageBitmap?,
    onOpen: (HonorSection) -> Unit,
    cardBounds: @Composable (HonorSection) -> Modifier,
) {
    val c = state.activeColor.state
    val theme = c.toThemeSpec()
    Column(
        verticalArrangement = Arrangement.spacedBy(GAP),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
            PreviewCard(
                section = HonorSection.WALLPAPER,
                onOpen = onOpen,
                overlay = true,
                modifier = cardBounds(HonorSection.WALLPAPER).weight(1f).height(CLOCK_HEIGHT + GAP + ICONS_HEIGHT),
            ) { WallpaperImage(wallpaper, Modifier.fillMaxSize()) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(GAP)) {
                PreviewCard(
                    section = HonorSection.CLOCK,
                    onOpen = onOpen,
                    overlay = true,
                    modifier = cardBounds(HonorSection.CLOCK).fillMaxWidth().height(CLOCK_HEIGHT),
                ) {
                    // The top of the lock screen, where the clock sits
                    LockScreenPreview(theme, wallpaper, state.honor.clock, Modifier.fillMaxSize(), cropTop = 230f)
                }
                PreviewCard(
                    section = HonorSection.ICONS,
                    onOpen = onOpen,
                    modifier = cardBounds(HonorSection.ICONS).fillMaxWidth().height(ICONS_HEIGHT),
                ) { IconsPreview(icons) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
            PreviewCard(
                section = HonorSection.COLOR,
                onOpen = onOpen,
                modifier = cardBounds(HonorSection.COLOR).weight(1f).height(196.dp),
            ) { ColorPreview(c, theme) }
            PreviewCard(
                section = HonorSection.REGIONS,
                onOpen = onOpen,
                modifier = cardBounds(HonorSection.REGIONS).weight(1f).height(196.dp),
            ) { RegionsPreview(theme) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
            PreviewCard(
                section = HonorSection.FONT,
                onOpen = onOpen,
                modifier = cardBounds(HonorSection.FONT).weight(1f).height(SMALL_HEIGHT),
            ) { FontCardPreview(state.honor.font, state.honor.customFont) }
            PreviewCard(
                section = HonorSection.STATUS_BAR,
                onOpen = onOpen,
                overlay = true,
                modifier = cardBounds(HonorSection.STATUS_BAR).weight(1f).height(SMALL_HEIGHT),
            ) { StatusBarPreview(state.honor.statusIcons, wallpaper, Modifier.fillMaxSize(), iconSize = 16.dp) }
        }
    }
}

/**
 * One grid card: [content] on top, the title and a chevron below it, or over it with a scrim when
 * [overlay] (for full-bleed pictures).
 */
@Composable
private fun PreviewCard(
    section: HonorSection,
    onOpen: (HonorSection) -> Unit,
    modifier: Modifier,
    overlay: Boolean = false,
    container: Color = segmentColor,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier
            .clip(HonorCardShape)
            .background(container)
            .clickable { onOpen(section) },
    ) {
        if (overlay) {
            Box(Modifier.fillMaxSize(), content = content)
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(72.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))),
            )
            CardTitle(section, Color.White, Modifier.align(Alignment.BottomStart))
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), content = content)
                CardTitle(section, MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun CardTitle(section: HonorSection, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(section.label),
            style = MaterialTheme.typography.titleMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = color.copy(alpha = 0.7f))
    }
}

/* ---------- Card previews ---------- */

/**
 * A small copy of the wallpaper the theme takes: [picked], or the one on the phone now when null.
 * Null while it loads or when it can't be read.
 */
@Composable
fun rememberWallpaperThumb(picked: Uri?): ImageBitmap? {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, picked) {
        value = withContext(Dispatchers.IO) { loadWallpaperThumb(context, picked) }?.asImageBitmap()
    }
    return image
}

private const val THUMB_SIDE = 1080

/** A small copy of [picked], or of the current home screen wallpaper when null. Blocking. */
private fun loadWallpaperThumb(context: Context, picked: Uri?): Bitmap? {
    if (picked != null) return CurrentWallpaper.thumbnail(context, picked, THUMB_SIDE)
    val jpeg = CurrentWallpaper.readJpeg(context) ?: return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= THUMB_SIDE) sample *= 2
    return BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

/** [wallpaper] filling the space, or the theme colours while it loads or can't be read. */
@Composable
fun WallpaperImage(wallpaper: ImageBitmap?, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Crossfade(wallpaper, modifier, label = "wallpaper") { bitmap ->
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(listOf(scheme.primary, scheme.tertiary, scheme.secondaryContainer))),
            )
        }
    }
}

/**
 * The lock screen the theme gives: [wallpaper] with [clock] drawn exactly as in the theme's own
 * preview ([HonorPackPreviews.drawLockScreen]), scaled to the width. [cropTop] skips that many
 * rows of the 1080-wide frame, to show only the clock in a small card.
 */
@Composable
fun LockScreenPreview(
    theme: ThemeSpec,
    wallpaper: ImageBitmap?,
    clock: LockClock,
    modifier: Modifier = Modifier,
    cropTop: Float = 0f,
) {
    val context = LocalContext.current
    Canvas(modifier.clipToBounds()) {
        val scale = size.width / HonorPackPreviews.W
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.save()
            native.scale(scale, scale)
            native.translate(0f, -cropTop)
            HonorPackPreviews.drawLockScreen(native, context, theme, wallpaper?.asAndroidBitmap(), clock)
            native.restore()
        }
    }
}

/** The first six live icon previews, pulsing in their shape until they are drawn. */
@Composable
private fun IconsPreview(icons: IconsTabState) {
    val placeholder = icons.style.shape.polygon.toShape()
    Crossfade(icons.preview, label = "iconsCard") { ready ->
        val cells: List<ImageBitmap?> = ready?.take(6) ?: List(6) { null }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
            cells.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { icon ->
                        if (icon == null) PlaceholderSwatch(size = 44.dp, shape = placeholder)
                        else Image(icon, contentDescription = null, modifier = Modifier.size(44.dp))
                    }
                    repeat(3 - row.size) { Spacer(Modifier.size(44.dp)) }
                }
            }
        }
    }
}

/** The main colour as a big circle, and the harmony with the three colours it spreads over the areas. */
@Composable
private fun ColorPreview(c: ActiveColor, theme: ThemeSpec) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(Color(c.light.toInt())))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                c.harmony?.label ?: stringResource(R.string.region_harmony_none),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                listOf(ThemeRegion.QS_TILES, ThemeRegion.QS_SLIDERS, ThemeRegion.BOTTOM_TABS).forEach { region ->
                    Box(
                        Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(Color(region.color(theme, Variant.LIGHT).toInt())),
                    )
                }
            }
        }
    }
}

/** Settings and Control Center side by side, painted with the theme. */
@Composable
private fun RegionsPreview(theme: ThemeSpec) {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PreviewKind.entries.forEach { kind ->
            Scaled(designWidth = 240.dp, modifier = Modifier.weight(1f)) {
                ThemePreview(theme, Variant.LIGHT, kind)
            }
        }
    }
}

/**
 * Lays [content] out [designWidth] wide and scales it down to the width it is given, so a
 * full-size mock fits a small card. The top of it is shown when it is taller than the space.
 */
@Composable
private fun Scaled(designWidth: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier.clipToBounds()) { measurables, constraints ->
        val w = designWidth.roundToPx()
        val placeable = measurables.first().measure(Constraints(minWidth = w, maxWidth = w))
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else w
        val scale = width.toFloat() / w
        val height = (placeable.height * scale).roundToInt().coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) {
            placeable.placeWithLayer(0, 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}
