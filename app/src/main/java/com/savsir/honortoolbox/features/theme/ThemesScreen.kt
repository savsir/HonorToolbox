package com.savsir.honortoolbox.features.theme

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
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
import com.savsir.honortoolbox.ui.components.ShizukuCard
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

/** Quick system accent colour, saved themes, import of shared theme files and active overlays. */
@Composable
fun ThemesScreen(nav: Navigator) {
    val context = LocalContext.current
    val repo = context.app.themes
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    val exact = status.isReady && MonetTheme.overlaysPossible

    var light by remember { mutableLongStateOf(ThemeSpec.DEFAULT_LIGHT.getValue(ThemeRole.ACCENT)) }
    var dark by remember { mutableLongStateOf(ThemeSpec.DEFAULT_DARK.getValue(ThemeRole.ACCENT)) }
    var editingDark by remember { mutableStateOf(false) }
    var style by remember { mutableStateOf(MonetTheme.Style.TONAL_SPOT) }

    var themes by remember { mutableStateOf<List<ThemeSpec>?>(null) }
    var overlays by remember { mutableStateOf<List<Pair<String, Boolean>>>(emptyList()) }
    var hasMonetBackup by remember { mutableStateOf(MonetTheme.hasBackup(context)) }
    var steps by remember { mutableStateOf<List<OverlayApplier.Step>?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        themes = repo.list()
        overlays = if (ShizukuManager.status.value.isReady) OverlayApplier.installed() else emptyList()
        hasMonetBackup = MonetTheme.hasBackup(context)
    }

    fun resetColors() {
        busy = "Telefonun kendi rengine dönülüyor…"
        scope.launch {
            val r = try {
                val monet = if (MonetTheme.hasBackup(context)) {
                    listOf(OverlayApplier.Step("Sistem renk paleti eski hâline", "settings put secure", MonetTheme.reset(context)))
                } else emptyList()
                val res = monet + OverlayApplier.removeAll()
                reload()
                res
            } finally {
                busy = null
            }
            when {
                r.isEmpty() -> messenger.show("Zaten telefonun kendi rengi kullanılıyor")
                r.all { it.result.isSuccess } -> messenger.show("Telefonun kendi renklerine dönüldü")
                else -> steps = r
            }
        }
    }

    fun saveQuickAsTheme() {
        scope.launch {
            val existing = themes?.map { it.name } ?: repo.list().map { it.name }
            var uniqueName = "Vurgu rengi"
            var index = 2
            while (uniqueName in existing) {
                uniqueName = "Vurgu rengi $index"
                index++
            }
            var spec = ThemeSpec.default(uniqueName).withWallpaperSeed(light.toInt(), style)
            if (exact) {
                spec = spec
                    .with(ThemeRole.ACCENT, Variant.LIGHT, light)
                    .with(ThemeRole.ACCENT, Variant.DARK, dark)
            }
            repo.save(spec)
            messenger.show("\"${spec.name}\" tema olarak kaydedildi")
            reload()
            nav.go(Screen.THEME_EDITOR, spec.name)
        }
    }

    fun import(uri: Uri) {
        scope.launch {
            runCatching { repo.importFrom(uri) }
                .onSuccess { theme ->
                    repo.save(theme)
                    messenger.show("\"${theme.name}\" içe aktarıldı")
                    nav.go(Screen.THEME_EDITOR, theme.name)
                }
                .onFailure { messenger.show("İçe aktarılamadı: ${it.message}") }
        }
    }

    val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) import(uri)
    }

    LaunchedEffect(Unit) { reload() }
    LaunchedEffect(status) {
        if (status.isReady) {
            MonetTheme.currentStyle()?.let { style = it }
            reload()
        }
    }

    val accentTheme = ThemeSpec.default("Ana renk", style = style)
        .with(ThemeRole.ACCENT, Variant.LIGHT, light)
        .with(ThemeRole.ACCENT, Variant.DARK, dark)

    ToolScaffold(
        title = "Renkler ve temalar",
        subtitle = "Sistem vurgu rengini değiştirin veya tema oluşturun",
        onBack = nav::back,
        actions = {
            IconButton(
                onClick = { openDoc.launch(arrayOf("application/json", "application/octet-stream", "*/*")) },
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.Rounded.FileOpen, contentDescription = "Tema dosyası aç")
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.go(Screen.THEME_EDITOR) },
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text("Yeni tema") },
            )
        },
    ) {
        item { ShizukuCard(onOpenSetup = { nav.go(Screen.SHIZUKU_SETUP) }, compact = true) }
        if (!OverlayApplier.isSupported) {
            item { InfoText("Bu özellik Android 12 veya daha yenisini gerektirir; temaları hazırlayıp paylaşabilirsiniz ama bu telefona uygulayamazsınız.") }
        }

        item { SectionHeader("Hızlı vurgu rengi") }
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
                    val (l, d) = WallpaperPalette.accent(seed, style)
                    light = l
                    dark = d
                })
            }
        }
        item {
            SegmentCard(shape = segmentShape(1, 3)) {
                if (exact) {
                    ConnectedChoiceRow(
                        listOf(false, true), editingDark, { editingDark = it },
                    ) { if (it) "Koyu tema" else "Açık tema" }
                } else {
                    Text("Renk tonu", style = MaterialTheme.typography.titleSmall)
                    ConnectedChoiceRow(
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
                                    reload()
                                } finally {
                                    busy = null
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("Uygula") }
                    OutlinedButton(
                        enabled = status.isReady,
                        onClick = ::resetColors,
                        modifier = Modifier.weight(1f),
                    ) { Text("Varsayılana dön") }
                }
                FilledTonalButton(
                    onClick = ::saveQuickAsTheme,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Tema olarak kaydet") }
            }
        }

        item { SectionHeader("Kayıtlı temalar") }
        item {
            InfoText("Birden fazla renk rolünü özelleştirin, canlı önizlemede görün ve .htbtheme dosyası olarak kaydedip paylaşın.")
        }
        val list = themes
        when {
            list == null -> item { LoadingBlock() }
            list.isEmpty() -> item { InfoText("Henüz tema yok. Başlamak için \"Yeni tema\"ya dokunun.") }
            else -> itemsIndexed(list, key = { _, t -> t.name }) { i, t ->
                SegmentedListItem(
                    onClick = { nav.go(Screen.THEME_EDITOR, t.name) },
                    shapes = ListItemDefaults.segmentedShapes(i, list.size),
                    colors = segmentColors(),
                    leadingContent = { Swatches(t) },
                    supportingContent = { Text("${t.author.ifBlank { "Kendi temanız" }} · ${t.style.label}") },
                ) { Text(t.name) }
            }
        }

        item { SectionHeader("Telefonda etkin olan renkler") }
        item {
            SegmentCard(shape = segmentShape(0, 2)) {
                if (overlays.isEmpty()) {
                    Text(
                        if (hasMonetBackup) "Telefonun renk paleti bu uygulamayla değiştirildi."
                        else "Şu an telefonun kendi renkleri kullanılıyor."
                    )
                } else {
                    overlays.forEach { (id, on) -> Text("${if (on) "●" else "○"} $id") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = { scope.launch { reload() } },
                        modifier = Modifier.weight(1f),
                    ) { Text("Yenile") }
                    FilledTonalButton(
                        onClick = ::resetColors,
                        enabled = status.isReady,
                        modifier = Modifier.weight(1f),
                    ) { Text("Varsayılana dön") }
                }
            }
        }
        item {
            TechDetails(shape = segmentShape(1, 2)) {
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

@Composable
private fun Swatches(t: ThemeSpec) {
    Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
        listOf(ThemeRole.ACCENT, ThemeRole.CARD, ThemeRole.PAGE).forEach { role ->
            Box(Modifier.size(28.dp).background(Color(t.color(role, Variant.LIGHT).toInt()), CircleShape))
        }
    }
}
