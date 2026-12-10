package com.savsir.honortoolbox.features.icons

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.features.theme.ColorPicker
import com.savsir.honortoolbox.features.theme.MonetTheme
import com.savsir.honortoolbox.features.theme.WallpaperColorChooser
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShizukuCard
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.WarningCard
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Number of installed apps shown in the live preview. */
private const val PREVIEW_COUNT = 12

/**
 * Pixel-style themed icons for MagicOS: every app's icon redrawn as one glyph on a chosen shape
 * and colours, packed as an icon theme and handed to Honor's Theme Manager.
 */
@Composable
fun IconsScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var style by remember { mutableStateOf(IconStyle.load(context)) }
    var lastMonetSeed by remember { mutableStateOf(style.monetSeed ?: 0xFF4285F4.toInt()) }
    var editingForeground by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var done by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var showAllPreview by remember { mutableStateOf(false) }
    val hasThemeManager = remember { IconPack.isThemeManagerInstalled(context) }

    fun update(s: IconStyle) {
        style = s
        s.save(context)
    }

    // Live preview of a few installed apps, re-rendered whenever the style changes.
    val allApps = remember { IconPack.apps(context) }
    val previewApps = remember(allApps) { allApps.take(PREVIEW_COUNT) }
    var preview by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    LaunchedEffect(style) {
        preview = withContext(Dispatchers.Default) {
            val (bg, fg) = style.colors(context)
            previewApps.mapNotNull { app ->
                IconRenderer.loadIcon(context, app.info)?.let {
                    runCatching {
                        IconRenderer.render(
                            it,
                            style,
                            bg,
                            fg,
                            size = 144,
                            packageName = app.packageName,
                            context = context,
                        ).asImageBitmap()
                    }.getOrNull()
                }
            }
        }
    }

    ToolScaffold(title = "İkon teması", subtitle = "Tüm uygulama ikonlarını tek renkle temalandır", onBack = nav::back) {
        item { ShizukuCard(onOpenSetup = { nav.go(Screen.SHIZUKU_SETUP) }, compact = true) }
        if (!hasThemeManager) {
            item { WarningCard("Tema yöneticisi bulunamadı", "Bu özellik Honor'un tema uygulamasını gerektirir.") }
        }
        item {
            InfoText(
                "Pixel'deki temalı ikonlar gibi: her uygulamanın ikonu seçtiğiniz şeklin üzerine tek renk olarak çizilir. " +
                    "Kendi tek renkli ikonu olmayan uygulamalar için bu ikon, orijinal ikondan otomatik çıkarılır. " +
                    "Sonuç bir ikon teması olarak tema yöneticisine eklenir; oradan uygularsınız."
            )
        }

        item {
            val previewShape = segmentShape(0, 4)
            SegmentCard(
                modifier = Modifier.clip(previewShape).clickable { showAllPreview = true },
                shape = previewShape,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Önizleme", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Tümünü gör (${allApps.size}) ›",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                val rows = preview.chunked(6)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            row.forEach { Image(it, contentDescription = null, modifier = Modifier.size(48.dp)) }
                            repeat(6 - row.size) { Box(Modifier.size(48.dp)) }
                        }
                    }
                }
            }
        }

        item {
            SegmentCard(shape = segmentShape(1, 4)) {
                Text("Şekil: ${style.shape.label}", style = MaterialTheme.typography.titleSmall)
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(IconShape.entries, key = { it.name }) { shape ->
                        val selected = shape == style.shape
                        val outline = shape.polygon.toShape()
                        Box(
                            Modifier
                                .size(48.dp)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                                    outline,
                                )
                                .then(
                                    if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, outline)
                                    else Modifier
                                )
                                .clip(outline)
                                .clickable { update(style.copy(shape = shape)) }
                        )
                    }
                }
            }
        }

        item {
            SegmentCard(shape = segmentShape(2, 4)) {
                Text("Renkler", style = MaterialTheme.typography.titleSmall)
                ConnectedChoiceRow(IconPalette.entries, style.palette, { update(style.copy(palette = it)) }) { it.label }
                if (style.palette == IconPalette.CUSTOM) {
                    ConnectedChoiceRow(listOf(false, true), editingForeground, { editingForeground = it }) {
                        if (it) "Simge" else "Arka plan"
                    }
                    ColorPicker(
                        argb = if (editingForeground) style.customForeground else style.customBackground,
                        onChange = {
                            update(if (editingForeground) style.copy(customForeground = it) else style.copy(customBackground = it))
                        },
                    )
                } else {
                    ConnectedChoiceRow(
                        listOf(false, true),
                        style.monetSeed != null,
                        { useMonet ->
                            update(style.copy(monetSeed = if (useMonet) lastMonetSeed else null))
                        },
                    ) { if (it) "Monet seç" else "Sistem rengi" }
                    val activeSeed = style.monetSeed
                    if (activeSeed != null) {
                        WallpaperColorChooser(
                            selectedSeed = activeSeed,
                            onPick = { seed ->
                                lastMonetSeed = seed
                                update(style.copy(monetSeed = seed))
                            },
                        )
                        Text("Renk tonu", style = MaterialTheme.typography.titleSmall)
                        ConnectedChoiceRow(
                            MonetTheme.Style.entries,
                            style.monetStyle,
                            { update(style.copy(monetStyle = it)) },
                        ) { it.label }
                        ColorPicker(
                            argb = activeSeed.toLong() and 0xFFFFFFFFL,
                            onChange = { argb ->
                                val s = argb.toInt()
                                lastMonetSeed = s
                                update(style.copy(monetSeed = s))
                            },
                        )
                    } else {
                        InfoText(
                            "Telefonun Material You renklerinden alınır; isterseniz \"Monet seç\" ile duvar kağıdından veya renk seçiciden " +
                                "kendi Monet renginizi seçebilirsiniz. İkonlar açık/koyu moda göre değişmez; ikisinde de bu renklerle görünür."
                        )
                    }
                }
            }
        }

        item {
            SegmentCard(shape = segmentShape(3, 4)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Uygulamanın kendi tek renkli ikonu", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Varsa uygulamanın tasarladığı temalı ikonu kullan (Android 13+). Kapalıyken hepsi otomatik çıkarılır.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ToolSwitch(style.useAppMonochrome) { update(style.copy(useAppMonochrome = it)) }
                }
                Text(
                    "Otomatik simge boyutu: %${(style.glyphScale * 100).toInt()}",
                    style = MaterialTheme.typography.titleSmall,
                )
                Slider(
                    value = style.glyphScale,
                    onValueChange = { style = style.copy(glyphScale = it) },
                    onValueChangeFinished = { style.save(context) },
                    valueRange = IconStyle.MIN_GLYPH_SCALE..IconStyle.MAX_GLYPH_SCALE,
                )
            }
        }

        item {
            Button(
                enabled = status.isReady && hasThemeManager && progress == null,
                onClick = {
                    progress = 0 to 0
                    scope.launch {
                        try {
                            val file = IconPack.build(context, style) { d, t -> progress = d to t }
                            val r = IconPack.install(file)
                            if (r.isSuccess) done = true else failure = r.output.ifBlank { "Dosya kopyalanamadı" }
                        } catch (e: Exception) {
                            failure = e.message ?: e.javaClass.simpleName
                        } finally {
                            progress = null
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Oluştur ve tema yöneticisine ekle") }
        }

        item {
            TechDetails {
                InfoText(
                    "Telefondaki her uygulama için 192 px PNG çizilir ve \"${IconPack.TITLE}\" adlı bir .hnt ikon temasına " +
                        "paketlenir (description.xml, preview/ ve uygulama PNG'leri, transparent_config.xml ve ikon şeklindeki icon_path.svg'yi taşıyan \"icons\" zip'i; " +
                        "bunlar klasörleri buzlu camda tutar ve ikon arkasındaki camı ikonun şekline uydurur). Dosya Shizuku ile şu klasöre kopyalanır:"
                )
                Text(IconPack.THEMES_DIR + "/" + IconPack.FILE_NAME, style = MaterialTheme.typography.bodySmall)
                InfoText(
                    "Sonradan yüklenen uygulamalar temada olmadığından kendi ikonlarıyla görünür; " +
                        "yeni uygulama yükledikten sonra temayı yeniden oluşturun."
                )
            }
        }
    }

    progress?.let { (d, t) ->
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("İkonlar çiziliyor…") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinearWavyProgressIndicator(
                        progress = { if (t == 0) 0f else d / t.toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(if (t == 0) "Uygulamalar okunuyor" else "$d / $t", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
        )
    }
    if (done) {
        AlertDialog(
            onDismissRequest = { done = false },
            title = { Text("İkon teması hazır") },
            text = {
                Text(
                    "Tema yöneticisinde Ben → Temalar (veya Karma → İkonlar) bölümünden \"${IconPack.TITLE}\" temasını açıp uygulayın. " +
                        "Yalnızca ikonlar değişir."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    done = false
                    if (!IconPack.openThemeManager(context)) messenger.show("Tema yöneticisi açılamadı")
                }) { Text("Tema yöneticisini aç") }
            },
            dismissButton = { TextButton(onClick = { done = false }) { Text("Kapat") } },
        )
    }
    failure?.let {
        AlertDialog(
            onDismissRequest = { failure = null },
            title = { Text("İkon teması oluşturulamadı") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { failure = null }) { Text("Tamam") } },
        )
    }
    if (showAllPreview) {
        AllIconsPreviewDialog(
            apps = allApps,
            style = style,
            onDismiss = { showAllPreview = false },
        )
    }
}

@Composable
private fun AllIconsPreviewDialog(
    apps: List<IconPack.App>,
    style: IconStyle,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val (bg, fg) = remember(style) { style.colors(context) }
    val shapeOutline = style.shape.polygon.toShape()
    val cache = remember(style) { mutableStateMapOf<String, ImageBitmap>() }

    val trimmed = query.trim()
    val filtered = remember(apps, trimmed) {
        if (trimmed.isEmpty()) {
            apps
        } else {
            apps.filter {
                it.label.contains(trimmed, ignoreCase = true) ||
                    it.packageName.contains(trimmed, ignoreCase = true)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Tüm önizlemeler (${filtered.size})",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    TextButton(onClick = onDismiss) { Text("Kapat") }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Uygulama veya paket ara…") },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            TextButton(onClick = { query = "" }) { Text("Temizle") }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                )

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 76.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(filtered, key = { "${it.packageName}/${it.className}" }) { app ->
                        val key = "${app.packageName}/${app.className}"
                        val bmp = cache[key]
                        if (bmp == null) {
                            LaunchedEffect(key, style) {
                                val rendered = withContext(Dispatchers.Default) {
                                    IconRenderer.loadIcon(context, app.info)?.let {
                                        runCatching {
                                            IconRenderer.render(
                                                it,
                                                style,
                                                bg,
                                                fg,
                                                size = 144,
                                                packageName = app.packageName,
                                                context = context,
                                            ).asImageBitmap()
                                        }.getOrNull()
                                    }
                                }
                                if (rendered != null) {
                                    cache[key] = rendered
                                }
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (bmp != null) {
                                Image(
                                    bmp,
                                    contentDescription = app.label,
                                    modifier = Modifier.size(56.dp),
                                )
                            } else {
                                Box(Modifier.size(56.dp).background(Color(bg), shapeOutline))
                            }
                            Text(
                                app.label,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}
