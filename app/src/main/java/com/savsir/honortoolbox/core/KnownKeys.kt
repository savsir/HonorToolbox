package com.savsir.honortoolbox.core

/**
 * Settings keys the app's own screens read and write. Each also has an entry in the bundled key
 * database (`assets/keys.json`), which gives it a title for the change journal and the scans.
 */
object KnownKeys {
    val PERFORMANCE_MODE = SettingRef(SettingsTable.SYSTEM, "SmartModeStatus")

    val PEAK_REFRESH_RATE = SettingRef(SettingsTable.SYSTEM, "peak_refresh_rate")
    val MIN_REFRESH_RATE = SettingRef(SettingsTable.SYSTEM, "min_refresh_rate")
    /** Honor/Huawei key that mirrors the choice in Display settings, on builds that have it. */
    val HONOR_REFRESH_RATE = SettingRef(SettingsTable.SYSTEM, "user_refresh_rate")

    val VOLTE = SettingRef(SettingsTable.GLOBAL, "volte_vt_enabled")
    val ASSISTED_GPS = SettingRef(SettingsTable.GLOBAL, "assisted_gps_enabled")
    /** Read only: the preferred network type is changed through the hidden phone info screen. */
    val PREFERRED_NETWORK_MODE = SettingRef(SettingsTable.GLOBAL, "preferred_network_mode")

    /** Honor's call recorder; its table differs between builds, so screens locate it first. */
    const val CALL_RECORDING = "enable_record_auto_key"
}
