package com.savsir.honortoolbox.features.tiles

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Quick Settings tile that opens Honor's notification history; see [NotificationHistory]. */
class NotificationHistoryTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var busy = false

    override fun onStartListening() {
        super.onStartListening()
        if (!NotificationHistory.exists(this)) {
            render(Tile.STATE_UNAVAILABLE, getString(R.string.tile_not_on_phone))
            return
        }
        render(Tile.STATE_INACTIVE, null)
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { open() } else open()
    }

    private fun open() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                if (!ShizukuManager.awaitReady()) {
                    render(Tile.STATE_UNAVAILABLE, getString(R.string.tile_needs_shizuku))
                    return@launch
                }
                val r = NotificationHistory.open()
                render(Tile.STATE_INACTIVE, if (r.isSuccess) null else getString(R.string.tile_open_failed))
            } finally {
                busy = false
            }
        }
    }

    private fun render(state: Int, subtitle: String?) {
        val tile = qsTile ?: return
        tile.state = state
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = subtitle
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
