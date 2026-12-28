package com.savsir.honortoolbox.features.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.Badge
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.ConfirmDialog
import com.savsir.honortoolbox.ui.components.ConnectedChoiceRow
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShowMessages
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.ToolSwitch
import com.savsir.honortoolbox.ui.components.segmentColors

/** Creates, prepares or deletes the work profile, and adds or removes copies of apps in it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkProfileScreen(nav: Navigator) {
    val vm: WorkProfileViewModel = viewModel()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf<ProfileApp?>(null) }
    var removing by remember { mutableStateOf<ProfileApp?>(null) }
    var deleting by remember { mutableStateOf<WorkProfile?>(null) }
    ShowMessages(vm.messages)
    LaunchedEffect(status.isReady) { if (status.isReady) vm.reload() }

    val ready = status.isReady && !vm.busy
    val state = vm.state

    ToolScaffold(
        needsShizuku = true,
        title = stringResource(R.string.profile_title),
        subtitle = stringResource(R.string.profile_subtitle),
        help = stringResource(R.string.profile_help),
        onBack = nav::back,
    ) {
        when (state) {
            ProfileState.Loading -> item(key = "profile-loading") {
                if (status.isReady) LoadingBlock() else InfoText(stringResource(R.string.shizuku_not_ready))
            }

            is ProfileState.Failed -> item(key = "profile-failed") {
                SegmentCard {
                    CardNote(stringResource(R.string.common_error, state.message))
                    Button(onClick = vm::reload, enabled = ready, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.common_retry))
                    }
                }
            }

            ProfileState.Missing -> item(key = "profile-missing") {
                SegmentCard {
                    Text(stringResource(R.string.profile_missing_title), style = MaterialTheme.typography.titleMedium)
                    CardNote(stringResource(R.string.profile_missing_body))
                    Button(onClick = vm::create, enabled = ready, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.profile_create))
                    }
                }
            }

            is ProfileState.Present -> {
                val profile = state.profile
                item(key = "profile-card") {
                    SegmentCard {
                        Text(profile.name, style = MaterialTheme.typography.titleMedium)
                        CardNote(
                            stringResource(if (profile.ready) R.string.profile_ready else R.string.profile_not_ready, profile.id),
                        )
                        if (!profile.ready) {
                            Button(onClick = { vm.prepare(profile) }, enabled = ready, shapes = ButtonDefaults.shapes()) {
                                Text(stringResource(R.string.profile_start))
                            }
                        }
                        OutlinedButton(onClick = { deleting = profile }, enabled = ready, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(R.string.profile_delete))
                        }
                    }
                }
                item(key = "profile-search") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        TextField(
                            value = vm.query,
                            onValueChange = { vm.query = it },
                            singleLine = true,
                            shape = CircleShape,
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (vm.query.isNotEmpty()) {
                                    IconButton(onClick = { vm.query = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.common_clear_search))
                                    }
                                }
                            },
                            placeholder = { Text(stringResource(R.string.debloat_search)) },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        ConnectedChoiceRow(AppFilter.entries, vm.filter, onSelect = { vm.filter = it }) {
                            stringResource(
                                when (it) {
                                    AppFilter.NOT_PLAY -> R.string.profile_filter_not_play
                                    AppFilter.IN_PROFILE -> R.string.profile_filter_inside
                                    AppFilter.ALL -> R.string.common_all
                                },
                            )
                        }
                    }
                }
                val query = vm.query.trim()
                val shown = state.apps.filter {
                    when (vm.filter) {
                        AppFilter.NOT_PLAY -> !it.fromPlay
                        AppFilter.IN_PROFILE -> it.inProfile
                        AppFilter.ALL -> true
                    }
                }.filter { query.isEmpty() || it.label.contains(query, true) || it.packageName.contains(query, true) }
                item(key = "profile-count") {
                    SectionHeader(pluralStringResource(R.plurals.profile_app_count, shown.size, shown.size))
                }
                if (shown.isEmpty()) item(key = "profile-empty") { InfoText(stringResource(R.string.profile_no_match)) }
                itemsIndexed(shown, key = { _, it -> it.packageName }) { i, item ->
                    fun toggle() {
                        when {
                            item.inProfile -> removing = item
                            item.sensitive -> adding = item
                            else -> vm.add(profile, item)
                        }
                    }
                    SegmentedListItem(
                        onClick = { if (ready) toggle() },
                        shapes = ListItemDefaults.segmentedShapes(i, shown.size),
                        colors = segmentColors(),
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    item.packageName,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                                if (item.sensitive || !item.inPersonal) {
                                    val cs = MaterialTheme.colorScheme
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (item.sensitive) {
                                            Badge(stringResource(R.string.profile_badge_sensitive), cs.errorContainer, cs.onErrorContainer)
                                        }
                                        if (!item.inPersonal) {
                                            Badge(stringResource(R.string.profile_badge_only_inside), cs.tertiaryContainer, cs.onTertiaryContainer)
                                        }
                                    }
                                }
                            }
                        },
                        trailingContent = { ToolSwitch(checked = item.inProfile, enabled = ready) { toggle() } },
                    ) { Text(item.label) }
                }
            }
        }
    }

    val profile = (state as? ProfileState.Present)?.profile
    adding?.let { item ->
        ConfirmDialog(
            title = stringResource(R.string.profile_sensitive_title, item.label),
            text = stringResource(R.string.profile_sensitive_body),
            confirm = stringResource(R.string.common_add),
            destructive = true,
            onConfirm = { if (profile != null) vm.add(profile, item) },
            onDismiss = { adding = null },
        )
    }
    removing?.let { item ->
        ConfirmDialog(
            title = stringResource(R.string.profile_remove_title, item.label),
            text = stringResource(if (item.inPersonal) R.string.profile_remove_body else R.string.profile_remove_last_body),
            confirm = stringResource(R.string.common_remove),
            destructive = true,
            onConfirm = { if (profile != null) vm.remove(profile, item) },
            onDismiss = { removing = null },
        )
    }
    deleting?.let { target ->
        ConfirmDialog(
            title = stringResource(R.string.profile_delete_title, target.name),
            text = stringResource(R.string.profile_delete_body),
            confirm = stringResource(R.string.common_delete),
            destructive = true,
            onConfirm = { vm.delete(target) },
            onDismiss = { deleting = null },
        )
    }
}
