package com.savsir.honortoolbox.features.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.str

/**
 * The single active colour shared across the "Renkler" and "İkonlar" tabs of "Tema ve renkler".
 * Persisted so switching tabs or leaving the screen never resets the user's chosen colour.
 */
data class ActiveColor(
    val light: Long = ThemeSpec.DEFAULT_LIGHT.getValue(ThemeRole.ACCENT),
    val dark: Long = ThemeSpec.DEFAULT_DARK.getValue(ThemeRole.ACCENT),
    val style: MonetTheme.Style = MonetTheme.Style.TONAL_SPOT,
    val seed: Int? = null,
    val hasUserSelection: Boolean = false,
) {
    fun effectiveSeed(): Int = seed ?: light.toInt()

    fun withWallpaperSeed(newSeed: Int): ActiveColor {
        val (l, d) = WallpaperPalette.accent(newSeed, style)
        return copy(light = l, dark = d, seed = newSeed, hasUserSelection = true)
    }

    fun withPickedColor(argb: Long, editingDark: Boolean, exact: Boolean): ActiveColor = when {
        exact && editingDark -> copy(dark = argb, hasUserSelection = true)
        exact -> copy(light = argb, seed = argb.toInt(), hasUserSelection = true)
        else -> {
            val darkTone = WallpaperPalette.accent(argb.toInt(), style).second
            copy(light = argb, dark = darkTone, seed = argb.toInt(), hasUserSelection = true)
        }
    }

    fun withStyle(newStyle: MonetTheme.Style, exact: Boolean): ActiveColor {
        if (exact) return copy(style = newStyle)
        val base = effectiveSeed()
        val (l, d) = WallpaperPalette.accent(base, newStyle)
        return copy(
            light = if (seed != null) l else light,
            dark = d,
            style = newStyle,
        )
    }

    /**
     * Converts the shared colour into a [ThemeSpec] for previews and [HonorColorPack]: surface
     * roles get harmonious Material You tones from the seed, while accent/control center/settings
     * icons/FAB take the active [light] and [dark] colours.
     */
    fun toThemeSpec(name: String = str(R.string.role_accent)): ThemeSpec {
        val base = ThemeSpec.default(name, style).withWallpaperSeed(effectiveSeed(), style)
        return listOf(
            ThemeRole.ACCENT,
            ThemeRole.CONTROL_CENTER,
            ThemeRole.SETTINGS_ICON,
            ThemeRole.FLOATING,
        ).fold(base) { t, role ->
            t.with(role, Variant.LIGHT, light).with(role, Variant.DARK, dark)
        }
    }
}

private object ThemeColorPrefs {
    private const val PREFS = "theme_active_color"
    private const val KEY_LIGHT = "light"
    private const val KEY_DARK = "dark"
    private const val KEY_STYLE = "style"
    private const val KEY_HAS_SEED = "has_seed"
    private const val KEY_SEED = "seed"
    private const val KEY_HAS_USER = "has_user_selection"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): ActiveColor {
        val p = prefs(context)
        val defaults = ActiveColor()
        val style = MonetTheme.Style.of(p.getString(KEY_STYLE, "").orEmpty()) ?: defaults.style
        val seed = if (p.getBoolean(KEY_HAS_SEED, false)) p.getInt(KEY_SEED, 0) else null
        return ActiveColor(
            light = p.getLong(KEY_LIGHT, defaults.light),
            dark = p.getLong(KEY_DARK, defaults.dark),
            style = style,
            seed = seed,
            hasUserSelection = p.getBoolean(KEY_HAS_USER, false),
        )
    }

    fun save(context: Context, value: ActiveColor) {
        prefs(context).edit {
            putLong(KEY_LIGHT, value.light)
            putLong(KEY_DARK, value.dark)
            putString(KEY_STYLE, value.style.id)
            putBoolean(KEY_HAS_USER, value.hasUserSelection)
            if (value.seed != null) {
                putBoolean(KEY_HAS_SEED, true)
                putInt(KEY_SEED, value.seed)
            } else {
                putBoolean(KEY_HAS_SEED, false)
                remove(KEY_SEED)
            }
        }
    }

    fun clear(context: Context) {
        prefs(context).edit { clear() }
    }
}

@Stable
class ActiveColorController internal constructor(
    private val context: Context,
    initial: ActiveColor,
) {
    var state by mutableStateOf(initial)
        internal set

    private fun update(next: ActiveColor) {
        state = next
        ThemeColorPrefs.save(context, next)
    }

    fun pickWallpaperSeed(seed: Int) = update(state.withWallpaperSeed(seed))

    fun pickColor(argb: Long, editingDark: Boolean, exact: Boolean) =
        update(state.withPickedColor(argb, editingDark, exact))

    fun setStyle(newStyle: MonetTheme.Style, exact: Boolean) =
        update(state.withStyle(newStyle, exact))

    fun resetToSystem() {
        ThemeColorPrefs.clear(context)
        state = ActiveColor(hasUserSelection = false)
    }
}

/**
 * Remembers the shared [ActiveColorController]. On first visit without an explicit user pick,
 * initializes preview state from the device's current Monet seed/style (or wallpaper seed).
 */
@Composable
fun rememberActiveColor(shizukuReady: Boolean): ActiveColorController {
    val context = LocalContext.current
    val controller = remember(context) { ActiveColorController(context, ThemeColorPrefs.load(context)) }
    LaunchedEffect(shizukuReady) {
        if (!shizukuReady || controller.state.hasUserSelection) return@LaunchedEffect
        val sysStyle = MonetTheme.currentStyle()
        val sysSeed = MonetTheme.currentSeed()
        val base = if (sysStyle != null) controller.state.copy(style = sysStyle) else controller.state
        controller.state = when {
            sysSeed != null -> base.withWallpaperSeed(sysSeed.toInt()).copy(hasUserSelection = false)
            else -> {
                val wpSeed = WallpaperPalette.seeds(context).firstOrNull()
                if (wpSeed != null) base.withWallpaperSeed(wpSeed).copy(hasUserSelection = false) else base
            }
        }
    }
    return controller
}
