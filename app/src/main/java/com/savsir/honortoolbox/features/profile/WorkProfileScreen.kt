package com.savsir.honortoolbox.features.profile

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.ui.Navigator
import com.savsir.honortoolbox.ui.components.CardNote
import com.savsir.honortoolbox.ui.components.ConfirmDialog
import com.savsir.honortoolbox.ui.components.ExpressiveSheet
import com.savsir.honortoolbox.ui.components.InfoText
import com.savsir.honortoolbox.ui.components.LoadingBlock
import com.savsir.honortoolbox.ui.components.PlaceholderSwatch
import com.savsir.honortoolbox.ui.components.SectionHeader
import com.savsir.honortoolbox.ui.components.SegmentCard
import com.savsir.honortoolbox.ui.components.ShowMessages
import com.savsir.honortoolbox.ui.components.TechDetails
import com.savsir.honortoolbox.ui.components.ToolScaffold
import com.savsir.honortoolbox.ui.components.segmentColors

/** The work profile: the apps in it, which open on tap, and below them the ones that can be added. */
@Composable
fun WorkProfileScreen(nav: Navigator) {
    val vm: WorkProfileViewModel = viewModel()
    val status by ShizukuManager.status.collectAsStateWithLifecycle()
    var details by remember { mutableStateOf<ProfileApp?>(null) }
    var adding by remember { mutableStateOf<ProfileApp?>(null) }
    var removing by remember { mutableStateOf<ProfileApp?>(null) }
    var deleting by remember { mutableStateOf<WorkProfile?>(null) }
    ShowMessages(vm.messages)
    LaunchedEffect(status.isReady) { if (status.isReady) vm.reload() }

    val ready = status.isReady && !vm.busy
    val state = vm.state
    val profile = (state as? ProfileState.Present)?.profile

    fun requestAdd(item: ProfileApp) {
        if (item.sensitive) adding = item else if (profile != null) vm.add(profile, item)
    }

    ToolScaffold(
        needsShizuku = true,
        title = stringResource(R.string.profile_title),
        subtitle = if (profile == null) stringResource(R.string.profile_subtitle)
        else stringResource(if (profile.ready) R.string.profile_status_running else R.string.profile_status_stopped, profile.name),
        help = stringResource(R.string.profile_help),
        onBack = nav::back,
        actions = {
            if (profile != null) {
                Box {
                    var menuOpen by remember { mutableStateOf(false) }
                    IconButton(onClick = { menuOpen = true }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.profile_menu))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.profile_delete)) },
                            enabled = ready && vm.working.isEmpty(),
                            onClick = { menuOpen = false; deleting = profile },
                        )
                    }
                }
            }
        },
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
                val current = state.profile
                if (!current.ready) {
                    item(key = "profile-stopped") {
                        SegmentCard {
                            CardNote(stringResource(R.string.profile_not_ready))
                            Button(
                                onClick = { vm.prepare(current) },
                                enabled = ready && vm.working.isEmpty(),
                                shapes = ButtonDefaults.shapes(),
                            ) { Text(stringResource(R.string.profile_start)) }
                        }
                    }
                }
                item(key = "profile-search") { SearchField(vm.query) { vm.query = it } }

                val query = vm.query.trim()
                val found = state.apps.filter {
                    query.isEmpty() || it.label.contains(query, true) || it.packageName.contains(query, true)
                }
                val inside = found.filter { it.inProfile }
                val available = found.filter { !it.inProfile && !(vm.notPlayOnly && it.fromPlay) }

                item(key = "profile-inside") { SectionHeader(stringResource(R.string.profile_section_inside, inside.size)) }
                if (inside.isEmpty()) {
                    item(key = "profile-inside-empty") {
                        InfoText(stringResource(if (query.isEmpty()) R.string.profile_empty else R.string.profile_no_match))
                    }
                }
                appRows(
                    inside, vm, current,
                    onClick = { app -> app.launch?.let { vm.open(current, it) } ?: run { details = app } },
                ) { app ->
                    IconButton(onClick = { details = app }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.profile_app_details, app.label))
                    }
                }

                item(key = "profile-available") {
                    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
                        SectionHeader(
                            stringResource(R.string.profile_section_available, available.size),
                            modifier = Modifier.weight(1f),
                        )
                        FilterChip(
                            selected = vm.notPlayOnly,
                            onClick = { vm.notPlayOnly = !vm.notPlayOnly },
                            label = { Text(stringResource(R.string.profile_filter_not_play)) },
                        )
                    }
                }
                if (available.isEmpty()) {
                    item(key = "profile-available-empty") { InfoText(stringResource(R.string.profile_no_match)) }
                }
                appRows(available, vm, current, onClick = { details = it }) { app ->
                    FilledTonalButton(onClick = { requestAdd(app) }, enabled = ready, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.common_add))
                    }
                }

                item(key = "profile-tech") {
                    TechDetails(Modifier.padding(top = 20.dp)) {
                        CardNote(stringResource(R.string.profile_user_number, current.id))
                    }
                }
            }
        }
    }

    if (profile != null) {
        details?.let { item ->
            ExpressiveSheet(onDismiss = { details = null }, title = item.label) {
                Text(
                    item.packageName,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (item.sensitive) SensitiveNote()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (item.inProfile) {
                        OutlinedButton(
                            onClick = { details = null; removing = item },
                            enabled = ready,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.common_remove)) }
                        item.launch?.let { component ->
                            Button(
                                onClick = { details = null; vm.open(profile, component) },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.weight(1f),
                            ) { Text(stringResource(R.string.profile_open)) }
                        }
                    } else {
                        Button(
                            onClick = { details = null; requestAdd(item) },
                            enabled = ready,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.common_add)) }
                    }
                }
            }
        }
        adding?.let { item ->
            ConfirmDialog(
                title = stringResource(R.string.profile_sensitive_title, item.label),
                text = stringResource(R.string.profile_sensitive_body),
                confirm = stringResource(R.string.common_add),
                destructive = true,
                onConfirm = { vm.add(profile, item) },
                onDismiss = { adding = null },
            )
        }
        removing?.let { item ->
            ConfirmDialog(
                title = stringResource(R.string.profile_remove_title, item.label),
                text = stringResource(if (item.inPersonal) R.string.profile_remove_body else R.string.profile_remove_last_body),
                confirm = stringResource(R.string.common_remove),
                destructive = true,
                onConfirm = { vm.remove(profile, item) },
                onDismiss = { removing = null },
            )
        }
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

/** Rows of [apps]; [action] is the button at the end, replaced by an indicator while the app is changing. */
private fun LazyListScope.appRows(
    apps: List<ProfileApp>,
    vm: WorkProfileViewModel,
    profile: WorkProfile,
    onClick: (ProfileApp) -> Unit,
    action: @Composable (ProfileApp) -> Unit,
) {
    itemsIndexed(apps, key = { _, app -> app.packageName }) { i, app ->
        val working = app.packageName in vm.working
        SegmentedListItem(
            onClick = { if (!working) onClick(app) },
            shapes = ListItemDefaults.segmentedShapes(i, apps.size),
            colors = segmentColors(),
            leadingContent = { AppIcon(vm, profile, app) },
            supportingContent = if (app.sensitive) {
                { SensitiveNote() }
            } else {
                null
            },
            trailingContent = { if (working) LoadingIndicator(Modifier.size(40.dp)) else action(app) },
        ) { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun SensitiveNote() {
    Text(
        stringResource(R.string.profile_badge_sensitive),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun AppIcon(vm: WorkProfileViewModel, profile: WorkProfile, app: ProfileApp) {
    val icon by produceState(vm.cachedIcon(app), app.packageName) { value = vm.icon(profile, app) }
    icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(40.dp)) } ?: PlaceholderSwatch(40.dp)
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    TextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        shape = CircleShape,
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) {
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
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}
