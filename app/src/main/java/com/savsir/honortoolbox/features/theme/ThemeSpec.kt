package com.savsir.honortoolbox.features.theme

import androidx.annotation.StringRes
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.str
import org.json.JSONArray
import org.json.JSONObject

/** The colour roles a theme sets. Each has a light and a dark variant. */
enum class ThemeRole(val id: String, @StringRes private val labelRes: Int) {
    ACCENT("accent", R.string.role_accent),
    CARD("card", R.string.role_card),
    PAGE("page", R.string.role_page),
    BAR("bar", R.string.role_bar),
    FLOATING("floating", R.string.role_floating),
    CONTROL_CENTER("controlCenter", R.string.role_control_center),
    SETTINGS_ICON("settingsIcon", R.string.role_settings_icon);

    val label: String get() = str(labelRes)

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id }
    }
}

/** Which variant of a role an overlay target receives. */
enum class Variant(val id: String) {
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: LIGHT
    }
}

/**
 * One resource an overlay recolours: [resource] in `package:color/name` form, e.g.
 * `android:color/accent_device_default_light`, inside [targetPackage].
 */
data class OverlayTarget(
    val role: ThemeRole,
    val variant: Variant,
    val targetPackage: String,
    val resource: String,
) {
    fun toJson() = JSONObject()
        .put("role", role.id)
        .put("variant", variant.id)
        .put("target", targetPackage)
        .put("resource", resource)

    companion object {
        fun fromJson(o: JSONObject): OverlayTarget? {
            val role = ThemeRole.of(o.getString("role")) ?: return null
            return OverlayTarget(role, Variant.of(o.getString("variant")), o.getString("target"), o.getString("resource"))
        }
    }
}

/** A named theme: ARGB colours per role and variant, plus where to apply them. */
data class ThemeSpec(
    val name: String,
    val light: Map<ThemeRole, Long>,
    val dark: Map<ThemeRole, Long>,
    val targets: List<OverlayTarget> = DEFAULT_TARGETS,
    val author: String = "",
    val style: MonetTheme.Style = MonetTheme.Style.TONAL_SPOT,
    /** Per-region colours for the Honor colour theme; a region without one follows its role. */
    val regions: Map<ThemeRegion, RegionColor> = emptyMap(),
    /** Tone of the Control Center's "on" colours: dark or light, each also vivid. */
    val controlCenterTone: ControlCenterTone = ControlCenterTone.DARK,
    /** Plate fill of the Settings list icons. */
    val iconPlate: IconPlate = IconPlate.FLAT,
) {
    fun color(role: ThemeRole, variant: Variant): Long =
        (if (variant == Variant.DARK) dark else light)[role] ?: DEFAULT_LIGHT.getValue(role)

    fun with(role: ThemeRole, variant: Variant, argb: Long): ThemeSpec = when (variant) {
        Variant.LIGHT -> copy(light = light + (role to argb))
        Variant.DARK -> copy(dark = dark + (role to argb))
    }

    /**
     * Gives [region] a colour picked by hand. A non-[exact] pick derives the dark tone like the
     * main colour; an exact one changes only the edited variant. Control Center regions keep one
     * colour for both modes.
     */
    fun withRegionColor(region: ThemeRegion, argb: Long, editingDark: Boolean, exact: Boolean): ThemeSpec {
        val current = regions[region]
            ?: RegionColor(region.baseColor(this, Variant.LIGHT), region.baseColor(this, Variant.DARK), manual = true)
        val next = when {
            region.singleVariant -> RegionColor(argb, argb, manual = true)
            exact && editingDark -> current.copy(dark = argb, manual = true)
            exact -> current.copy(light = argb, manual = true)
            else -> RegionColor(argb, WallpaperPalette.accent(argb.toInt(), style).second, manual = true)
        }
        return copy(regions = regions + (region to next))
    }

    /** The hand-picked regions plus [harmony]'s suggestions (from the accent) for the rest. */
    fun withHarmony(harmony: RegionHarmony?): ThemeSpec {
        val accent = color(ThemeRole.ACCENT, Variant.LIGHT)
        val suggested = harmony?.let {
            RegionPalette.suggest(accent, color(ThemeRole.ACCENT, Variant.DARK), accent.toInt(), style, it)
        }.orEmpty()
        return copy(regions = suggested + regions.filterValues { it.manual })
    }

    fun toJson(): String = JSONObject()
        .put("format", FORMAT)
        .put("version", 1)
        .put("name", name)
        .put("author", author)
        .put("style", style.id)
        .put("light", colorsJson(light))
        .put("dark", colorsJson(dark))
        .put("targets", JSONArray(targets.map { it.toJson() }))
        .apply { if (regions.isNotEmpty()) put("regions", ThemeRegion.toJson(regions)) }
        .apply { if (controlCenterTone != ControlCenterTone.DARK) put("controlCenterTone", controlCenterTone.id) }
        .apply { if (iconPlate != IconPlate.FLAT) put("iconPlate", iconPlate.id) }
        .toString(2)

    companion object {
        /** Marks a JSON file as a Honor Toolbox theme. */
        const val FORMAT = "honortoolbox.theme"
        const val FILE_EXTENSION = "htbtheme"

        val DEFAULT_LIGHT: Map<ThemeRole, Long> = mapOf(
            ThemeRole.ACCENT to 0xFF2B4BC8,
            ThemeRole.CARD to 0xFFFFFFFF,
            ThemeRole.PAGE to 0xFFF1F3FA,
            ThemeRole.BAR to 0xFFF1F3FA,
            ThemeRole.FLOATING to 0xFF2B4BC8,
            ThemeRole.CONTROL_CENTER to 0xFF2B4BC8,
            ThemeRole.SETTINGS_ICON to 0xFF2B4BC8,
        )
        val DEFAULT_DARK: Map<ThemeRole, Long> = mapOf(
            ThemeRole.ACCENT to 0xFFB7C4FF,
            ThemeRole.CARD to 0xFF1E2029,
            ThemeRole.PAGE to 0xFF111318,
            ThemeRole.BAR to 0xFF111318,
            ThemeRole.FLOATING to 0xFFB7C4FF,
            ThemeRole.CONTROL_CENTER to 0xFFB7C4FF,
            ThemeRole.SETTINGS_ICON to 0xFFB7C4FF,
        )

        /**
         * Framework resources AOSP defines on every build. Honor's own apps (Settings, the control
         * center) use resources of their own; add those in the overlay map after checking them
         * with "Doğrula" (cmd overlay lookup), since their names differ between MagicOS versions.
         */
        val DEFAULT_TARGETS: List<OverlayTarget> = listOf(
            OverlayTarget(ThemeRole.ACCENT, Variant.LIGHT, "android", "android:color/accent_device_default_light"),
            OverlayTarget(ThemeRole.ACCENT, Variant.DARK, "android", "android:color/accent_device_default_dark"),
            OverlayTarget(ThemeRole.ACCENT, Variant.LIGHT, "android", "android:color/system_accent1_600"),
            OverlayTarget(ThemeRole.ACCENT, Variant.DARK, "android", "android:color/system_accent1_200"),
            OverlayTarget(ThemeRole.PAGE, Variant.LIGHT, "android", "android:color/background_device_default_light"),
            OverlayTarget(ThemeRole.PAGE, Variant.DARK, "android", "android:color/background_device_default_dark"),
        )

        fun default(
            name: String = str(R.string.theme_new),
            style: MonetTheme.Style = MonetTheme.Style.TONAL_SPOT,
        ) = ThemeSpec(name, DEFAULT_LIGHT, DEFAULT_DARK, style = style)

        fun fromJson(text: String): ThemeSpec {
            val o = JSONObject(text)
            require(o.optString("format") == FORMAT) { str(R.string.theme_file_not_ours) }
            val targets = o.optJSONArray("targets")?.let { a ->
                (0 until a.length()).mapNotNull { OverlayTarget.fromJson(a.getJSONObject(it)) }
            } ?: DEFAULT_TARGETS
            return ThemeSpec(
                name = o.getString("name"),
                light = DEFAULT_LIGHT + parseColors(o.optJSONObject("light")),
                dark = DEFAULT_DARK + parseColors(o.optJSONObject("dark")),
                targets = targets,
                author = o.optString("author"),
                style = MonetTheme.Style.of(o.optString("style")) ?: MonetTheme.Style.TONAL_SPOT,
                regions = ThemeRegion.fromJson(o.optJSONObject("regions")),
                controlCenterTone = ControlCenterTone.of(o.optString("controlCenterTone")) ?: ControlCenterTone.DARK,
                iconPlate = IconPlate.of(o.optString("iconPlate")) ?: IconPlate.FLAT,
            )
        }

        private fun colorsJson(map: Map<ThemeRole, Long>) = JSONObject().apply {
            map.forEach { (role, argb) -> put(role.id, toHex(argb)) }
        }

        private fun parseColors(o: JSONObject?): Map<ThemeRole, Long> {
            if (o == null) return emptyMap()
            return o.keys().asSequence().mapNotNull { k ->
                val role = ThemeRole.of(k) ?: return@mapNotNull null
                parseHex(o.getString(k))?.let { role to it }
            }.toMap()
        }

        fun toHex(argb: Long): String = "#%08X".format(argb and 0xFFFFFFFF)

        /** Parses #RRGGBB or #AARRGGBB. */
        fun parseHex(text: String): Long? {
            val h = text.trim().removePrefix("#")
            val v = h.toLongOrNull(16) ?: return null
            return when (h.length) {
                6 -> 0xFF000000 or v
                8 -> v
                else -> null
            }
        }
    }
}
