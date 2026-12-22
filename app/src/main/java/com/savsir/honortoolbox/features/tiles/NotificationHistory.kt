package com.savsir.honortoolbox.features.tiles

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShellResult

/**
 * The notification history screen of Honor's Phone Manager. MagicOS has no AOSP history screen
 * in Settings, and this one is not exported, so neither an app nor the shell may start it. The
 * system's assistant launcher may: point Settings.Secure "assistant" at the activity for a moment,
 * send the assist key, and put the user's assistant back.
 */
object NotificationHistory {

    val COMPONENT = ComponentName(
        "com.hihonor.systemmanager",
        "com.hihonor.notificationmanager.ui.history.NotificationHistoryActivity",
    )

    fun exists(context: Context): Boolean = runCatching {
        context.packageManager.getActivityInfo(COMPONENT, PackageManager.MATCH_DISABLED_COMPONENTS)
    }.isSuccess

    /** Opens the screen through Shizuku; needs Shizuku ready. */
    suspend fun open(): ShellResult = Shell.run(command())

    /**
     * One shell script so the assistant is restored even if the app process dies meanwhile.
     * SystemUI reads the setting when it handles the key, hence the short wait before restoring.
     */
    private fun command(): String {
        val target = COMPONENT.flattenToShortString()
        return "orig=\$(settings get secure assistant); " +
            "settings put secure assistant $target && " +
            "cmd statusbar collapse; input keyevent KEYCODE_ASSIST; sleep 1; " +
            "if [ \"\$orig\" = null ] || [ -z \"\$orig\" ]; then settings delete secure assistant; " +
            "else settings put secure assistant \"\$orig\"; fi"
    }
}
