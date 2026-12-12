package com.savsir.honortoolbox.features.performance

import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.features.tiles.ShizukuTileService
import com.savsir.honortoolbox.features.tiles.TileState

/** Quick Settings tile that switches performance mode on and off. */
class PerformanceTileService : ShizukuTileService() {

    override suspend fun read() = TileState(PerformanceMode.isOn(this))

    override suspend fun toggle(current: TileState): TileState {
        val on = current.on ?: false
        val w = PerformanceMode.set(this, !on)
        return if (w.verified) TileState(!on) else TileState(on, getString(R.string.tile_write_failed))
    }
}
