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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.savsir.honortoolbox.ui.components.ExpandableSection
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

/** Shared title of every tab of the theme screen. */
internal const val THEME_HUB_TITLE = "Tema ve renkler"

/**
 * One colour, two places to put it: the system accent (Material You palette, or exact overlays
 * with root) and Honor's own apps (a Theme Manager colour theme). Also undoes both.
 */
@Composable
fun ColorTab(nav: Navigator, tabs: @Composable () -> Unit, onOpenSaved: () -> Unit) {
    val context = LocalContext.current
    val repo = context.app.themes
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    val exact = status.isReady && MonetTheme.overlaysPossible
    val honor = rememberHonorColorsAction()

    var light by remember { mutableLongStateOf(ThemeSpec.DEFAULT_LIGHT.getValue(ThemeRole.ACCENT)) }
    var dark by remember { mutableLongStateOf(ThemeSpec.DEFAULT_DARK.getValue(ThemeRole.ACCENT)) }
    var editingDark by remember { mutableStateOf(false) }
    var style by remember { mutableStateOf(MonetTheme.Style.TONAL_SPOT) }

    var overlays by remember { mutableStateOf<List<Pair<String, Boolean>>>(emptyList()) }
    var hasMonetBackup by remember { mutableStateOf(MonetTheme.hasBackup(context)) }
    var steps by remember { mutableStateOf<List<OverlayApplier.Step>?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }

    fun reload() {
        scope.launch {
            overlays = if (ShizukuManager.status.value.isReady) OverlayApplier.installed() else emptyList()
            hasMonetBackup = MonetTheme.hasBackup(context)
        }
    }

    fun resetColors() {
        busy = "Telefonun kendi rengine dönülüyor…"
        scope.launch {
            val r = try {
                val monet = if (MonetTheme.hasBackup(context)) {
                    listOf(OverlayApplier.Step("Sistem renk paleti eski hâline", "settings put secure", MonetTheme.reset(context)))
                } else emptyList()
                monet + OverlayApplier.removeAll()
            } finally {
                busy = null
            }
            reload()
            when {
                r.isEmpty() -> messenger.show("Zaten telefonun kendi rengi kullanılıyor")
                r.all { it.result.isSuccess } -> messenger.show("Telefonun kendi renklerine dönüldü")
                else -> steps = r
            }
        }
    }

    /** The chosen colour as a theme: accent, control center and Settings icons all take it. */
    val colorTheme = listOf(ThemeRole.ACCENT, ThemeRole.CONTROL_CENTER, ThemeRole.SETTINGS_ICON)
        .fold(ThemeSpec.default("Ana renk", style = style)) { t, role ->
            t.with(role, Variant.LIGHT, light).with(role, Variant.DARK, dark)
        }

    fun saveAsTheme() {
        scope.launch {
            val existing = repo.list().map { it.name }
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
            messenger.show("\"${spec.name}\" Temalarım'a kaydedildi")
            nav.go(Screen.THEME_EDITOR, spec.name)
        }
    }

    LaunchedEffect(status) {
        if (status.isReady) MonetTheme.currentStyle()?.let { style = it }
        reload()
    }

    ToolScaffold(
        needsShizuku = true,
        header = tabs,
        title = THEME_HUB_TITLE,
        subtitle = "Telefonun ve Honor uygulamalarının rengini değiştirin",
        onBack = nav::back,
    ) {
        if (!OverlayApplier.isSupported) {
            item { InfoText("Telefon geneli renk Android 12 veya daha yenisini gerektirir. Honor uygulamalarının rengini ve ikonları yine de değiştirebilirsiniz.") }
        }

        item { SectionHeader("1 · Renk seçin") }
        item {
            SegmentCard(shape = segmentShape(0, 2)) {
                WallpaperColorChooser(onPick = { seed ->
                    val (l, d) = WallpaperPalette.accent(seed, style)
                    light = l
                    dark = d
                })
                if (exact && editingDark) {
                    Text("Koyu tema rengi düzenleniyor", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                ColorPicker(
                    argb = if (exact && editingDark) dark else light,
                    onChange = {
                        when {
                            exact && editingDark -> dark = it
                            exact -> light = it
                            else -> {
                                // The system derives the dark tone from this colour; mirror it for Honor's apps
                                light = it
                                dark = WallpaperPalette.accent(it.toInt(), style).second
                            }
                        }
                    },
                )
            }
        }
        item {
            ExpandableSection("Daha fazla seçenek", shape = segmentShape(1, 2)) {
                if (exact) {
                    Text("Açık ve koyu tema için ayrı renk", style = MaterialTheme.typography.titleSmall)
                    ConnectedChoiceRow(listOf(false, true), editingDark, { editingDark = it }) {
                        if (it) "Koyu tema" else "Açık tema"
                    }
                    InfoText("Android 13 ve altında yalnızca şu an kullanılan tema değişir.")
                } else {
                    Text("Renk tonu", style = MaterialTheme.typography.titleSmall)
                    ConnectedChoiceRow(MonetTheme.Style.entries, style, { style = it }) { it.label }
                    InfoText("Sistem seçtiğiniz renkten açık ve koyu tema için uyumlu tonlar üretir; ton, bu tonların ne kadar canlı olacağını belirler.")
                }
                TextButton(onClick = ::saveAsTheme) { Text("Bu rengi Temalarım'a kaydet") }
            }
        }

        item { SectionHeader("2 · Nereye uygulansın?") }
        item {
            SegmentCard(shape = segmentShape(0, 2)) {
                Text("Telefon geneli", style = MaterialTheme.typography.titleMedium)
                InfoText("Düğmeler, açma/kapama anahtarları, seçili öğeler ve Material You kullanan uygulamalar.")
                Button(
                    enabled = status.isReady && OverlayApplier.isSupported,
                    onClick = {
                        busy = "Renk uygulanıyor…"
                        scope.launch {
                            try {
                                steps = if (exact) OverlayApplier.apply(context, colorTheme, setOf(ThemeRole.ACCENT))
                                else MonetTheme.applySeed(context, light, style)
                            } finally {
                                busy = null
                            }
                            reload()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Telefona uygula") }
            }
        }
        item {
            SegmentCard(shape = segmentShape(1, 2)) {
                Text("Honor uygulamaları", style = MaterialTheme.typography.titleMedium)
                InfoText(
                    "Ayarlar, kontrol merkezi ve Honor'un kendi uygulamaları telefon geneli rengini dinlemez. " +
                        "Onlar için bu renkle bir tema hazırlanıp Tema yöneticisine eklenir."
                )
                Button(
                    enabled = status.isReady && honor.available && !honor.building,
                    onClick = { honor.start(colorTheme) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Honor teması oluştur") }
                Text(
                    if (honor.available) HntKind.COLORS.hint else "Bu telefonda Honor Tema yöneticisi bulunamadı.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { SectionHeader("Şu anki durum") }
        item {
            SegmentCard(shape = segmentShape(0, 2)) {
                Text(
                    if (overlays.isNotEmpty() || hasMonetBackup) "Telefon geneli renk bu uygulamayla değiştirildi."
                    else "Telefonun kendi renkleri kullanılıyor."
                )
                OutlinedButton(
                    enabled = status.isReady,
                    onClick = ::resetColors,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Telefonun kendi rengine dön") }
                InfoText("Honor uygulamalarının rengini geri almak için Tema yöneticisinden önceki temanızı uygulayın.")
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
                if (overlays.isNotEmpty()) {
                    Text("Etkin overlay'ler:", style = MaterialTheme.typography.titleSmall)
                    overlays.forEach { (id, on) ->
                        Text("${if (on) "●" else "○"} $id", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    }
                }
                TextButton(onClick = onOpenSaved) { Text("Birden çok rengi ayrı ayrı ayarlamak için: Temalarım") }
            }
        }
    }
    busy?.let { ApplyingDialog(it) }
    steps?.let { StepsDialog(it) { steps = null } }
    honor.Dialogs()
}

/** Saved themes: open one in the editor, start a new one or import a shared file. */
@Composable
fun SavedThemesTab(nav: Navigator, tabs: @Composable () -> Unit) {
    val context = LocalContext.current
    val repo = context.app.themes
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    var themes by remember { mutableStateOf<List<ThemeSpec>?>(null) }

    val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            runCatching { repo.importFrom(uri) }
                .onSuccess { theme ->
                    repo.save(theme)
                    messenger.show("\"${theme.name}\" içe aktarıldı")
                    nav.go(Screen.THEME_EDITOR, theme.name)
                }
                .onFailure { messenger.show("İçe aktarılamadı: ${it.message}") }
        }
    }

    LaunchedEffect(Unit) { themes = repo.list() }

    ToolScaffold(
        needsShizuku = true,
        header = tabs,
        title = THEME_HUB_TITLE,
        subtitle = "Kaydettiğiniz ve içe aktardığınız temalar",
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
        item {
            InfoText(
                "Kartlar, arka plan, kontrol merkezi gibi renkleri ayrı ayrı ayarlayın, önizlemede görün ve " +
                    "dosya olarak paylaşın. Paylaşılan bir tema dosyasını sağ üstteki simgeyle açabilirsiniz."
            )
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
    }
}

@Composable
private fun Swatches(t: ThemeSpec) {
    Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
        listOf(ThemeRole.ACCENT, ThemeRole.CARD, ThemeRole.PAGE).forEach { role ->
            Box(Modifier.size(28.dp).background(Color(t.color(role, Variant.LIGHT).toInt()), CircleShape))
        }
    }
}
