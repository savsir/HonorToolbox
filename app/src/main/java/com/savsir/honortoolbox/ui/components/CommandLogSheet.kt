package com.savsir.honortoolbox.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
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
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf(Shell.history()) }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM) }
    val cs = MaterialTheme.colorScheme
    fun report() = CommandLog.report(reportHeader(context), entries)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = cs.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.command_log_title), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.command_log_kept, CommandLog.MAX_ENTRIES),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    enabled = entries.isNotEmpty(),
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("HonorToolbox log", report()))
                        messenger.show(str(R.string.common_copied))
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.common_copy), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    enabled = entries.isNotEmpty(),
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        val text = report()
                        scope.launch { runCatching { shareReport(context, text) } }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.common_share), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(
                    enabled = entries.isNotEmpty(),
                    onClick = { Shell.clearHistory(); entries = emptyList() },
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.common_clear))
                }
            }
            if (entries.isEmpty()) {
                CardNote(stringResource(R.string.command_log_empty), modifier = Modifier.padding(vertical = 8.dp))
            }
        }
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(entries) { i, e ->
                SegmentCard(shape = segmentShape(i, entries.size), color = cs.surfaceContainerHigh) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            fmt.format(Date(e.timeMillis)),
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant,
                        )
                        Badge(
                            text = stringResource(R.string.common_exit_code, e.result.exitCode),
                            container = if (e.result.isSuccess) cs.primaryContainer else cs.errorContainer,
                            content = if (e.result.isSuccess) cs.onPrimaryContainer else cs.onErrorContainer,
                        )
                    }
                    Text("$ ${e.command}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    if (e.result.output.isNotBlank()) {
                        Text(
                            e.result.output.take(2000),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
