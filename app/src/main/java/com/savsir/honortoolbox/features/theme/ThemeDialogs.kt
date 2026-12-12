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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R

/** Shown while colours are being applied or a theme file is being built. */
@Composable
fun ApplyingDialog(text: String = stringResource(R.string.theme_applying_colors)) {
    AlertDialog(
        onDismissRequest = {},
        confirmButton = {},
        title = { Text(text) },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CircularProgressIndicator()
                Text(stringResource(R.string.theme_takes_seconds))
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
        title = { Text(if (steps.isEmpty()) stringResource(R.string.theme_nothing_to_apply) else if (ok == steps.size) stringResource(R.string.theme_colors_applied) else stringResource(R.string.theme_steps_ok, ok, steps.size)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (steps.isEmpty()) {
                    Text(stringResource(R.string.theme_nothing_to_apply_body))
                }
                if (steps.isNotEmpty() && ok == steps.size) {
                    Text(stringResource(R.string.theme_restart_apps_hint))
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
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_ok)) } },
    )
}
