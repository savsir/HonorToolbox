package com.savsir.honortoolbox.features.tiles

import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.KnownKeys
import com.savsir.honortoolbox.core.SystemSettings

/** Quick Settings tile for VoLTE (HD voice calls over 4G), the same switch as on the network screen. */
class VolteTileService : ShizukuTileService() {

    override suspend fun read(): TileState = when (SystemSettings.get(KnownKeys.VOLTE)) {
        "1" -> TileState(true)
        "0" -> TileState(false)
        // The key is missing on this phone or carrier
        null -> TileState(null, getString(R.string.tile_volte_missing))
        else -> TileState(false)
    }

    override suspend fun toggle(current: TileState): TileState {
        if (current.on == null) return current
        val w = SystemSettings.putVerified(KnownKeys.VOLTE, if (current.on) "0" else "1")
        return if (w.verified) read() else TileState(current.on, getString(R.string.tile_write_failed))
    }
}
