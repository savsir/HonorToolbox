package com.savsir.honortoolbox.features.theme

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.ActionRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors
import kotlinx.coroutines.launch

/** Saved themes, import of shared theme files and the overlays currently applied. */
@Composable
fun ThemesScreen(nav: Navigator) {
    val context = LocalContext.current
    val repo = context.app.themes
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    var themes by remember { mutableStateOf<List<ThemeSpec>?>(null) }
    var overlays by remember { mutableStateOf<List<Pair<String, Boolean>>>(emptyList()) }

    suspend fun reload() {
        themes = repo.list()
        overlays = OverlayApplier.installed()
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

    LaunchedEffect(Unit) {
        reload()
    }

    ToolScaffold(
        title = "Tema oluşturucu",
        subtitle = "Telefonunuzun renklerini kişiselleştirin",
        onBack = nav::back,
        actions = {
            IconButton(onClick = { openDoc.launch(arrayOf("application/json", "application/octet-stream", "*/*")) }, shapes = IconButtonDefaults.shapes()) {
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
                "Kendi renklerinizi seçin ya da duvar kağıdınızdan otomatik renk alın, sonra tek dokunuşla telefona uygulayın. " +
                    "Ek uygulama kurulmaz ve her şey tek dokunuşla geri alınır. Temalarınızı dosya olarak arkadaşlarınızla da paylaşabilirsiniz."
            )
        }
        if (!OverlayApplier.isSupported) {
            item { InfoText("Bu telefonun Android sürümü eski: temaları hazırlayıp paylaşabilirsiniz ama telefona uygulayamazsınız.") }
        }
        item { SectionHeader("Kayıtlı temalar") }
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
                    supportingContent = { Text(if (t.author.isNotBlank()) t.author else "Kendi temanız") },
                ) { Text(t.name) }
            }
        }
        item { SectionHeader("Telefonda etkin olan renkler") }
        item {
            SegmentCard {
                if (overlays.isEmpty()) {
                    Text(
                        if (MonetTheme.hasBackup(context)) "Telefonun renk paleti bu uygulamayla değiştirildi."
                        else "Şu an telefonun kendi renkleri kullanılıyor."
                    )
                } else {
                    overlays.forEach { (id, on) -> Text("${if (on) "●" else "○"} $id") }
                }
                ActionRow(
                    "Yenile" to { scope.launch { reload() } },
                    "Varsayılan renklere dön" to {
                        scope.launch {
                            val monet = if (MonetTheme.hasBackup(context)) listOf(MonetTheme.reset(context)) else emptyList()
                            val steps = OverlayApplier.removeAll().map { it.result } + monet
                            messenger.show(if (steps.all { it.isSuccess }) "Telefonun kendi renklerine dönüldü" else "Bazı renkler geri alınamadı; ayrıntılar komut günlüğünde")
                            reload()
                        }
                    },
                )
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
