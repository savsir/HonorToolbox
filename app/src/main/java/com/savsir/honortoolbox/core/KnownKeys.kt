package com.savsir.honortoolbox.core

/**
 * Settings keys the app's own screens read and write. Each also has an entry in the bundled key
 * database (`assets/keys.json`), which gives it a title for the change journal and the scans.
 */
object KnownKeys {
    val PERFORMANCE_MODE = SettingRef(SettingsTable.SYSTEM, "SmartModeStatus")

    val GLASS_TRANSPARENCY = SettingRef(SettingsTable.SYSTEM, "transparency_value")
    /** Read only: 1 while the transparency effect is on. The system applies it through its own service. */
    val GLASS_MODE = SettingRef(SettingsTable.SYSTEM, "system_current_transparent_mode")

    val VOLTE = SettingRef(SettingsTable.GLOBAL, "volte_vt_enabled")
    val ASSISTED_GPS = SettingRef(SettingsTable.GLOBAL, "assisted_gps_enabled")
    /** Read only: the preferred network type is changed through the hidden phone info screen. */
    val PREFERRED_NETWORK_MODE = SettingRef(SettingsTable.GLOBAL, "preferred_network_mode")
}
