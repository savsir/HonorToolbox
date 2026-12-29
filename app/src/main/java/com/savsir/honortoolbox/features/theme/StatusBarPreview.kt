package com.savsir.honortoolbox.features.theme

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.util.TypedValue
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.SignalCellular4Bar
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/** The status icons the preview shows, by SystemUI drawable name, with a stand-in when one is missing. */
private val SAMPLE_ICONS = listOf(
    "stat_sys_ringer_vibrate" to Icons.Rounded.Vibration,
    "stat_sys_data_bluetooth" to Icons.Rounded.Bluetooth,
    "stat_sys_wifi_signal_4" to Icons.Rounded.Wifi,
    "stat_sys_signal_4" to Icons.Rounded.SignalCellular4Bar,
)

private const val SYSTEM_UI = "com.android.systemui"

/** One sample icon: the real image when it could be read, else [fallback]. */
private class SampleIcon(val image: ImageBitmap?, val fallback: ImageVector)

/**
 * The top of [wallpaper] with a status bar on it: the time, then the [icons] style's own images
 * of a few status icons, white as on the phone. [ORIGINAL][StatusBarIcons.ORIGINAL] reads the stock ones
 * from SystemUI, [PIXEL][StatusBarIcons.PIXEL] from its asset; one that can't be read is drawn
 * with a Material stand-in.
 */
@Composable
fun StatusBarPreview(
    icons: StatusBarIcons,
    wallpaper: ImageBitmap?,
    modifier: Modifier = Modifier,
    barHeight: Dp = 40.dp,
    iconSize: Dp = 18.dp,
) {
    val context = LocalContext.current
    val samples by produceState<List<SampleIcon>?>(null, icons) {
        value = withContext(Dispatchers.IO) { loadSamples(context, icons) }
    }
    Box(modifier) {
        WallpaperImage(wallpaper, Modifier.fillMaxSize())
        Box(
            Modifier
                .fillMaxWidth()
                .height(barHeight * 2)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent))),
        )
        Row(
            Modifier.fillMaxWidth().height(barHeight).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "12:30",
                color = Color.White,
                fontSize = (iconSize.value * 0.85f).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Crossfade(samples, label = "statusIcons") { list ->
                Row(horizontalArrangement = Arrangement.spacedBy(iconSize / 3), verticalAlignment = Alignment.CenterVertically) {
                    list?.forEach { icon ->
                        if (icon.image != null) {
                            // The icons share one height and keep their own width, as SystemUI lays them
                            // out; a square box would shrink the wide ones (the Pixel set is 60 px tall,
                            // 45 to 80 px wide)
                            Image(
                                icon.image,
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(Color.White),
                                contentScale = ContentScale.FillHeight,
                                modifier = Modifier.height(iconSize).aspectRatio(icon.image.width / icon.image.height.toFloat()),
                            )
                        } else {
                            Icon(icon.fallback, contentDescription = null, tint = Color.White, modifier = Modifier.size(iconSize))
                        }
                    }
                }
            }
        }
    }
}

/** [SAMPLE_ICONS] as [icons] draws them. Blocking. */
private fun loadSamples(context: Context, icons: StatusBarIcons): List<SampleIcon> {
    val asset = icons.asset
    val images: Map<String, ImageBitmap> =
        if (asset != null) fromAsset(context, asset) else fromSystemUi(context)
    return SAMPLE_ICONS.map { (name, fallback) -> SampleIcon(images[name], fallback) }
}

/** The sample icons in the asset zip, read from its `res/drawable-xxhdpi/<name>.png` entries. */
private fun fromAsset(context: Context, asset: String): Map<String, ImageBitmap> {
    val wanted = SAMPLE_ICONS.associate { (name, _) -> "res/drawable-xxhdpi/$name.png" to name }
    val out = mutableMapOf<String, ImageBitmap>()
    runCatching {
        ZipInputStream(context.assets.open(asset)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = wanted[entry.name] ?: continue
                BitmapFactory.decodeStream(zip)?.let { out[name] = it.asImageBitmap() }
                if (out.size == wanted.size) break
            }
        }
    }
    return out
}

/**
 * The sample icons SystemUI ships, those it has by these names. Not through
 * `Resources.getDrawable`: MagicOS swaps in the applied theme's images there, in this app too, so
 * with a Pixel theme on it would show the Pixel icons. The resource table still names the stock
 * file, so a bitmap is read straight from the APK and a vector is inflated from its compiled XML
 * (themes replace drawables with images, not XML).
 */
@SuppressLint("DiscouragedApi") // the icons are only known by name
private fun fromSystemUi(context: Context): Map<String, ImageBitmap> {
    val pm = context.packageManager
    val info = runCatching { pm.getApplicationInfo(SYSTEM_UI, 0) }.getOrNull() ?: return emptyMap()
    val res = runCatching { pm.getResourcesForApplication(info) }.getOrNull() ?: return emptyMap()
    val apks = listOfNotNull(info.sourceDir) + info.splitSourceDirs.orEmpty()
    val zips = apks.mapNotNull { runCatching { ZipFile(it) }.getOrNull() }
    try {
        return SAMPLE_ICONS.mapNotNull { (name, _) ->
            val id = res.getIdentifier(name, "drawable", SYSTEM_UI).takeIf { it != 0 } ?: return@mapNotNull null
            runCatching {
                val path = TypedValue().also { res.getValue(id, it, true) }.string?.toString() ?: return@mapNotNull null
                val image = if (path.endsWith(".xml")) {
                    val drawable = res.getXml(id).use { Drawable.createFromXml(res, it) }
                    val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 72
                    val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 72
                    drawable.toBitmap(w, h)
                } else {
                    zips.firstNotNullOfOrNull { zip ->
                        zip.getEntry(path)?.let { entry -> zip.getInputStream(entry).use(BitmapFactory::decodeStream) }
                    }
                }
                image?.let { name to it.asImageBitmap() }
            }.getOrNull()
        }.toMap()
    } finally {
        zips.forEach { runCatching { it.close() } }
    }
}
