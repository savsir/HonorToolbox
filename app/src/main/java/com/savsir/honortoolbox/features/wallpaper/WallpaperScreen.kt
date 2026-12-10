package com.savsir.honortoolbox.features.wallpaper

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShapedIcon
import com.savsir.honortoolbox.ui.components.ShizukuCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Binds any live wallpaper to the lock screen, the home screen or both. MagicOS's picker never
 * offers a third-party live wallpaper for the lock screen, but its keyguard renders one once the
 * service is bound there with the shell identity.
 */
@Composable
fun WallpaperScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var wallpapers by remember { mutableStateOf<List<LiveWallpaper>?>(null) }
    fun wallpaperName(pkg: String): String =
        wallpapers?.firstOrNull { it.component.packageName == pkg }?.label?.toString() ?: pkg
    var selected by remember { mutableStateOf<LiveWallpaper?>(null) }
    var target by remember { mutableStateOf(Target.BOTH) }
    var busy by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf<ShizukuWallpaperBinder.Current?>(null) }

    LaunchedEffect(Unit) {
        wallpapers = context.app.wallpapers.load()
        current = withContext(Dispatchers.IO) { ShizukuWallpaperBinder.current(context) }
    }

    ToolScaffold(title = "Canlı duvar kağıdı", subtitle = "Hareketli duvar kağıdını kilit ekranında da kullanın", onBack = nav::back) {
        item { ShizukuCard(onOpenSetup = { nav.go(Screen.SHIZUKU_SETUP) }, compact = true) }
        item {
            SegmentCard {
                Text("Nereye uygulansın?")
                ConnectedChoiceRow(Target.entries, target, { target = it }) { it.label }
                current?.let { c ->
                    val lock = if (!c.lockKnown) "bilinmiyor" else c.lock?.let { wallpaperName(it.packageName) } ?: "sabit resim"
                    InfoText("Şu an ana ekranda: ${c.home?.let { wallpaperName(it.packageName) } ?: "sabit resim"} · kilit ekranında: $lock")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = selected != null && status.isReady && !busy,
                        onClick = {
                            val wp = selected ?: return@Button
                            busy = true
                            scope.launch {
                                val r = withContext(Dispatchers.IO) {
                                    ShizukuWallpaperBinder.apply(context, wp.component, target)
                                }
                                busy = false
                                messenger.show(
                                    when (r) {
                                        ShizukuWallpaperBinder.Result.Success -> "${wp.label} uygulandı"
                                        ShizukuWallpaperBinder.Result.ShizukuUnavailable -> "Shizuku çalışmıyor"
                                        ShizukuWallpaperBinder.Result.PermissionDenied -> "Shizuku izni verilmemiş"
                                        is ShizukuWallpaperBinder.Result.Failed -> "Uygulanamadı: ${r.reason}"
                                    }
                                )
                                current = withContext(Dispatchers.IO) { ShizukuWallpaperBinder.current(context) }
                            }
                        },
                    ) { Text("Uygula") }
                    OutlinedButton(onClick = {
                        val ok = ShizukuWallpaperBinder.clearLock(context)
                        messenger.show(if (ok) "Kilit ekranı artık ana ekranla aynı" else "Sıfırlanamadı")
                    }) { Text("Kilit ekranını sıfırla") }
                }
            }
        }
        item { SectionHeader("Telefondaki hareketli duvar kağıtları") }
        val list = wallpapers
        when {
            list == null -> item { LoadingBlock() }
            list.isEmpty() -> item { InfoText("Telefonda yüklü hareketli duvar kağıdı yok.") }
            else -> itemsIndexed(list, key = { _, w -> w.component.flattenToString() }) { i, wp ->
                SegmentedListItem(
                    onClick = { selected = wp },
                    shapes = ListItemDefaults.segmentedShapes(i, list.size),
                    colors = segmentColors(),
                    leadingContent = {
                        val thumb = wp.thumbnail ?: wp.icon
                        if (thumb != null) {
                            Image(
                                thumb.asImageBitmap(), contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)),
                            )
                        } else {
                            ShapedIcon(Icons.Rounded.Wallpaper, polygon = MaterialShapes.Cookie7Sided, size = 52.dp)
                        }
                    },
                    trailingContent = { RadioButton(selected = selected == wp, onClick = { selected = wp }) },
                    supportingContent = {
                        Text(wp.description ?: wp.appLabel, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    },
                ) { Text(wp.label) }
            }
        }
    }
}
