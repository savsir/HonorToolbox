package com.savsir.honortoolbox.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import com.savsir.honortoolbox.core.CommandLog
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The phone and Shizuku details at the top of a log report. */
private fun reportHeader(context: Context): List<String> {
    val d = context.app.device
    return listOfNotNull(
        "Phone: ${d.summary}",
        "Build: ${d.buildId}",
        d.region?.let { "Region: $it" },
        "Shizuku: ${ShizukuManager.status.value.name}, uid ${ShizukuManager.serviceUid() ?: "?"}, API ${ShizukuManager.serviceVersion() ?: "?"}",
        "Commands via: ${if (Shell.usesUserService) "user service" else "newProcess"}",
    )
}

/** Writes the report to the shared cache folder and opens the share sheet. */
private suspend fun shareReport(context: Context, text: String) {
    val file = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        File(dir, "honortoolbox-log.txt").apply { writeText(text) }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "Honor Toolbox log")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, str(R.string.command_log_share)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/**
 * The shell commands the app ran, with their output, kept across restarts; copy or share them with
 * the phone's details for a bug report.
 */
@Composable
fun CommandLogSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf(Shell.history()) }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM) }
    fun report() = CommandLog.report(reportHeader(context), entries)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(stringResource(R.string.command_log_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.command_log_kept, CommandLog.MAX_ENTRIES),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(enabled = entries.isNotEmpty(), onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("HonorToolbox log", report()))
                }) { Text(stringResource(R.string.common_copy)) }
                TextButton(enabled = entries.isNotEmpty(), onClick = {
                    val text = report()
                    scope.launch { runCatching { shareReport(context, text) } }
                }) { Text(stringResource(R.string.common_share)) }
                TextButton(enabled = entries.isNotEmpty(), onClick = { Shell.clearHistory(); entries = emptyList() }) {
                    Text(stringResource(R.string.common_clear))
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
