package com.savsir.honortoolbox.features.theme

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkCell
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.components.contentColorOn

enum class PreviewKind(@StringRes private val labelRes: Int) {
    SETTINGS(R.string.preview_settings), CONTROL_CENTER(R.string.role_control_center);

    val label: String get() = str(labelRes)
}

private class Palette(private val theme: ThemeSpec, private val variant: Variant) {
    private fun c(role: ThemeRole) = Color(theme.color(role, variant).toInt())
    private fun r(region: ThemeRegion) = Color(region.color(theme, variant).toInt())
    val switchTrack = r(ThemeRegion.SWITCHES)
    val progress = r(ThemeRegion.PROGRESS)
    val tab = r(ThemeRegion.BOTTOM_TABS)
    val card = c(ThemeRole.CARD)
    val page = c(ThemeRole.PAGE)
    val bar = c(ThemeRole.BAR)
    val floating = r(ThemeRegion.FLOATING)
    val tile = r(ThemeRegion.QS_TILES)
    val onTile = Color(HonorColorPack.qsGlyphColor(theme).toInt())
    val slider = r(ThemeRegion.QS_SLIDERS)
    val onSlider = Color(HonorColorPack.sliderGlyphColor(theme).toInt())
    private val iconColor = ThemeRegion.SETTINGS_ICONS.color(theme, variant)
    val icon = Color(iconColor.toInt())
    val onIcon = Color(HonorColorPack.qsContentColor(iconColor).toInt())
    val onPage = contentColorOn(page)
    val onCard = contentColorOn(card)
    val onBar = contentColorOn(bar)
}

/** Side-by-side compact light & dark preview for the colour hub tab. */
@Composable
fun CompactThemePreview(theme: ThemeSpec, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Variant.entries.forEach { variant ->
            CompactVariantCard(
                theme = theme,
                variant = variant,
                label = stringResource(if (variant == Variant.LIGHT) R.string.variant_light_title else R.string.variant_dark_title),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CompactVariantCard(
    theme: ThemeSpec,
    variant: Variant,
    label: String,
    modifier: Modifier = Modifier,
) {
    val page = Color(theme.color(ThemeRole.PAGE, variant).toInt())
    val card = Color(theme.color(ThemeRole.CARD, variant).toInt())
    val switchTrack = Color(ThemeRegion.SWITCHES.color(theme, variant).toInt())
    val progress = Color(ThemeRegion.PROGRESS.color(theme, variant).toInt())
    val slider = Color(ThemeRegion.QS_SLIDERS.color(theme, variant).toInt())
    val tab = Color(ThemeRegion.BOTTOM_TABS.color(theme, variant).toInt())
    val floating = Color(ThemeRegion.FLOATING.color(theme, variant).toInt())
    val tile = Color(ThemeRegion.QS_TILES.color(theme, variant).toInt())
    val onTile = Color(HonorColorPack.qsGlyphColor(theme).toInt())
    val iconColor = ThemeRegion.SETTINGS_ICONS.color(theme, variant)
    val iconPlate = Color(iconColor.toInt())
    val onIconPlate = Color(HonorColorPack.qsContentColor(iconColor).toInt())
    val onPage = contentColorOn(page)
    val onCard = contentColorOn(card)

    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(page)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = onPage, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Row(
                Modifier
                    .background(tile, RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(Icons.Rounded.Wifi, contentDescription = null, tint = onTile, modifier = Modifier.size(12.dp))
                Text("Wi-Fi", color = onTile, fontSize = 10.sp, fontWeight = FontWeight.Medium)
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .background(card, RoundedCornerShape(12.dp))
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(22.dp).background(iconPlate, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Bluetooth, contentDescription = null, tint = onIconPlate, modifier = Modifier.size(13.dp))
            }
            Text(stringResource(R.string.preview_settings), color = onCard, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Box(Modifier.width(26.dp).height(14.dp).background(switchTrack, CircleShape), contentAlignment = Alignment.CenterEnd) {
                Box(Modifier.padding(2.dp).size(10.dp).background(Color.White, CircleShape))
            }
        }
        // Control Center slider, a progress bar, the selected bottom tab and a FAB, one per region
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.weight(1f).height(14.dp).background(card, CircleShape)) {
                Box(Modifier.fillMaxWidth(0.6f).height(14.dp).background(slider, CircleShape))
            }
            Box(Modifier.size(14.dp).background(floating, RoundedCornerShape(4.dp)))
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.weight(1f).height(4.dp).background(card, CircleShape)) {
                Box(Modifier.fillMaxWidth(0.45f).height(4.dp).background(progress, CircleShape))
            }
            Icon(Icons.Rounded.Apps, contentDescription = null, tint = tab, modifier = Modifier.size(14.dp))
        }
    }
}

/** A phone-shaped mock of the chosen screen, painted with the theme's colours. */
@Composable
fun ThemePreview(theme: ThemeSpec, variant: Variant, kind: PreviewKind, modifier: Modifier = Modifier) {
    val p = Palette(theme, variant)
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(0.62f)
            .border(6.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(36.dp))
            .padding(6.dp)
            .background(p.page, RoundedCornerShape(30.dp))
    ) {
        when (kind) {
            PreviewKind.SETTINGS -> SettingsMock(p)
            PreviewKind.CONTROL_CENTER -> ControlCenterMock(p)
        }
    }
}

@Composable
private fun StatusBar(color: Color) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("09:41", color = color, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf(Icons.Rounded.NetworkCell, Icons.Rounded.Wifi, Icons.Rounded.BatteryFull).forEach {
                Icon(it, null, tint = color, modifier = Modifier.size(12.dp))
            }
        }
    }
}

@Composable
private fun SettingsMock(p: Palette) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().background(p.bar, RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))) {
            StatusBar(p.onBar)
            Text(
                "Ayarlar", color = p.onBar, fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
            )
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().height(30.dp)
                    .background(p.card, CircleShape).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = p.onCard.copy(alpha = 0.6f), modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.preview_search_settings), color = p.onCard.copy(alpha = 0.6f), fontSize = 11.sp)
            }
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MockCard(p, listOf(Icons.Rounded.Wifi to "Wi-Fi", Icons.Rounded.Bluetooth to "Bluetooth"), toggle = true)
            MockCard(
                p,
                listOf(
                    Icons.Rounded.Wallpaper to stringResource(R.string.preview_home_wallpaper),
                    Icons.Rounded.Notifications to stringResource(R.string.preview_notifications),
                    Icons.Rounded.Lock to stringResource(R.string.preview_security),
                ),
            )
            Box(Modifier.fillMaxWidth().height(4.dp).background(p.card, CircleShape)) {
                Box(Modifier.fillMaxWidth(0.55f).height(4.dp).background(p.progress, CircleShape))
            }
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.BottomEnd) {
            Box(Modifier.size(44.dp).background(p.floating, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Add, null, tint = Color.White)
            }
        }
        Row(
            Modifier.fillMaxWidth().background(p.bar, RoundedCornerShape(bottomStart = 30.dp, bottomEnd = 30.dp))
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            listOf(Icons.Rounded.Apps to true, Icons.Rounded.Search to false, Icons.Rounded.Notifications to false).forEach { (icon, on) ->
                Icon(icon, null, tint = if (on) p.tab else p.onBar.copy(alpha = 0.5f), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun MockCard(p: Palette, rows: List<Pair<ImageVector, String>>, toggle: Boolean = false) {
    Column(Modifier.fillMaxWidth().background(p.card, RoundedCornerShape(16.dp)).padding(vertical = 4.dp)) {
        rows.forEachIndexed { i, (icon, label) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(24.dp).background(p.icon, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = p.onIcon, modifier = Modifier.size(14.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(label, color = p.onCard, fontSize = 12.sp, modifier = Modifier.weight(1f))
                if (toggle && i == 0) {
                    Box(Modifier.width(30.dp).height(16.dp).background(p.switchTrack, CircleShape), contentAlignment = Alignment.CenterEnd) {
                        Box(Modifier.padding(2.dp).size(12.dp).background(Color.White, CircleShape))
                    }
                } else {
                    Text("›", color = p.onCard.copy(alpha = 0.5f), fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun ControlCenterMock(p: Palette) {
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StatusBar(p.onPage)
        Text(stringResource(R.string.role_control_center), color = p.onPage, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigTile(p, Icons.Rounded.Wifi, "Wi-Fi", true, Modifier.weight(1f))
            BigTile(p, Icons.Rounded.Bluetooth, "Bluetooth", false, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                Icons.Rounded.FlashlightOn to true, Icons.Rounded.DarkMode to false,
                Icons.Rounded.Lock to false, Icons.Rounded.Apps to true,
            ).forEach { (icon, on) ->
                Box(
                    Modifier.weight(1f).aspectRatio(1f).background(if (on) p.tile else p.card, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, tint = if (on) p.onTile else p.onCard, modifier = Modifier.size(18.dp)) }
            }
        }
        MockSlider(p, Icons.Rounded.LightMode, 0.7f)
        MockSlider(p, Icons.AutoMirrored.Rounded.VolumeUp, 0.4f)
    }
}

@Composable
private fun BigTile(p: Palette, icon: ImageVector, label: String, on: Boolean, modifier: Modifier) {
    val bg = if (on) p.tile else p.card
    val fg = if (on) p.onTile else p.onCard
    Row(
        modifier.height(52.dp).background(bg, RoundedCornerShape(18.dp)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Column {
            Text(label, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Text(stringResource(if (on) R.string.common_on else R.string.common_off), color = fg.copy(alpha = 0.7f), fontSize = 9.sp)
        }
    }
}

@Composable
private fun MockSlider(p: Palette, icon: ImageVector, fraction: Float) {
    Box(Modifier.fillMaxWidth().height(40.dp).background(p.card, RoundedCornerShape(20.dp))) {
        Box(Modifier.fillMaxWidth(fraction).height(40.dp).background(p.slider, RoundedCornerShape(20.dp)))
        Icon(icon, null, tint = p.onSlider, modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp).size(18.dp))
    }
}
