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
import androidx.compose.material3.CircularProgressIndicator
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
import com.savsir.honortoolbox.ui.components.ConfirmDialog
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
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
 * screen and the control center, the overlay map, saving, export and applying.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeEditorScreen(nav: Navigator, name: String?) {
    val context = LocalContext.current
    val repo = context.app.themes
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()

    var theme by remember { mutableStateOf<ThemeSpec?>(null) }
    var savedName by remember { mutableStateOf(name) }
    var variant by remember { mutableStateOf(Variant.LIGHT) }
    var role by remember { mutableStateOf(ThemeRole.ACCENT) }
    var preview by remember { mutableStateOf(PreviewKind.SETTINGS) }
    var applyDialog by remember { mutableStateOf(false) }
    var steps by remember { mutableStateOf<List<OverlayApplier.Step>?>(null) }
    var applying by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var honorDialog by remember { mutableStateOf(false) }
    var honorBuilding by remember { mutableStateOf(false) }
    var honorInstalled by remember { mutableStateOf(false) }
    val hasThemeManager = remember { ThemeManagerFiles.isInstalled(context) }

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
        item {
            SegmentCard(shape = segmentShape(0, 2)) {
                OutlinedTextField(
                    value = t.name, onValueChange = { theme = t.copy(name = it.take(60)) },
                    label = { Text("Tema adı") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = t.author, onValueChange = { theme = t.copy(author = it.take(60)) },
                    label = { Text("Hazırlayan (isteğe bağlı)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item {
            SegmentCard(shape = segmentShape(1, 2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { save(t) }, modifier = Modifier.weight(1f)) { Text("Kaydet") }
                    OutlinedButton(
                        onClick = { exportDoc.launch(ThemeRepository.fileName(t.name)) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Dışa aktar") }
                }
                Button(
                    onClick = {
                        if (MonetTheme.overlaysPossible) {
                            applyDialog = true
                        } else {
                            // Without root only the system palette seed can be set: the main colour.
                            applying = true
                            scope.launch {
                                try {
                                    steps = MonetTheme.applySeed(
                                        context, t.color(ThemeRole.ACCENT, Variant.LIGHT), t.style,
                                    )
                                } finally { applying = false }
                            }
                        }
                    },
                    enabled = status.isReady && OverlayApplier.isSupported,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Telefona uygula") }
                if (status.isReady && !MonetTheme.overlaysPossible) {
                    Text(
                        "Root olmadan telefona ana renk ve seçili renk tonu (${t.style.label}) uygulanır; sistem açık ve koyu tema için " +
                            "diğer tonları bu renkten kendisi üretir. Diğer renkleri birebir uygulamak için Shizuku'nun root ile çalışması gerekir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item { SectionHeader("Honor uygulamaları") }
        item {
            SegmentCard {
                Text("Honor teması (Tema yöneticisi)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Ayarlar, kontrol merkezi ve Honor'un kendi uygulamaları sistem vurgu rengini dinlemez; renklerini Tema " +
                        "yöneticisinde uygulanan temadan alır. Bu temanın Ana renk ve Kontrol merkezi renkleriyle bir Honor " +
                        "teması oluşturulur; hızlı ayarlar, anahtarlar ve alt sekme çubuğu ayrı ayrı seçilebilir.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { honorDialog = true },
                        enabled = status.isReady && hasThemeManager && !honorBuilding,
                        modifier = Modifier.weight(1f),
                    ) { Text("Honor teması oluştur") }
                    if (honorInstalled) {
                        OutlinedButton(
                            onClick = { if (!ThemeManagerFiles.open(context)) messenger.show("Tema yöneticisi açılamadı") },
                            modifier = Modifier.weight(1f),
                        ) { Text("Tema yöneticisini aç") }
                    }
                }
                Text(
                    if (!hasThemeManager) "Bu telefonda Honor Tema yöneticisi bulunamadı."
                    else "Tema yöneticisinde \"${HonorColorPack.TITLE}\" temasını uygulayın. Tam tema olarak uygulamak ikonları ve " +
                        "duvar kağıdını varsayılana döndürebilir; Karma bölümünden yalnızca uygulama stilini seçebilir veya ardından " +
                        "ikon temanızı yeniden uygulayabilirsiniz.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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

        item { SectionHeader("Otomatik renk") }
        item {
            SegmentCard {
                Text("Renk tonu", style = MaterialTheme.typography.titleSmall)
                ConnectedChoiceRow(
                    MonetTheme.Style.entries, t.style, { theme = t.copy(style = it) },
                ) { it.label }
                WallpaperColorChooser(onPick = { seed ->
                    theme = t.withWallpaperSeed(seed, t.style)
                    messenger.show("Açık ve koyu temanın tüm renkleri duvar kağıdından alındı")
                })
            }
        }

        item { SectionHeader("Renkler (${if (variant == Variant.LIGHT) "açık tema" else "koyu tema"})") }
        item {
            SegmentCard {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeRole.entries.forEach { r ->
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
                ColorPicker(
                    argb = t.color(role, variant),
                    onChange = { theme = t.with(role, variant, it) },
                )
                TextButton(onClick = {
                    val other = if (variant == Variant.LIGHT) Variant.DARK else Variant.LIGHT
                    theme = t.with(role, other, t.color(role, variant))
                }) { Text("Bu rengi ${if (variant == Variant.LIGHT) "koyu" else "açık"} temada da kullan") }
            }
        }

        item { SectionHeader("Gelişmiş: rengin uygulanacağı yerler") }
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
    if (honorBuilding) ApplyingDialog("Honor teması hazırlanıyor…")
    if (honorDialog && t != null) {
        HonorPackDialog(
            theme = t,
            onDismiss = { honorDialog = false },
            onBuild = { groups ->
                honorDialog = false
                honorBuilding = true
                scope.launch {
                    try {
                        val r = runCatching { ThemeManagerFiles.install(HonorColorPack.build(context, t, groups)) }
                        r.onSuccess { res ->
                            honorInstalled = res.isSuccess
                            messenger.result(res, "\"${HonorColorPack.TITLE}\" Tema yöneticisine eklendi")
                        }.onFailure { messenger.show("Tema oluşturulamadı: ${it.message}") }
                    } finally { honorBuilding = false }
                }
            },
        )
    }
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
private fun HonorPackDialog(theme: ThemeSpec, onDismiss: () -> Unit, onBuild: (Set<HonorColorPack.Group>) -> Unit) {
    var groups by remember { mutableStateOf(HonorColorPack.Group.entries.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Neler boyansın?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                HonorColorPack.Group.entries.forEach { g ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = g in groups, onCheckedChange = { groups = if (it) groups + g else groups - g })
                        Column(Modifier.weight(1f)) {
                            Text(g.label)
                            Text(
                                "${g.description} · ${g.role.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Variant.entries.forEach { v ->
                            Box(
                                Modifier.padding(start = 4.dp).size(20.dp)
                                    .background(Color(g.color(theme, v).toInt()), CircleShape)
                            )
                        }
                    }
                }
                Text(
                    "Anahtarlar genel vurgu rengine bağlı olduğundan düğme gibi bazı öğeler de bu renge geçebilir. " +
                        "Daireler açık ve koyu temadaki rengi gösterir. Hızlı ayarlar ve Ayarlar ikonları beyaz simgeli olduğundan " +
                        "iki temada da açık temanın rengini, gerekirse koyulaştırılmış olarak alır. " +
                        "Bildirim arka planlarına dokunulmaz.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onBuild(groups) }, enabled = groups.isNotEmpty()) { Text("Oluştur") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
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

/** Shown while overlays are being applied by the helper process. */
@Composable
fun ApplyingDialog(text: String = "Renkler uygulanıyor…") {
    AlertDialog(
        onDismissRequest = {},
        confirmButton = {},
        title = { Text(text) },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CircularProgressIndicator()
                Text("Bu birkaç saniye sürebilir.")
            }
        },
    )
}

@Composable
fun StepsDialog(steps: List<OverlayApplier.Step>, onDismiss: () -> Unit) {
    val ok = steps.count { it.result.isSuccess }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (steps.isEmpty()) "Uygulanacak bir şey yok" else if (ok == steps.size) "Renkler uygulandı" else "$ok / ${steps.size} adım başarılı") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (steps.isEmpty()) {
                    Text("Seçilen renkler için uygulanacak bir yer tanımlı değil. Android 13 ve altında yalnızca şu an kullanılan açık veya koyu temanın renkleri uygulanabilir.")
                }
                if (steps.isNotEmpty() && ok == steps.size) {
                    Text("Bazı uygulamalar yeni renkleri ancak kapatılıp açılınca gösterir.")
                }
                if (ok != steps.size) steps.forEach { s ->
                    Text(
                        (if (s.result.isSuccess) "✓ " else "✗ ") + s.label,
                        color = if (s.result.isSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                    if (!s.result.isSuccess && s.result.output.isNotBlank()) {
                        Text(s.result.output.take(300), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tamam") } },
    )
}
