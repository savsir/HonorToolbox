package com.savsir.honortoolbox.features.theme

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.ConfirmDialog
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.ExpandableSection
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch

/**
 * Edits one theme: colour per role and light/dark variant with a live preview of the Settings
 * screen and the control center, applying it to the phone and Honor's apps, saving, export and
 * the overlay map.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeEditorScreen(nav: Navigator, name: String?) {
    val context = LocalContext.current
    val repo = context.app.themes
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    val honor = rememberHonorColorsAction(
        onOpenIcons = { nav.go(Screen.THEMES, ThemeTab.ICONS.id) },
    )

    var theme by remember { mutableStateOf<ThemeSpec?>(null) }
    var savedName by remember { mutableStateOf(name) }
    var variant by remember { mutableStateOf(Variant.LIGHT) }
    var role by remember { mutableStateOf(ThemeRole.ACCENT) }
    var preview by remember { mutableStateOf(PreviewKind.SETTINGS) }
    var applyDialog by remember { mutableStateOf(false) }
    var steps by remember { mutableStateOf<List<OverlayApplier.Step>?>(null) }
    var applying by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var targetsOpen by remember { mutableStateOf(false) }

    LaunchedEffect(name) {
        theme = name?.let { n -> repo.list().firstOrNull { it.name == n } } ?: ThemeSpec.default()
    }

    val exportDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val t = theme ?: return@rememberLauncherForActivityResult
        if (uri != null) scope.launch {
            runCatching { repo.exportTo(t, uri) }
                .onSuccess { messenger.show("Dışa aktarıldı") }
                .onFailure { messenger.show("Dışa aktarılamadı: ${it.message}") }
        }
    }

    fun save(t: ThemeSpec) = scope.launch {
        val old = savedName
        if (old != null && old != t.name) repo.delete(old)
        repo.save(t)
        savedName = t.name
        messenger.show("Kaydedildi")
    }

    fun applyToPhone(t: ThemeSpec) {
        if (MonetTheme.overlaysPossible) {
            applyDialog = true
            return
        }
        // Without root only the system palette seed can be set: the main colour.
        applying = true
        scope.launch {
            try {
                steps = MonetTheme.applySeed(context, t.color(ThemeRole.ACCENT, Variant.LIGHT), t.style)
            } finally {
                applying = false
            }
        }
    }

    val t = theme
    ToolScaffold(
        needsShizuku = true,
        title = t?.name ?: "Tema",
        subtitle = "Renkleri seçin, önizlemede görün",
        onBack = nav::back,
        actions = {
            if (t != null) {
                IconButton(onClick = {
                    scope.launch {
                        val file = repo.exportForShare(t)
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("application/json")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(Intent.createChooser(send, "Temayı paylaş").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Share, "Paylaş") }
                if (savedName != null) {
                    IconButton(onClick = { confirmDelete = true }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Delete, "Sil")
                    }
                }
            }
        },
    ) {
        if (t == null) {
            item { LoadingBlock() }
            return@ToolScaffold
        }

        item { SectionHeader("Önizleme") }
        item {
            SegmentCard {
                ConnectedChoiceRow(PreviewKind.entries, preview, { preview = it }) { it.label }
                ConnectedChoiceRow(Variant.entries, variant, { variant = it }) { if (it == Variant.LIGHT) "Açık" else "Koyu" }
                Box(Modifier.fillMaxWidth().padding(horizontal = 32.dp)) {
                    ThemePreview(t, variant, preview)
                }
            }
        }

        item { SectionHeader("Renkler (${if (variant == Variant.LIGHT) "açık tema" else "koyu tema"})") }
        item {
            SegmentCard(shape = segmentShape(0, 2)) {
                Text("Vurgular", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ThemeRole.ACCENT,
                        ThemeRole.CONTROL_CENTER,
                        ThemeRole.SETTINGS_ICON,
                        ThemeRole.FLOATING,
                    ).forEach { r ->
                        FilterChip(
                            selected = r == role,
                            onClick = { role = r },
                            label = { Text(r.label) },
                            leadingIcon = {
                                Box(Modifier.size(16.dp).background(Color(t.color(r, variant).toInt()), CircleShape))
                            },
                        )
                    }
                }
                Text("Yüzeyler", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ThemeRole.CARD,
                        ThemeRole.PAGE,
                        ThemeRole.BAR,
                    ).forEach { r ->
                        FilterChip(
                            selected = r == role,
                            onClick = { role = r },
                            label = { Text(r.label) },
                            leadingIcon = {
                                Box(Modifier.size(16.dp).background(Color(t.color(r, variant).toInt()), CircleShape))
                            },
                        )
                    }
                }
                ColorSelector(
                    argb = t.color(role, variant),
                    onChange = { theme = t.with(role, variant, it) },
                    showWallpaper = false,
                    showAlpha = MonetTheme.overlaysPossible,
                )
                TextButton(onClick = {
                    val other = if (variant == Variant.LIGHT) Variant.DARK else Variant.LIGHT
                    theme = t.with(role, other, t.color(role, variant))
                }) { Text("Bu rengi ${if (variant == Variant.LIGHT) "koyu" else "açık"} temada da kullan") }
            }
        }
        item {
            ExpandableSection("Tüm renkleri duvar kağıdından doldur", shape = segmentShape(1, 2)) {
                Text("Renk tonu", style = MaterialTheme.typography.titleSmall)
                ConnectedChoiceRow(
                    MonetTheme.Style.entries, t.style, { theme = t.copy(style = it) },
                ) { it.label }
                WallpaperColorChooser(
                    style = t.style,
                    onPick = { seed ->
                        theme = t.withWallpaperSeed(seed, t.style)
                        messenger.show("Açık ve koyu temanın tüm renkleri duvar kağıdından alındı")
                    },
                )
            }
        }

        item { SectionHeader("Uygula") }
        item {
            SegmentCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { applyToPhone(t) },
                        enabled = status.isReady && OverlayApplier.isSupported,
                        modifier = Modifier.weight(1f),
                    ) { Text("Telefon geneli") }
                    Button(
                        onClick = { honor.start(t, showRoles = true, includeSurfacesByDefault = true) },
                        enabled = status.isReady && honor.available && !honor.building,
                        modifier = Modifier.weight(1f),
                    ) { Text("Honor uygulamaları") }
                }
                Text(
                    buildString {
                        if (status.isReady && !MonetTheme.overlaysPossible) {
                            append("Root olmadan telefon geneline yalnızca Ana renk ve renk tonu (${t.style.label}) uygulanır. ")
                        }
                        append(
                            if (honor.available) "Honor uygulamaları (kartlar, arka plan, çubuklar, kayan düğmeler ve vurgular) Tema yöneticisi paketiyle uygulanır."
                            else "Bu telefonda Honor Tema yöneticisi bulunamadı."
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { SectionHeader("Kaydet ve paylaş") }
        item {
            SegmentCard {
                OutlinedTextField(
                    value = t.name, onValueChange = { theme = t.copy(name = it.take(60)) },
                    label = { Text("Tema adı") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = t.author, onValueChange = { theme = t.copy(author = it.take(60)) },
                    label = { Text("Hazırlayan (isteğe bağlı)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { save(t) }, modifier = Modifier.weight(1f)) { Text("Kaydet") }
                    OutlinedButton(
                        onClick = { exportDoc.launch(ThemeRepository.fileName(t.name)) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Dosyaya aktar") }
                }
            }
        }

        item {
            TextButton(onClick = { targetsOpen = !targetsOpen }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text(
                    (if (targetsOpen) "▾ " else "▸ ") + "Gelişmiş: rengin uygulanacağı yerler",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (targetsOpen) {
            item {
                InfoText(
                    "Çoğu kullanıcının bu bölüme dokunması gerekmez. Her satır bir rengin sistemde hangi kaynağa (overlay hedefi) yazılacağını belirtir. " +
                        "Honor'un Ayarlar ve kontrol merkezi kaynak adları MagicOS sürümüne göre değişir; eklediğiniz kaynağı ✓ simgesiyle kontrol edin."
                )
            }
            itemsIndexed(t.targets) { i, target ->
                var lookup by remember(target) { mutableStateOf<String?>(null) }
                SegmentedListItem(
                    onClick = {},
                    shapes = ListItemDefaults.segmentedShapes(i, t.targets.size + 1),
                    colors = segmentColors(),
                    leadingContent = {
                        Box(Modifier.size(28.dp).background(Color(t.color(target.role, target.variant).toInt()), CircleShape))
                    },
                    supportingContent = {
                        Column {
                            Text("${target.targetPackage} · ${target.resource}", fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodySmall)
                            lookup?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                        }
                    },
                    trailingContent = {
                        Row {
                            IconButton(enabled = status.isReady, onClick = {
                                scope.launch {
                                    val r = OverlayApplier.lookup(target.targetPackage, target.resource)
                                    lookup = if (r.isSuccess) "✓ ${r.stdout.lineSequence().firstOrNull().orEmpty()}" else "✗ ${r.output.take(80)}"
                                }
                            }) { Icon(Icons.Rounded.Verified, "Doğrula") }
                            IconButton(onClick = { theme = t.copy(targets = t.targets - target) }) {
                                Icon(Icons.Rounded.Delete, "Kaldır")
                            }
                        }
                    },
                ) { Text("${target.role.label} · ${if (target.variant == Variant.LIGHT) "açık" else "koyu"}") }
            }
            item {
                AddTargetCard(
                    shapeIndex = t.targets.size, count = t.targets.size + 1,
                    onAdd = { theme = t.copy(targets = t.targets + it) },
                    onReset = { theme = t.copy(targets = ThemeSpec.DEFAULT_TARGETS) },
                )
            }
        }
    }

    if (applyDialog && t != null) {
        ApplyDialog(
            onDismiss = { applyDialog = false },
            onApply = { roles ->
                applyDialog = false
                applying = true
                scope.launch {
                    try { steps = OverlayApplier.apply(context, t, roles) } finally { applying = false }
                }
            },
        )
    }
    if (applying) ApplyingDialog()
    honor.Dialogs()
    steps?.let { s -> StepsDialog(s) { steps = null } }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Tema silinsin mi?",
            text = "\"${savedName}\" kalıcı olarak silinir. Telefona uygulanmış renkler değişmez.",
            confirm = "Sil",
            destructive = true,
            onConfirm = { scope.launch { savedName?.let { repo.delete(it) }; nav.back() } },
            onDismiss = { confirmDelete = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddTargetCard(shapeIndex: Int, count: Int, onAdd: (OverlayTarget) -> Unit, onReset: () -> Unit) {
    var role by remember { mutableStateOf(ThemeRole.CONTROL_CENTER) }
    var variant by remember { mutableStateOf(Variant.LIGHT) }
    var pkg by remember { mutableStateOf("com.android.systemui") }
    var res by remember { mutableStateOf("") }
    SegmentCard(shape = segmentShape(shapeIndex, count)) {
        Text("Hedef ekle", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeRole.entries.forEach { r -> FilterChip(selected = r == role, onClick = { role = r }, label = { Text(r.label) }) }
        }
        ConnectedChoiceRow(Variant.entries, variant, { variant = it }) { if (it == Variant.LIGHT) "Açık" else "Koyu" }
        OutlinedTextField(pkg, { pkg = it.trim() }, label = { Text("Hedef paket") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            res, { res = it.trim() }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text("Kaynak") }, placeholder = { Text("$pkg:color/kaynak_adi") },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                enabled = pkg.isNotBlank() && res.contains(":color/"),
                onClick = { onAdd(OverlayTarget(role, variant, pkg, res)); res = "" },
            ) { Text("Ekle") }
            TextButton(onClick = onReset) { Text("Varsayılanlara dön") }
        }
    }
}

@Composable
private fun ApplyDialog(onDismiss: () -> Unit, onApply: (Set<ThemeRole>) -> Unit) {
    var roles by remember { mutableStateOf(ThemeRole.entries.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hangi renkler uygulansın?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ThemeRole.entries.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = r in roles, onCheckedChange = { roles = if (it) roles + r else roles - r })
                        Text(r.label)
                    }
                }
                Text(
                    "Bazı uygulamalar yeni renkleri ancak kapatılıp açılınca gösterir.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onApply(roles) }, enabled = roles.isNotEmpty()) { Text("Uygula") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}
