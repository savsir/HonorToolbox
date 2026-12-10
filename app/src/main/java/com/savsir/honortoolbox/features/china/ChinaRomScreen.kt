package com.savsir.honortoolbox.features.china

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.features.debloat.DebloatScreen
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.Screen
import com.savsir.honortoolbox.ui.components.SegmentCard

/** China ROM cleanup: the debloat list narrowed to China-only apps, plus network fixes. */
@Composable
fun ChinaRomScreen(nav: Navigator) {
    val device = LocalContext.current.app.device
    DebloatScreen(nav, chinaOnly = true) {
        item {
            SegmentCard {
                Text(
                    if (device.isChinaRom) "Bu telefon Çin sürümü yazılım kullanıyor."
                    else "Bu telefon Çin sürümü gibi görünmüyor; yine de Çin'e özel uygulamalar aşağıda listelenir.",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text("Çin sürümü telefonlarda 4.5G aramalar, 5G ve hızlı konum bulma için ağ ayarlarını da düzenlemeniz gerekebilir.")
                OutlinedButton(onClick = { nav.go(Screen.NETWORK) }) { Text("Ağ ve konum ayarları") }
            }
        }
    }
}
