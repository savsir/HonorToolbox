package com.savsir.honortoolbox.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.ShapedIcon
import com.savsir.honortoolbox.ui.components.ShizukuCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors
import androidx.compose.material3.ListItemDefaults

private data class Entry(
    val screen: Screen,
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val arg: String? = null,
)

private data class Section(val title: String, val polygon: RoundedPolygon, val entries: List<Entry>)

private val sections = listOf(
    Section(
        "Tema ve görünüm", MaterialShapes.Flower, listOf(
            Entry(Screen.WALLPAPER, Icons.Rounded.Wallpaper, "Canlı duvar kağıdı", "Hareketli duvar kağıdını kilit ekranına da koy"),
            Entry(Screen.THEMES, Icons.Rounded.Palette, "Tema oluşturucu", "Kendi renk temanı yap, kaydet ve paylaş"),
            Entry(Screen.ACCENT_OVERLAY, Icons.Rounded.Colorize, "Sistem vurgu rengi", "Düğmelerin ve vurguların rengini değiştir"),
            Entry(Screen.ICONS, Icons.Rounded.Apps, "İkon teması", "İkonları Pixel gibi tek renkle temalandır"),
        )
    ),
    Section(
        "Hız ve ekran", MaterialShapes.Cookie6Sided, listOf(
            Entry(Screen.PERFORMANCE, Icons.Rounded.Bolt, "Performans modu", "Telefonu daha hızlı çalıştır, bildirim panelinden aç/kapat"),
            Entry(Screen.REFRESH_RATE, Icons.Rounded.Speed, "Ekran akıcılığı", "Ekranı 60, 90 veya 120 Hz'de sabitle"),
        )
    ),
    Section(
        "Gizli ayarlar", MaterialShapes.Cookie9Sided, listOf(
            Entry(Screen.ADS, Icons.Rounded.Campaign, "Reklam ve öneriler", "Sistemdeki reklamları ve önerileri kapat"),
            Entry(Screen.SETTING_HUNTER, Icons.Rounded.Search, "Ayar avcısı", "Bir ayarı değiştirince arkada neyin değiştiğini bul"),
            Entry(Screen.KEY_DATABASE, Icons.Rounded.Storage, "Ayar listesi", "Diğer kullanıcıların bulduğu gizli ayarlar"),
            Entry(Screen.COMPATIBILITY, Icons.Rounded.Verified, "Cihaz uyumluluğu", "Bu telefonda hangi özellikler çalışır?"),
        )
    ),
    Section(
        "Gereksiz uygulamalar ve gizlilik", MaterialShapes.Clover4Leaf, listOf(
            Entry(Screen.DEBLOAT, Icons.Rounded.DeleteSweep, "Gereksiz uygulamaları kapat", "Hangilerinin güvenle kapatılabileceği belirtilir"),
            Entry(Screen.TELEMETRY, Icons.Rounded.Insights, "Veri toplama", "Kullanım verisi gönderen servisleri kapat"),
            Entry(Screen.UPDATE_BLOCKER, Icons.Rounded.Block, "Sistem güncellemelerini durdur", "Otomatik güncellemeleri geçici olarak beklet"),
            Entry(Screen.OAID, Icons.Rounded.PersonOff, "Kişiselleştirilmiş reklam", "Reklam kimliğini kapat veya sıfırla"),
        )
    ),
    Section(
        "Çin ROM", MaterialShapes.Sunny, listOf(
            Entry(Screen.CHINA_ROM, Icons.Rounded.Language, "Çin'e özel uygulamaları temizle", "Çin sürümü telefonlarda gereksiz uygulamalar"),
            Entry(Screen.NETWORK, Icons.Rounded.SettingsInputAntenna, "Ağ ve konum ayarları", "4.5G (VoLTE), 5G ve daha hızlı konum bulma"),
        )
    ),
    Section(
        "Arama", MaterialShapes.Pill, listOf(
            Entry(Screen.CALL_RECORDING, Icons.Rounded.Call, "Arama kaydı", "Honor'un yerleşik arama kaydını aç"),
        )
    ),
    Section(
        "Kurulum ve uygulama", MaterialShapes.Gem, listOf(
            Entry(Screen.SHIZUKU_SETUP, Icons.Rounded.Build, "Kurulum yardımcısı", "Uygulamanın çalışması için gereken Shizuku kurulumu"),
            Entry(Screen.APP_UPDATE, Icons.Rounded.SystemUpdate, "Uygulama güncellemesi", "Uygulamanın yeni sürümünü denetle ve kur"),
        )
    ),
)

@Composable
fun HomeScreen(nav: Navigator) {
    val device = LocalContext.current.app.device
    ToolScaffold(title = "Honor Toolbox", subtitle = device.summary) {
        item { ShizukuCard(onOpenSetup = { nav.go(Screen.SHIZUKU_SETUP) }) }
        sections.forEach { section ->
            item(key = section.title) { SectionHeader(section.title) }
            section.entries.forEachIndexed { i, e ->
                item(key = e.screen.name + (e.arg ?: "")) {
                    SegmentedListItem(
                        onClick = { nav.go(e.screen, e.arg) },
                        shapes = ListItemDefaults.segmentedShapes(i, section.entries.size),
                        colors = segmentColors(),
                        leadingContent = { ShapedIcon(e.icon, polygon = section.polygon, size = 44.dp) },
                        trailingContent = {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(24.dp))
                        },
                        supportingContent = { Text(e.subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    ) {
                        Text(e.title)
                    }
                }
            }
        }
    }
}
