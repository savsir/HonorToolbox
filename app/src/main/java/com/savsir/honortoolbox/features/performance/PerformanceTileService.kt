package com.savsir.honortoolbox.features.performance

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShizukuManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Quick Settings tile that switches performance mode on and off. */
class PerformanceTileService : TileService() {

    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { refresh() }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            if (!ShizukuManager.awaitReady()) {
                render(null, getString(R.string.tile_needs_shizuku))
                return@launch
            }
            val on = PerformanceMode.isOn(this@PerformanceTileService) ?: false
            val w = PerformanceMode.set(this@PerformanceTileService, !on)
            render(if (w.verified) !on else on, if (w.verified) null else getString(R.string.tile_write_failed))
        }
    }

    private suspend fun refresh() {
        if (!ShizukuManager.awaitReady()) {
            render(null, getString(R.string.tile_needs_shizuku))
            return
        }
        render(PerformanceMode.isOn(this), null)
    }

    private fun render(on: Boolean?, subtitle: String?) {
        val tile = qsTile ?: return
        tile.state = when (on) {
            true -> Tile.STATE_ACTIVE
            false -> Tile.STATE_INACTIVE
            null -> Tile.STATE_UNAVAILABLE
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle ?: getString(if (on == true) R.string.common_on else R.string.common_off)
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
