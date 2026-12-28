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
import org.json.JSONObject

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
    /** Per-region colours for the Honor theme: picked by the user or suggested by [harmony]. */
    val regions: Map<ThemeRegion, RegionColor> = emptyMap(),
    /** The harmony suggested region colours follow; null keeps regions on the main colour. */
    val harmony: RegionHarmony? = null,
    /** Tone of the Control Center's "on" colours: dark or light, each also vivid. */
    val controlCenterTone: ControlCenterTone = ControlCenterTone.DARK,
    /** Plate fill of the Settings list icons. */
    val iconPlate: IconPlate = IconPlate.FLAT,
) {
    fun effectiveSeed(): Int = seed ?: light.toInt()

    fun withWallpaperSeed(newSeed: Int): ActiveColor {
        val (l, d) = WallpaperPalette.accent(newSeed, style)
        return copy(light = l, dark = d, seed = newSeed, hasUserSelection = true).withSuggestions()
    }

    fun withPickedColor(argb: Long, editingDark: Boolean, exact: Boolean): ActiveColor = when {
        exact && editingDark -> copy(dark = argb, hasUserSelection = true)
        exact -> copy(light = argb, seed = argb.toInt(), hasUserSelection = true)
        else -> {
            val darkTone = WallpaperPalette.accent(argb.toInt(), style).second
            copy(light = argb, dark = darkTone, seed = argb.toInt(), hasUserSelection = true)
        }
    }.withSuggestions()

    fun withStyle(newStyle: MonetTheme.Style, exact: Boolean): ActiveColor {
        if (exact) return copy(style = newStyle).withSuggestions()
        val base = effectiveSeed()
        val (l, d) = WallpaperPalette.accent(base, newStyle)
        return copy(
            light = if (seed != null) l else light,
            dark = d,
            style = newStyle,
        ).withSuggestions()
    }

    /** Picks [newHarmony] (null: no suggestions) and refills the regions the user did not set. */
    fun withHarmony(newHarmony: RegionHarmony?): ActiveColor = copy(harmony = newHarmony).withSuggestions()

    /** Sets [region]'s colour by hand; see [ThemeSpec.withRegionColor]. */
    fun withRegionColor(region: ThemeRegion, argb: Long, editingDark: Boolean, exact: Boolean): ActiveColor =
        copy(regions = toThemeSpec().withRegionColor(region, argb, editingDark, exact).regions, hasUserSelection = true)

    /** Hands [region] back to the suggestion, or to the main colour when there is none. */
    fun withoutRegion(region: ThemeRegion): ActiveColor = copy(regions = regions - region).withSuggestions()

    fun withControlCenterTone(tone: ControlCenterTone): ActiveColor = copy(controlCenterTone = tone)

    fun withIconPlate(plate: IconPlate): ActiveColor = copy(iconPlate = plate)

    /** Every region back on the main colour, suggestions off. */
    fun withoutRegions(): ActiveColor = copy(regions = emptyMap(), harmony = null)

    /** Recomputes the suggested (non-manual) region colours from the current main colour. */
    private fun withSuggestions(): ActiveColor {
        val manual = regions.filterValues { it.manual }
        val suggested = harmony?.let { RegionPalette.suggest(light, dark, effectiveSeed(), style, it) }.orEmpty()
        return copy(regions = suggested + manual)
    }

    /**
     * Converts the shared colour into a [ThemeSpec] for previews and [HonorColorPack]: surface
     * roles get harmonious Material You tones from the seed, while accent/control center/settings
     * icons/FAB take the active [light] and [dark] colours, and [regions] are carried over.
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
        }.copy(regions = regions, controlCenterTone = controlCenterTone, iconPlate = iconPlate)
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
    private const val KEY_REGIONS = "regions"
    private const val KEY_HARMONY = "harmony"
    private const val KEY_CC_TONE = "control_center_tone"
    private const val KEY_ICON_PLATE = "icon_plate"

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
            regions = p.getString(KEY_REGIONS, null)
                ?.let { runCatching { ThemeRegion.fromJson(JSONObject(it)) }.getOrNull() }
                .orEmpty(),
            harmony = RegionHarmony.of(p.getString(KEY_HARMONY, null)),
            controlCenterTone = ControlCenterTone.of(p.getString(KEY_CC_TONE, null)) ?: defaults.controlCenterTone,
            iconPlate = IconPlate.of(p.getString(KEY_ICON_PLATE, null)) ?: defaults.iconPlate,
        )
    }

    fun save(context: Context, value: ActiveColor) {
        prefs(context).edit {
            putLong(KEY_LIGHT, value.light)
            putLong(KEY_DARK, value.dark)
            putString(KEY_STYLE, value.style.id)
            putBoolean(KEY_HAS_USER, value.hasUserSelection)
            putString(KEY_REGIONS, ThemeRegion.toJson(value.regions).toString())
            if (value.harmony != null) putString(KEY_HARMONY, value.harmony.id) else remove(KEY_HARMONY)
            putString(KEY_CC_TONE, value.controlCenterTone.id)
            putString(KEY_ICON_PLATE, value.iconPlate.id)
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

    fun setHarmony(harmony: RegionHarmony?) = update(state.withHarmony(harmony))

    fun setRegionColor(region: ThemeRegion, argb: Long, editingDark: Boolean, exact: Boolean) =
        update(state.withRegionColor(region, argb, editingDark, exact))

    fun setControlCenterTone(tone: ControlCenterTone) = update(state.withControlCenterTone(tone))

    fun setIconPlate(plate: IconPlate) = update(state.withIconPlate(plate))

    fun clearRegion(region: ThemeRegion) = update(state.withoutRegion(region))

    fun clearRegions() = update(state.withoutRegions())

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
