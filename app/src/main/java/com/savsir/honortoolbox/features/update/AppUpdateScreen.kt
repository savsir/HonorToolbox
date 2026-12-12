package com.savsir.honortoolbox.features.update

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import com.savsir.honortoolbox.BuildConfig
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.str
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.LocalMessenger
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.rememberLauncher
import com.savsir.honortoolbox.ui.components.urlIntent
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Checks GitHub for a newer release and installs it after the SHA-256 and signer checks. */
@Composable
fun AppUpdateScreen(nav: Navigator) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val launch = rememberLauncher()
    val scope = rememberCoroutineScope()
    var release by remember { mutableStateOf<Release?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(-1f) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun check() {
        checking = true; error = null
        scope.launch {
            runCatching { Updater.latest() }
                .onSuccess { release = it }
                .onFailure { error = it.message }
            checking = false
        }
    }
    LaunchedEffect(Unit) { check() }

    ToolScaffold(title = stringResource(R.string.app_update_title), subtitle = stringResource(R.string.app_update_version, BuildConfig.VERSION_NAME), onBack = nav::back) {
        item {
            InfoText(
                stringResource(R.string.app_update_info)
            )
        }
        if (checking) item { LoadingBlock() }
        error?.let { e ->
            item {
                SegmentCard {
                    Text(stringResource(R.string.app_update_check_failed), style = MaterialTheme.typography.titleMedium)
                    Text(e, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = ::check) { Text(stringResource(R.string.common_retry)) }
                }
            }
        }
        release?.let { r ->
            val newer = Updater.isNewer(r.version)
            item {
                SegmentCard {
                    Text(
                        if (newer) stringResource(R.string.app_update_new, r.name) else stringResource(R.string.app_update_current, r.name),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(stringResource(R.string.app_update_size, r.apkSize / 1_048_576f))
                    if (r.sha256 == null) {
                        Text(
                            stringResource(R.string.app_update_no_sha),
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        Text(
                            "${r.apkName} · SHA-256 (${r.shaSource}): ${r.sha256}",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    if (progress >= 0f) {
                        LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    }
                    if (newer && r.sha256 != null) {
                        Button(
                            enabled = job == null,
                            onClick = {
                                if (!Updater.canInstall(context)) {
                                    messenger.show(str(R.string.app_update_need_install_permission))
                                    launch(Updater.installPermissionIntent(context))
                                    return@Button
                                }
                                progress = 0f
                                job = scope.launch {
                                    runCatching { Updater.download(context, r) { progress = it } }
                                        .onSuccess { file ->
                                            messenger.show(str(R.string.app_update_verified))
                                            Updater.install(context, file)
                                        }
                                        .onFailure { messenger.show(str(R.string.app_update_not_installed, it.message.orEmpty())) }
                                    progress = -1f
                                    job = null
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.app_update_update)) }
                    }
                    OutlinedButton(onClick = { launch(urlIntent(r.htmlUrl)) }) { Text(stringResource(R.string.app_update_open_github)) }
                }
            }
            if (r.notes.isNotBlank()) {
                item { SectionHeader(stringResource(R.string.app_update_whats_new)) }
                item { SegmentCard { Text(r.notes.take(4000)) } }
            }
        }
    }
}
