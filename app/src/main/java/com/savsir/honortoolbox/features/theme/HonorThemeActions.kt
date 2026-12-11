package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.features.icons.IconPack
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.Messenger
import com.savsir.honortoolbox.features.wallpaper.CurrentWallpaper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The two kinds of .hnt file this app puts into Honor's Theme Manager. */
enum class HntKind(val title: String) {
    COLORS(HonorColorPack.TITLE),
    ICONS(IconPack.TITLE);

    /**
     * How to apply it without losing the other one: a colour theme applied as a whole theme
     * resets icons and brings its own wallpaper (current or picked when it was built), an icon theme
     * only ever changes icons.
     */
    val hint: String
        get() = when (this) {
            COLORS -> "Tema yöneticisinde \"$title\" temasını Karma → Uygulama stili bölümünden uygulayın. " +
                "Tam tema olarak uygulanırsa ikonlar varsayılana dönebilir; o zaman ikon temanızı yeniden uygulayın. " +
                "Tema, oluştururken seçtiğiniz duvar kağıdını içerir: duvar kağıdını sonradan değiştirirseniz karanlık/aydınlık " +
                "geçişinde eskisi geri gelir, temayı yeniden oluşturun."
            ICONS -> "Tema yöneticisinde \"$title\" temasını Ben → Temalar veya Karma → İkonlar bölümünden uygulayın. " +
                "Yalnızca ikonlar değişir."
        }
}

/**
 * "Your theme is in Theme Manager, here is how to apply it", with a button that opens it.
 * [note] is shown after the hint, e.g. that the wallpaper could not be added.
 */
@Composable
fun ThemeManagerReadyDialog(kind: HntKind, note: String? = null, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (kind == HntKind.COLORS) "Honor renk teması hazır" else "İkon teması hazır") },
        text = { Text(if (note == null) kind.hint else "${kind.hint}\n\n$note") },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                if (!ThemeManagerFiles.open(context)) messenger.show("Tema yöneticisi açılamadı")
            }) { Text("Tema yöneticisini aç") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Kapat") } },
    )
}

/**
 * Builds the Honor colour theme (.hnt) from a [ThemeSpec] and copies it into Theme Manager:
 * asks which parts to colour, shows progress, then how to apply it. Shared by the colour tab and
 * the theme editor. Call [Dialogs] once in the screen.
 */
@Stable
class HonorColorsAction internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val messenger: Messenger,
) {
    /** Honor's Theme Manager is installed, so a colour theme can be added. */
    val available: Boolean = ThemeManagerFiles.isInstalled(context)

    var building by mutableStateOf(false)
        private set
    private var pending by mutableStateOf<ThemeSpec?>(null)
    private var showRoles by mutableStateOf(false)
    private var done by mutableStateOf(false)
    /** The last theme was built without the wallpaper, which could not be read. */
    private var wallpaperMissing by mutableStateOf(false)

    /**
     * Asks which parts to colour with [theme], then builds and installs. [showRoles] names the
     * theme role each part takes its colour from, which only means something in the editor.
     */
    fun start(theme: ThemeSpec, showRoles: Boolean = false) {
        this.showRoles = showRoles
        pending = theme
    }

    /** [wallpaper] is an image picked from the gallery; null takes the current wallpaper. */
    private fun build(theme: ThemeSpec, groups: Set<HonorColorPack.Group>, wallpaper: Uri?) {
        building = true
        scope.launch {
            try {
                runCatching {
                    // A whole theme replaces the home wallpaper with its own, so it carries one:
                    // the picked image, else the current wallpaper
                    val jpeg = withContext(Dispatchers.IO) {
                        if (wallpaper != null) {
                            CurrentWallpaper.jpegFromUri(context, wallpaper) ?: error("Seçilen resim açılamadı")
                        } else CurrentWallpaper.readJpeg(context)
                    }
                    wallpaperMissing = jpeg == null
                    ThemeManagerFiles.install(HonorColorPack.build(context, theme, groups, jpeg))
                }
                    .onSuccess { r -> if (r.isSuccess) done = true else messenger.result(r) }
                    .onFailure { messenger.show("Honor teması oluşturulamadı: ${it.message}") }
            } finally {
                building = false
            }
        }
    }

    @Composable
    fun Dialogs() {
        pending?.let { theme ->
            HonorPackDialog(
                theme = theme,
                showRoles = showRoles,
                onDismiss = { pending = null },
                onBuild = { groups, wallpaper ->
                    pending = null
                    build(theme, groups, wallpaper)
                },
            )
        }
        if (building) ApplyingDialog("Honor teması hazırlanıyor…")
        if (done) {
            val note = if (wallpaperMissing) {
                "Mevcut duvar kağıdı okunamadı (Shizuku gerekli), temaya eklenmedi. Tam tema olarak uygulanırsa " +
                    "duvar kağıdı varsayılana döner; Shizuku'yu açın veya galeriden bir duvar kağıdı seçip temayı yeniden oluşturun."
            } else null
            ThemeManagerReadyDialog(HntKind.COLORS, note) { done = false }
        }
    }
}

@Composable
fun rememberHonorColorsAction(): HonorColorsAction {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messenger = LocalMessenger.current
    return remember(context, scope, messenger) { HonorColorsAction(context, scope, messenger) }
}

@Composable
private fun HonorPackDialog(
    theme: ThemeSpec,
    showRoles: Boolean,
    onDismiss: () -> Unit,
    onBuild: (Set<HonorColorPack.Group>, Uri?) -> Unit,
) {
    var groups by remember { mutableStateOf(HonorColorPack.Group.entries.toSet()) }
    val context = LocalContext.current
    // null: the current wallpaper; otherwise an image picked from the gallery
    var picked by remember { mutableStateOf<Uri?>(null) }
    var thumb by remember { mutableStateOf<ImageBitmap?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) picked = uri
    }
    LaunchedEffect(picked) {
        thumb = picked?.let { uri -> withContext(Dispatchers.IO) { CurrentWallpaper.thumbnail(context, uri) }?.asImageBitmap() }
    }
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
                                if (showRoles) "${g.description} · ${g.role.label}" else g.description,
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
                Text("Duvar kağıdı", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().selectable(picked == null) { picked = null }) {
                    RadioButton(selected = picked == null, onClick = null, modifier = Modifier.padding(12.dp))
                    Text("Mevcut duvar kağıdı")
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().selectable(picked != null) {
                        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                ) {
                    RadioButton(selected = picked != null, onClick = null, modifier = Modifier.padding(12.dp))
                    Text(if (picked == null) "Galeriden seç…" else "Galeriden seçildi · değiştirmek için dokunun", Modifier.weight(1f))
                    thumb?.let {
                        Image(
                            it, contentDescription = "Seçilen duvar kağıdı",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.padding(start = 8.dp).size(40.dp, 72.dp).clip(RoundedCornerShape(6.dp)),
                        )
                    }
                }
                Text(
                    "Tam tema olarak uygulanınca MagicOS ana ekran duvar kağıdını temadan alır; seçtiğiniz resim " +
                        "aydınlık ve karanlık modda kullanılır.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Daireler açık ve koyu temadaki rengi gösterir. Hızlı ayarlar ve Ayarlar ikonları beyaz simgeli olduğundan " +
                        "iki temada da açık temanın rengini, gerekirse koyulaştırılmış olarak alır. Anahtarlar genel vurgu " +
                        "rengine bağlı olduğundan düğme gibi bazı öğeler de bu renge geçebilir. Bildirim arka planlarına dokunulmaz.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onBuild(groups, picked) }, enabled = groups.isNotEmpty()) { Text("Oluştur") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}
