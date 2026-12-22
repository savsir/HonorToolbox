package com.savsir.honortoolbox.features.tiles

import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShizukuManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Quick Settings tile that opens the notification history screen of Honor's Phone Manager.
 *
 * That activity is not exported, so neither an app nor the shell may start it. The system's
 * assistant launcher may: the tile points Settings.Secure "assistant" at the activity for a
 * moment, sends the assist key, and puts the user's assistant back.
 */
class NotificationHistoryTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var busy = false

    override fun onStartListening() {
        super.onStartListening()
        if (!historyExists()) {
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
                val r = Shell.run(launchCommand())
                render(Tile.STATE_INACTIVE, if (r.isSuccess) null else getString(R.string.tile_open_failed))
            } finally {
                busy = false
            }
        }
    }

    private fun historyExists(): Boolean = runCatching {
        packageManager.getActivityInfo(HISTORY, PackageManager.MATCH_DISABLED_COMPONENTS)
    }.isSuccess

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

    private companion object {
        val HISTORY = ComponentName(
            "com.hihonor.systemmanager",
            "com.hihonor.notificationmanager.ui.history.NotificationHistoryActivity",
        )

        /**
         * One shell script so the assistant is restored even if the app process dies meanwhile.
         * SystemUI reads the setting when it handles the key, hence the short wait before restoring.
         */
        fun launchCommand(): String {
            val target = HISTORY.flattenToShortString()
            return "orig=\$(settings get secure assistant); " +
                "settings put secure assistant $target && " +
                "cmd statusbar collapse; input keyevent KEYCODE_ASSIST; sleep 1; " +
                "if [ \"\$orig\" = null ] || [ -z \"\$orig\" ]; then settings delete secure assistant; " +
                "else settings put secure assistant \"\$orig\"; fi"
        }
    }
}
