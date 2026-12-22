package com.savsir.honortoolbox.ui.components

import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.TileService
import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * A segment that offers to add a Quick Settings tile. On Android 13+ the button asks the system to
 * add it; older versions only get [manual] steps for the panel's edit mode.
 */
@Composable
fun AddTileCard(
    service: Class<out TileService>,
    tileLabel: String,
    @DrawableRes tileIcon: Int,
    title: String,
    body: String,
    button: String,
    manual: String,
    index: Int,
    count: Int,
) {
    val context = LocalContext.current
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val requestTile = {
            context.getSystemService(StatusBarManager::class.java).requestAddTileService(
                ComponentName(context, service),
                tileLabel,
                Icon.createWithResource(context, tileIcon),
                context.mainExecutor,
            ) { }
        }
        SegmentedListItem(
            onClick = requestTile,
            shapes = ListItemDefaults.segmentedShapes(index, count),
            colors = segmentColors(),
            leadingContent = {
                ShapedIcon(
                    icon = Icons.Rounded.DashboardCustomize,
                    polygon = MaterialShapes.Cookie4Sided,
                    size = 40.dp,
                )
            },
            supportingContent = { Text(body, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            trailingContent = {
                FilledTonalButton(onClick = requestTile, shapes = ButtonDefaults.shapes()) {
                    Text(button, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
        ) {
            Text(title)
        }
    } else {
        SegmentCard(shape = segmentShape(index, count)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            CardNote(manual)
        }
    }
}
