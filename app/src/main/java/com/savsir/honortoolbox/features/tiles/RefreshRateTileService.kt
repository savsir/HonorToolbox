package com.savsir.honortoolbox.features.tiles

import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.SystemSettings
import com.savsir.honortoolbox.features.performance.RefreshRate

/**
 * Quick Settings tile that locks the display at its highest refresh rate, or gives it back to the
 * system's adaptive rate.
 */
class RefreshRateTileService : ShizukuTileService() {

    override suspend fun read(): TileState {
        val min = SystemSettings.get(RefreshRate.MIN)?.toFloatOrNull()
        val peak = SystemSettings.get(RefreshRate.PEAK)?.toFloatOrNull()
        val locked = min != null && min == peak
        return TileState(
            on = locked,
            subtitle = if (locked) getString(R.string.tile_hz, min!!.toInt()) else getString(R.string.tile_refresh_adaptive),
        )
    }

    override suspend fun toggle(current: TileState): TileState {
        if (current.on == true) {
            RefreshRate.reset(this)
            return read()
        }
        val max = RefreshRate.supportedRates(this).maxOrNull()
            ?: return TileState(null, getString(R.string.tile_write_failed))
        val report = RefreshRate.lock(this, max)
        return if (report.allVerified) read() else TileState(false, getString(R.string.tile_write_failed))
    }
}
