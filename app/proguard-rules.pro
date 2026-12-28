# Shizuku and HiddenApiBypass ship their own consumer rules.

# Shizuku.newProcess is private since API 13; ShizukuShell calls it by reflection
-keepclassmembers class rikka.shizuku.Shizuku {
    private static rikka.shizuku.ShizukuRemoteProcess newProcess(java.lang.String[], java.lang.String[], java.lang.String);
}

# The overlay helper is started by class name with app_process (OverlayBinder)
-keep class com.savsir.honortoolbox.features.theme.OverlayMain {
    public static void main(java.lang.String[]);
}

# The theme switch helper is started by class name with app_process (ThemeSchedule)
-keep class com.savsir.honortoolbox.features.theme.schedule.ThemeSwitchMain {
    public static void main(java.lang.String[]);
}

# The dark mode helper is started by class name with app_process (DarkModeWatchService)
-keep class com.savsir.honortoolbox.features.theme.schedule.DarkModeWatchMain {
    public static void main(java.lang.String[]);
}

# The volume key helper is started by class name with app_process (VolumeSkipService)
-keep class com.savsir.honortoolbox.features.media.VolumeKeyMain {
    public static void main(java.lang.String[]);
}

# The island light helper is started by class name with app_process (IslandLightService)
-keep class com.savsir.honortoolbox.features.island.IslandLightMain {
    public static void main(java.lang.String[]);
}

# The notification light helper is started by class name with app_process (NotificationLightService)
-keep class com.savsir.honortoolbox.features.notiflight.NotificationLightMain {
    public static void main(java.lang.String[]);
}

# The carrier config helper is started by class name with app_process, as root (HdIcon)
-keep class com.savsir.honortoolbox.features.china.CarrierOverrideMain {
    public static void main(java.lang.String[]);
}

# Shizuku starts the shell user service by class name in its own process (Shell)
-keep class com.savsir.honortoolbox.core.ShellService {
    public <init>();
}
