package com.savsir.honortoolbox.features.theme.schedule

import java.io.File
import java.util.zip.ZipFile

/**
 * Command-line entry point run with the shell identity through Shizuku:
 *
 *     CLASSPATH=<this apk> app_process /system/bin com.savsir.honortoolbox.features.theme.schedule.ThemeSwitchMain \
 *         <hnt path for system_server> <the same file as the shell can read it> \
 *         <scratch hnt path for system_server> <the same scratch file for the shell>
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
 * MagicOS only reads the `com.android.systemui` module; Theme Manager merges the separate status bar
 * icons (and similar modules) into it before installing. [mergeSystemUi] does the same here, into the
 * scratch file, which is then installed instead and deleted. When merging fails, or the merged file
 * is refused, the theme is installed as it is, without those parts.
 *
 * The wallpaper is not asked for (setWallpaper false). The install can still replace a live
 * wallpaper with a still image; ThemeSchedule binds the live wallpaper again afterwards.
 *
 * Prints `TITLE <title>` (from the theme's description.xml, when it has one), `WARN <reason>` when
 * the merged theme could not be used, then `OK` or `ERR <reason>`, then [DONE]. Like OverlayMain it never calls System.exit.
 *
 * Kept by name in proguard-rules.pro.
 */
object ThemeSwitchMain {

    const val DONE = "DONE"
    private val TITLE = Regex("<title>([^<]*)</title>")

    @JvmStatic
    fun main(args: Array<String>) {
        val scratch = args.getOrNull(3)?.let(::File)
        try {
            val path = args.firstOrNull() ?: error("missing theme path")
            val readable = args.getOrNull(1) ?: path
            titleOf(readable)?.let { emit("TITLE $it") }
            val merged = scratch != null && merge(File(readable), scratch)
            val manager = Class.forName("android.hwtheme.HwThemeManager")
            val installHwTheme = manager.getMethod("installHwTheme", String::class.java, Boolean::class.javaPrimitiveType)
            fun install(file: String) = installHwTheme.invoke(null, file, false) as Boolean
            val mergedInstalled = merged && install(args[2])
            if (merged && !mergedInstalled) emit("WARN the merged theme was refused")
            if (mergedInstalled || install(path)) {
                manager.getMethod("updateConfiguration").invoke(null)
                emit("OK")
            } else {
                emit("ERR installHwTheme returned false")
            }
        } catch (t: Throwable) {
            val cause = (t as? java.lang.reflect.InvocationTargetException)?.targetException ?: t
            emit("ERR ${cause.javaClass.name}: ${cause.message}")
        } finally {
            scratch?.delete()
        }
        emit(DONE)
    }

    /** True when [scratch] now holds the merged theme, which is then the one to install. */
    private fun merge(theme: File, scratch: File): Boolean = try {
        mergeSystemUi(theme, scratch).also {
            // system_server reads the file as another user
            if (it) scratch.setReadable(true, false)
        }
    } catch (t: Throwable) {
        emit("WARN could not merge the SystemUI modules: ${t.javaClass.name}: ${t.message}")
        false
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
