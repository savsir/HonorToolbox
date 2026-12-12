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

/** What a tile shows: on, off or unavailable (null), and an optional subtitle. */
data class TileState(val on: Boolean?, val subtitle: String? = null)

/**
 * A Quick Settings tile that reads and toggles something through Shizuku. It waits for the
 * Shizuku binder (a tile often starts the app process) and shows "Shizuku needed" without it.
 */
abstract class ShizukuTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var busy = false

    /** The current state; runs with Shizuku ready. */
    protected abstract suspend fun read(): TileState

    /** Flips [current] and returns the new state; runs with Shizuku ready. */
    protected abstract suspend fun toggle(current: TileState): TileState

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { if (ready()) render(read()) }
    }

    override fun onClick() {
        super.onClick()
        if (busy) return
        busy = true
        scope.launch {
            try {
                if (ready()) render(toggle(read()))
            } finally {
                busy = false
            }
        }
    }

    private suspend fun ready(): Boolean {
        if (ShizukuManager.awaitReady()) return true
        render(TileState(null, getString(R.string.tile_needs_shizuku)))
        return false
    }

    private fun render(state: TileState) {
        val tile = qsTile ?: return
        tile.state = when (state.on) {
            true -> Tile.STATE_ACTIVE
            false -> Tile.STATE_INACTIVE
            null -> Tile.STATE_UNAVAILABLE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = state.subtitle ?: getString(if (state.on == true) R.string.common_on else R.string.common_off)
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
