package com.savsir.honortoolbox.core

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.app
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** The app's language; [tag] is empty for the phone's language. */
enum class AppLanguage(val tag: String, @StringRes val labelRes: Int?, val nativeName: String?) {
    SYSTEM("", R.string.settings_language_system, null),
    ENGLISH("en", null, "English"),
    TURKISH("tr", null, "Türkçe");

    companion object {
        fun of(tag: String?): AppLanguage =
            entries.firstOrNull { it.tag.isNotEmpty() && it.tag == tag?.substringBefore('-') } ?: SYSTEM
    }
}

enum class ThemeMode(@StringRes val labelRes: Int) {
    SYSTEM(R.string.settings_theme_system),
    LIGHT(R.string.variant_light_title),
    DARK(R.string.variant_dark_title),
}

/**
 * App-wide preferences: language, light or dark theme and dynamic colour.
 *
 * Android 13+ keeps the language itself (per-app language, also shown in the system settings) and
 * recreates the activity on a change. Older versions keep it in prefs and wrap each context with
 * [wrap].
 */
object AppSettings {

    private const val PREFS = "prefs"
    private const val PREF_LANGUAGE = "app_language"
    private const val PREF_THEME = "theme_mode"
    private const val PREF_DYNAMIC = "dynamic_color"

    private val _themeMode = MutableStateFlow(ThemeMode.SYSTEM)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _dynamicColor = MutableStateFlow(true)
    val dynamicColor: StateFlow<Boolean> = _dynamicColor.asStateFlow()

    /** Dynamic colour needs the wallpaper colours of Android 12+. */
    val dynamicColorAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /** The per-app language setting of Android 13+ and its system screen. */
    val systemLanguageSettings: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /** Called from Application.onCreate. */
    fun init(context: Context) {
        val prefs = context.app.prefs
        _themeMode.value = ThemeMode.entries.firstOrNull { it.name == prefs.getString(PREF_THEME, null) } ?: ThemeMode.SYSTEM
        _dynamicColor.value = prefs.getBoolean(PREF_DYNAMIC, true)
    }

    fun setThemeMode(context: Context, mode: ThemeMode) {
        context.app.prefs.edit { putString(PREF_THEME, mode.name) }
        _themeMode.value = mode
    }

    fun setDynamicColor(context: Context, on: Boolean) {
        context.app.prefs.edit { putBoolean(PREF_DYNAMIC, on) }
        _dynamicColor.value = on
    }

    fun language(context: Context): AppLanguage =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
            if (locales.isEmpty) AppLanguage.SYSTEM else AppLanguage.of(locales[0].toLanguageTag())
        } else {
            AppLanguage.of(storedTag(context))
        }

    /** Switches the language and shows [activity] again in it. */
    fun setLanguage(activity: Activity, language: AppLanguage) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // The system stores it and recreates the activity
            activity.getSystemService(LocaleManager::class.java).applicationLocales =
                if (language == AppLanguage.SYSTEM) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(language.tag)
            return
        }
        activity.app.prefs.edit { putString(PREF_LANGUAGE, language.tag) }
        applyToApp(activity.app)
        activity.recreate()
    }

    /** Below Android 13: [base] with the chosen language, for attachBaseContext. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val locale = chosenLocale(base) ?: return base
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration).apply { setLocale(locale) }
        return base.createConfigurationContext(config)
    }

    /**
     * Below Android 13: puts the chosen language (or the phone's) into the application's own
     * resources, which strings outside composition come from. Also called after a configuration
     * change, which resets them to the phone's language.
     */
    @Suppress("DEPRECATION")
    fun applyToApp(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
        val res = context.app.resources
        val locale = chosenLocale(context) ?: Configuration(android.content.res.Resources.getSystem().configuration).locales[0]
        if (res.configuration.locales[0] == locale) return
        Locale.setDefault(locale)
        val config = Configuration(res.configuration).apply { setLocale(locale) }
        res.updateConfiguration(config, res.displayMetrics)
    }

    private fun storedTag(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PREF_LANGUAGE, null)

    private fun chosenLocale(context: Context): Locale? =
        storedTag(context)?.takeIf { it.isNotEmpty() }?.let(Locale::forLanguageTag)
}
