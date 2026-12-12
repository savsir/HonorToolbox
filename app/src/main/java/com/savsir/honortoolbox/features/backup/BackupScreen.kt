package com.savsir.honortoolbox.features.backup

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.Change
import com.savsir.honortoolbox.core.ChangeJournal
import com.savsir.honortoolbox.core.Packages
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.data.Debloat
import com.savsir.honortoolbox.data.Tweak
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.Badge
import com.savsir.honortoolbox.ui.components.ConfirmDialog
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors
import com.savsir.honortoolbox.ui.components.segmentShape
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun stateLabel(state: Packages.State): String = when (state) {
    Packages.State.ENABLED -> "açık"
    Packages.State.DISABLED -> "kapalı"
    Packages.State.UNINSTALLED -> "kaldırıldı"
    Packages.State.MISSING -> "yok"
}

/** Human names for journal entries, from the key database, the debloat list and the package labels. */
suspend fun changeTitles(context: Context, changes: List<Change>): Map<String, String> {
    val tweaks = context.app.keyDatabase.load()
    val debloat = Debloat.load(context).associate { it.packageName to it.name }
    return changes.associate { c ->
        c.id to when (c) {
            is Change.Setting ->
                tweaks.firstOrNull { it is Tweak.Setting && it.ref == c.ref }?.title ?: c.ref.key
            is Change.Package ->
                debloat[c.pkg]
                    ?: tweaks.firstOrNull { it is Tweak.Package && it.packageName == c.pkg }?.title
                    ?: Packages.label(context, c.pkg)
                    ?: c.pkg
        }
    }
}

private fun detail(c: Change): String = when (c) {
    is Change.Setting -> "${c.ref}: ${c.original ?: "yok"} → ${c.target ?: "silindi"}"
    is Change.Package -> "${c.pkg}: ${stateLabel(c.original)} → ${stateLabel(c.target)}"
}

/**
 * Everything the app has changed on this phone: re-apply what a system update or reset undid, undo
 * one or all of it, and export or import a backup with the themes and the user's own keys.
 */
@Composable
fun BackupScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    val changes by ChangeJournal.changes.collectAsStateWithLifecycle()
    val journalProblem by ChangeJournal.storageProblem.collectAsStateWithLifecycle()
    val lastAutoRun by AutoReapply.lastRun.collectAsStateWithLifecycle()
    var autoReapply by remember { mutableStateOf(AutoReapply.isEnabled(context)) }
    var titles by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var drifted by remember { mutableStateOf<Set<String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Change?>(null) }
    var confirmUndoAll by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<BackupFile?>(null) }

    LaunchedEffect(changes) { titles = changeTitles(context, changes) }
    LaunchedEffect(status, changes, lastAutoRun) {
        drifted = if (status.isReady) ChangeJournal.driftedChanges().map { it.id }.toSet() else null
    }

    fun title(c: Change) = titles[c.id] ?: c.id

    fun runAll(label: String, targets: List<Change>, action: suspend (Change) -> Boolean) {
        busy = true
        scope.launch {
            val ok = targets.count { action(it) }
            messenger.show("$label: $ok / ${targets.size}")
            busy = false
        }
    }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            runCatching { Backup.write(context, uri) }
                .onSuccess { messenger.show("Yedek kaydedildi") }
                .onFailure { messenger.show("Yedeklenemedi: ${it.message}") }
        }
    }
    // Turning the option on asks for notifications; it stays on without them, only silent
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun setAutoReapply(on: Boolean) {
        AutoReapply.setEnabled(context, on)
        autoReapply = on
        if (on && !AutoReapply.canNotify(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val importDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching { Backup.read(context, uri) }
                .onSuccess { pendingImport = it }
                .onFailure { messenger.show("Yedek okunamadı: ${it.message}") }
        }
    }

    ToolScaffold(needsShizuku = true, title = "Yedekle ve geri yükle", subtitle = "Uygulamanın yaptığı değişiklikler", onBack = nav::back) {
        journalProblem?.let { p -> item { JournalProblemCard(p) } }
        item {
            val reset = drifted?.size ?: 0
            SegmentCard(shape = segmentShape(0, 3)) {
                Text(
                    if (changes.isEmpty()) "Henüz bir değişiklik yok" else "${changes.size} değişiklik",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    when {
                        changes.isEmpty() -> "Bu uygulamayla bir ayarı değiştirdiğinizde veya bir uygulamayı kapattığınızda burada listelenir."
                        drifted == null -> "Sıfırlananları görmek için Shizuku'yu başlatın."
                        reset == 0 -> "Hepsi şu an telefonda uygulanmış durumda."
                        else -> "$reset tanesi sıfırlanmış; bir sistem güncellemesi veya sıfırlama bunları geri almış olabilir."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        enabled = status.isReady && !busy && reset > 0,
                        onClick = { runAll("Yeniden uygulandı", changes.filter { it.id in drifted.orEmpty() }, ChangeJournal::reapply) },
                        modifier = Modifier.weight(1f),
                    ) { Text(if (reset > 0) "Yeniden uygula ($reset)" else "Yeniden uygula") }
                    OutlinedButton(
                        enabled = status.isReady && !busy && changes.isNotEmpty(),
                        onClick = { confirmUndoAll = true },
                        modifier = Modifier.weight(1f),
                    ) { Text("Hepsini geri al") }
                }
            }
        }
        item {
            SegmentCard(shape = segmentShape(1, 3)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Güncellemeden sonra yeniden uygula", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Telefon yeniden başladığında veya sistem güncellendiğinde sıfırlanan değişiklikler, Shizuku " +
                                "hazır olur olmaz kendiliğinden yeniden uygulanır ve bir bildirimle haber verilir.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    ToolSwitch(checked = autoReapply, onCheckedChange = ::setAutoReapply)
                }
                if (autoReapply) {
                    Text(
                        "Shizuku root olmadan çalışıyorsa her açılıştan sonra onu başlatmanız gerekir; uygulama işini " +
                            "Shizuku başlayınca yapar. MagicOS'ta Ayarlar > Pil > Uygulama başlatma bölümünden Honor " +
                            "Toolbox'u elle yönetilen yapıp otomatik ve ikincil başlatmaya izin verin.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }
        item {
            SegmentCard(shape = segmentShape(2, 3)) {
                Text("Yedek dosyası", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Değişiklikler, kayıtlı temalarınız ve bulduğunuz ayarlar tek bir dosyaya kaydedilir. Sıfırlamadan sonra " +
                        "veya yeni telefonda içe aktarıp hepsini tek seferde uygulayabilirsiniz.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(onClick = {
                        val date = SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date())
                        export.launch("honortoolbox-yedek-$date.json")
                    }, modifier = Modifier.weight(1f)) { Text("Dışa aktar") }
                    OutlinedButton(
                        onClick = { importDoc.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                        modifier = Modifier.weight(1f),
                    ) { Text("İçe aktar") }
                }
            }
        }
        if (changes.isNotEmpty()) {
            item { SectionHeader("Değişiklikler") }
            itemsIndexed(changes, key = { _, c -> c.id }) { i, c ->
                SegmentedListItem(
                    onClick = { selected = c },
                    shapes = ListItemDefaults.segmentedShapes(i, changes.size),
                    colors = segmentColors(),
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(detail(c), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                            val cs = MaterialTheme.colorScheme
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                when (drifted?.contains(c.id)) {
                                    true -> Badge("Sıfırlanmış", cs.errorContainer, cs.onErrorContainer)
                                    false -> Badge("Uygulanmış", cs.primaryContainer, cs.onPrimaryContainer)
                                    null -> Unit
                                }
                                Text(
                                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(c.time)),
                                    style = MaterialTheme.typography.bodySmall, color = cs.outline,
                                )
                            }
                        }
                    },
                ) { Text(title(c)) }
            }
        }
        item {
            InfoText(
                "Tema renkleri (overlay) ve duvar kağıdı burada izlenmez; temalarınız yedek dosyasına ayrıca eklenir. " +
                    "Uygulamayı kaldırırsanız bu liste de silinir, önce dışa aktarın."
            )
        }
    }

    selected?.let { c ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(title(c)) },
            text = { Text(detail(c)) },
            confirmButton = {
                Column {
                    TextButton(enabled = status.isReady, onClick = {
                        selected = null
                        scope.launch { messenger.show(if (ChangeJournal.reapply(c)) "Yeniden uygulandı" else "Uygulanamadı") }
                    }) { Text("Yeniden uygula") }
                    TextButton(enabled = status.isReady, onClick = {
                        selected = null
                        scope.launch { messenger.show(if (ChangeJournal.undo(c)) "Eski hâline döndü" else "Geri alınamadı") }
                    }) { Text("Eski hâline döndür") }
                    TextButton(onClick = {
                        selected = null
                        ChangeJournal.forget(c)
                        messenger.show("Listeden çıkarıldı; telefonda bir şey değişmedi")
                    }) { Text("Listeden çıkar") }
                }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Kapat") } },
        )
    }

    if (confirmUndoAll) {
        ConfirmDialog(
            title = "${changes.size} değişiklik geri alınsın mı?",
            text = "Her ayar ve uygulama, bu uygulamayla ilk değiştirilmeden önceki hâline döner. Kaldırılan uygulamalar geri yüklenir.",
            confirm = "Hepsini geri al",
            destructive = true,
            onConfirm = { runAll("Geri alındı", changes, ChangeJournal::undo) },
            onDismiss = { confirmUndoAll = false },
        )
    }

    pendingImport?.let { file ->
        val created = if (file.created > 0) DateFormat.getDateTimeInstance().format(Date(file.created)) else "bilinmiyor"
        val sameDevice = file.device == context.app.device.summary
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Yedek içe aktarılsın mı?") },
            text = {
                Text(
                    "Tarih: $created\nTelefon: ${file.device.ifBlank { "bilinmiyor" }}\n" +
                        "${file.changes.size} değişiklik, ${file.themes.size} tema, ${file.userTweaks.size} ayar\n\n" +
                        (if (sameDevice) "" else "Yedek başka bir telefon veya sürümde yapılmış; bazı ayarlar burada işe yaramayabilir.\n\n") +
                        "Temalar ve ayarlar kaydedilir. \"Uygula\" ayrıca değişiklikleri telefona uygular; uygulama tarafından " +
                        "korunan ve bu telefonda olmayan uygulamalar atlanır." +
                        (if (status.isReady) "" else "\n\nDeğişiklikleri uygulamak için önce Shizuku'yu başlatın.")
                )
            },
            confirmButton = {
                TextButton(enabled = status.isReady && file.changes.isNotEmpty(), onClick = {
                    pendingImport = null
                    busy = true
                    scope.launch {
                        runCatching { Backup.restore(context, file, applyChanges = true) }
                            .onSuccess { r -> messenger.show("${r.applied} uygulandı, ${r.failed} başarısız, ${r.skipped} atlandı · ${r.themes} tema") }
                            .onFailure { messenger.show("Geri yüklenemedi: ${it.message}") }
                        busy = false
                    }
                }) { Text("Uygula") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { pendingImport = null }) { Text("Vazgeç") }
                    TextButton(onClick = {
                        pendingImport = null
                        scope.launch {
                            runCatching { Backup.restore(context, file, applyChanges = false) }
                                .onSuccess { r -> messenger.show("${r.themes} tema ve ${r.userTweaks} ayar kaydedildi") }
                                .onFailure { messenger.show("Kaydedilemedi: ${it.message}") }
                        }
                    }) { Text("Yalnızca kaydet") }
                }
            },
        )
    }
}
