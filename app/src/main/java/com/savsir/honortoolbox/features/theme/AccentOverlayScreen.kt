package com.savsir.honortoolbox.features.theme

import com.savsir.honortoolbox.ui.components.TechDetails
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShizukuCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

/** One colour for the system accent, applied with `cmd overlay fabricate` to the framework. */
@Composable
fun AccentOverlayScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var light by remember { mutableLongStateOf(ThemeSpec.DEFAULT_LIGHT.getValue(ThemeRole.ACCENT)) }
    var dark by remember { mutableLongStateOf(ThemeSpec.DEFAULT_DARK.getValue(ThemeRole.ACCENT)) }
    var editingDark by remember { mutableStateOf(false) }
    var steps by remember { mutableStateOf<List<OverlayApplier.Step>?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var style by remember { mutableStateOf(MonetTheme.Style.TONAL_SPOT) }
    // Exact colours need fabricated overlays, which only a root Shizuku may create; otherwise the
    // system's own Material You palette is reseeded.
    val exact = status.isReady && MonetTheme.overlaysPossible
    LaunchedEffect(status) { if (status.isReady) MonetTheme.currentStyle()?.let { style = it } }

    val accentTheme = ThemeSpec.default("Ana renk")
        .with(ThemeRole.ACCENT, Variant.LIGHT, light)
        .with(ThemeRole.ACCENT, Variant.DARK, dark)

    ToolScaffold(title = "Sistem vurgu rengi", subtitle = "Düğmelerin, anahtarların ve vurguların rengi", onBack = nav::back) {
        item { ShizukuCard(onOpenSetup = { nav.go(Screen.SHIZUKU_SETUP) }, compact = true) }
        if (!OverlayApplier.isSupported) {
            item { InfoText("Bu özellik Android 12 veya daha yenisini gerektirir; bu telefonda uygulanamaz.") }
        }
        item {
            InfoText(
                if (exact) {
                    "Telefonun genelinde düğmeler, açma/kapama anahtarları ve seçili öğeler bu renkte görünür. " +
                        "Duvar kağıdınızdan otomatik renk alabilir ya da kendiniz seçebilirsiniz. Açık ve koyu tema için ayrı renk seçilebilir " +
                        "(Android 13 ve altında yalnızca şu an kullanılan tema değişir)."
                } else {
                    "Seçtiğiniz renk telefonun Material You renk paletinin temeli olur: sistem bu renkten açık ve koyu tema için " +
                        "uyumlu tonlar üretir. Duvar kağıdınızdan otomatik renk alabilir ya da kendiniz seçebilirsiniz. " +
                        "Bazı Honor uygulamaları kendi renklerini kullanmaya devam edebilir."
                }
            )
        }
        item {
            SegmentCard(shape = segmentShape(0, 3)) {
                WallpaperColorChooser(onPick = { seed ->
                    val (l, d) = WallpaperPalette.accent(seed)
                    light = l
                    dark = d
                })
            }
        }
        item {
            SegmentCard(shape = segmentShape(1, 3)) {
                if (exact) {
                    com.savsir.honortoolbox.ui.components.ConnectedChoiceRow(
                        listOf(false, true), editingDark, { editingDark = it },
                    ) { if (it) "Koyu tema" else "Açık tema" }
                } else {
                    Text("Renk tonu", style = MaterialTheme.typography.titleSmall)
                    com.savsir.honortoolbox.ui.components.ConnectedChoiceRow(
                        MonetTheme.Style.entries, style, { style = it },
                    ) { it.label }
                }
                ColorPicker(
                    argb = if (exact && editingDark) dark else light,
                    onChange = { if (exact && editingDark) dark = it else light = it },
                )
            }
        }
        item {
            SegmentCard(shape = segmentShape(2, 3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        enabled = status.isReady && OverlayApplier.isSupported,
                        onClick = {
                            busy = "Renk uygulanıyor…"
                            scope.launch {
                                try {
                                    steps = if (exact) OverlayApplier.apply(context, accentTheme, setOf(ThemeRole.ACCENT))
                                    else MonetTheme.applySeed(context, light, style)
                                } finally { busy = null }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Uygula") }
                    OutlinedButton(
                        enabled = status.isReady,
                        onClick = {
                            busy = "Telefonun kendi rengine dönülüyor…"
                            scope.launch {
                                val r = try {
                                    val monet = if (MonetTheme.hasBackup(context)) {
                                        listOf(OverlayApplier.Step("Sistem renk paleti eski hâline", "settings put secure", MonetTheme.reset(context)))
                                    } else emptyList()
                                    monet + OverlayApplier.removeAll()
                                } finally { busy = null }
                                when {
                                    r.isEmpty() -> messenger.show("Zaten telefonun kendi rengi kullanılıyor")
                                    r.all { it.result.isSuccess } -> messenger.show("Telefonun kendi rengine dönüldü")
                                    else -> steps = r
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Varsayılana dön") }
                }
            }
        }
        item {
            TechDetails {
                InfoText(
                    "Root olmadan: renk, Settings.Secure.theme_customization_overlay_packages ayarına Material You " +
                        "tohum rengi (system_palette) olarak yazılır; SystemUI tüm paleti bundan üretir. " +
                        "Root'lu Shizuku ile: renk birebir uygulanmak üzere \"fabricated overlay\" olarak kaydedilir " +
                        "(Android'in yeni sürümleri bunu root olmayan shell'e izin vermez):"
                )
                Text(
                    "cmd overlay fabricate --user 0 --target android --name htb_accent_light_0 " +
                        "android:color/accent_device_default_light 0x1c 0x%08x".format(light and 0xFFFFFFFF),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
    busy?.let { ApplyingDialog(it) }
    steps?.let { StepsDialog(it) { steps = null } }
}
