package com.savsir.honortoolbox.features.theme.schedule

import java.util.zip.ZipFile

/**
 * Command-line entry point run with the shell identity through Shizuku:
 *
 *     CLASSPATH=<this apk> app_process /system/bin com.savsir.honortoolbox.features.theme.schedule.ThemeSwitchMain \
 *         <hnt path for system_server> <the same file as the shell can read it>
 *
 * Applies an Honor theme (.hnt) without Theme Manager, through MagicOS's own framework API:
 * `android.hwtheme.HwThemeManager.installHwTheme(path, setWallpaper)` asks the package manager's
 * Honor service (`HwThemeInstaller.pmInstallTheme`) to unpack the theme into `/data/themes`. Its
 * only check is WRITE_MEDIA_STORAGE or SET_WALLPAPER_COMPONENT, both of which the shell holds.
 * `HwThemeManager.updateConfiguration()` then tells every app the theme changed, so colours and
 * launcher icons change at once. The path must be one system_server can read: `/data/media/0/...`,
 * not `/sdcard/...` or `/storage/emulated/0/...` (those report "not found"). The shell itself can't
 * read `/data/media`, so it reads the title through the second, `/sdcard` path.
 *
 * The wallpaper is not asked for (setWallpaper false). The install can still replace a live
 * wallpaper with a still image; ThemeSchedule binds the live wallpaper again afterwards.
 *
 * Prints `TITLE <title>` (from the theme's description.xml, when it has one), then `OK` or
 * `ERR <reason>`, then [DONE]. Like OverlayMain it never calls System.exit.
 *
 * Kept by name in proguard-rules.pro.
 */
object ThemeSwitchMain {

    const val DONE = "DONE"
    private val TITLE = Regex("<title>([^<]*)</title>")

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            val path = args.firstOrNull() ?: error("missing theme path")
            titleOf(args.getOrNull(1) ?: path)?.let { emit("TITLE $it") }
            val manager = Class.forName("android.hwtheme.HwThemeManager")
            val installed = manager.getMethod("installHwTheme", String::class.java, Boolean::class.javaPrimitiveType)
                .invoke(null, path, false) as Boolean
            if (installed) {
                manager.getMethod("updateConfiguration").invoke(null)
                emit("OK")
            } else {
                emit("ERR installHwTheme returned false")
            }
        } catch (t: Throwable) {
            val cause = (t as? java.lang.reflect.InvocationTargetException)?.targetException ?: t
            emit("ERR ${cause.javaClass.name}: ${cause.message}")
        }
        emit(DONE)
    }

    private fun titleOf(path: String): String? = runCatching {
        ZipFile(path).use { zip ->
            val entry = zip.getEntry("description.xml") ?: return null
            val xml = zip.getInputStream(entry).bufferedReader().use { it.readText() }
            TITLE.find(xml)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
        }
    }.getOrNull()

    private fun emit(line: String) {
        System.out.println(line)
        System.out.flush()
    }
}
