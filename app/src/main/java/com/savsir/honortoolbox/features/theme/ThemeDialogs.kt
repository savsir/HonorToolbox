package com.savsir.honortoolbox.features.theme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/** Shown while colours are being applied or a theme file is being built. */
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

/** The outcome of applying colours: a short "done", or which steps failed and why. */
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
