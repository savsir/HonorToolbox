package com.savsir.honortoolbox.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.Shell
import java.text.DateFormat
import java.util.Date

/** Every shell command the app ran this session, with its output, for checking and bug reports. */
@Composable
fun CommandLogSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var entries by remember { mutableStateOf(Shell.history()) }
    val fmt = remember { DateFormat.getTimeInstance(DateFormat.MEDIUM) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.command_log_title), style = MaterialTheme.typography.titleLarge)
                Row {
                    TextButton(onClick = {
                        val text = entries.joinToString("\n\n") {
                            "$ ${it.command}\n[${it.result.exitCode}] ${it.result.output}"
                        }
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("HonorToolbox log", text))
                    }) { Text(stringResource(R.string.common_copy)) }
                    TextButton(onClick = { Shell.clearHistory(); entries = emptyList() }) { Text(stringResource(R.string.common_clear)) }
                }
            }
            if (entries.isEmpty()) {
                InfoText(stringResource(R.string.command_log_empty))
            }
        }
        LazyColumn(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(entries) { i, e ->
                SegmentCard(shape = segmentShape(i, entries.size)) {
                    Text(
                        stringResource(R.string.command_log_entry, fmt.format(Date(e.timeMillis)), e.result.exitCode),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (e.result.isSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                    Text("$ ${e.command}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    if (e.result.output.isNotBlank()) {
                        Text(
                            e.result.output.take(2000),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
