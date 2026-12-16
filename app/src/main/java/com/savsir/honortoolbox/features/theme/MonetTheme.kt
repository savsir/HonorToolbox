package com.savsir.honortoolbox.features.theme

import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.Shell
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.core.ShizukuManager
import com.savsir.honortoolbox.str
import org.json.JSONObject

/**
 * Sets the system's own Material You (Monet) colours without root.
 *
 * SystemUI's ThemeOverlayController reads `Settings.Secure.theme_customization_overlay_packages`
 * (a JSON object) and regenerates the whole dynamic palette (system_accent1..3, neutral1..2) from
 * its seed whenever the value changes; the shell may write that setting. Fabricated overlays of
 * our own would set exact colours, but recent releases refuse them to a non-root shell
 * ("Non-root shell cannot fabricate overlays"), so this is the path for normal Shizuku.
 *
 * Only one seed colour can be given: Monet derives every tone from it, so the result follows the
 * chosen colour's hue rather than matching it exactly.
 */
object MonetTheme {

    private const val SETTING = "theme_customization_overlay_packages"
    private const val PREFIX = "android.theme.customization."
    private const val KEY_SYSTEM_PALETTE = PREFIX + "system_palette"
    private const val KEY_ACCENT_COLOR = PREFIX + "accent_color"
    private const val KEY_COLOR_SOURCE = PREFIX + "color_source"
    private const val KEY_THEME_STYLE = PREFIX + "theme_style"
    private const val KEY_COLOR_INDEX = PREFIX + "color_index"
    private const val KEY_TIMESTAMP = "_applied_timestamp"

    private const val SOURCE_PRESET = "preset"
    private const val SOURCE_HOME_WALLPAPER = "home_wallpaper"

    private const val PREFS = "monet"
    private const val PREF_BACKUP = "original_setting"

    /** Monet palette styles, as SystemUI names them. */
    enum class Style(val id: String, @StringRes private val labelRes: Int) {
        TONAL_SPOT("TONAL_SPOT", R.string.monet_tonal_spot),
        VIBRANT("VIBRANT", R.string.monet_vibrant),
        EXPRESSIVE("EXPRESSIVE", R.string.monet_expressive),
        SPRITZ("SPRITZ", R.string.monet_spritz),
        MONOCHROMATIC("MONOCHROMATIC", R.string.monet_monochromatic);

        val label: String get() = str(labelRes)

        companion object {
            fun of(id: String): Style? = entries.firstOrNull { it.id == id }
        }
    }

    /** Dynamic colour (and this setting) exists from Android 12. */
    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /**
     * True when exact colours via fabricated overlays are possible: only Shizuku running as root,
     * since recent Android releases refuse them to the shell.
     */
    val overlaysPossible: Boolean get() = ShizukuManager.serviceUid() == 0

    private suspend fun read(): JSONObject {
        val raw = Shell.run("settings get secure $SETTING").stdout.trim()
        return runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
    }

    private suspend fun write(json: JSONObject): ShellResult {
        json.put(KEY_TIMESTAMP, System.currentTimeMillis())
        return Shell.run("settings put secure $SETTING ${Shell.quote(json.toString())}")
    }

    /** The palette style currently set, or null when the system default is used. */
    suspend fun currentStyle(): Style? = Style.of(read().optString(KEY_THEME_STYLE))

    /** The Monet seed currently set in Settings.Secure, or null when using wallpaper/default. */
    suspend fun currentSeed(): Long? {
        val json = read()
        val hex = json.optString(KEY_SYSTEM_PALETTE).ifBlank { json.optString(KEY_ACCENT_COLOR) }
        return if (hex.isBlank()) null else ThemeSpec.parseHex(hex)
    }

    /** Makes [argb] the seed of the system palette, in [style]. The original setting is kept for [reset]. */
    suspend fun applySeed(context: Context, argb: Long, style: Style): List<OverlayApplier.Step> {
        val hex = "%06X".format(argb and 0xFFFFFF)
        val original = read()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(PREF_BACKUP)) prefs.edit { putString(PREF_BACKUP, original.toString()) }
        val json = original
            .put(KEY_COLOR_SOURCE, SOURCE_PRESET)
            .put(KEY_SYSTEM_PALETTE, hex)
            .put(KEY_ACCENT_COLOR, hex)
            .put(KEY_THEME_STYLE, style.id)
        json.remove(KEY_COLOR_INDEX)
        val r = write(json)
        return listOf(OverlayApplier.Step(str(R.string.monet_step, hex, style.label), "settings put secure $SETTING", r))
    }

    /** True when this app changed the system palette and can put the original back. */
    fun hasBackup(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(PREF_BACKUP)

    /**
     * Puts back the setting as it was before this app first changed it. Without a backup the
     * system is told to take its colours from the wallpaper again.
     */
    suspend fun reset(context: Context): ShellResult {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(PREF_BACKUP, null)?.let { saved ->
            val r = write(runCatching { JSONObject(saved) }.getOrElse { JSONObject() })
            if (r.isSuccess) prefs.edit { remove(PREF_BACKUP) }
            return r
        }
        val json = read()
        json.put(KEY_COLOR_SOURCE, SOURCE_HOME_WALLPAPER)
        json.remove(KEY_SYSTEM_PALETTE)
        json.remove(KEY_ACCENT_COLOR)
        json.remove(KEY_COLOR_INDEX)
        return write(json)
    }
}
