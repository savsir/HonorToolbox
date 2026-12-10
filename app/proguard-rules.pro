# Shizuku and HiddenApiBypass ship their own consumer rules.

# Shizuku.newProcess is private since API 13; ShizukuShell calls it by reflection
-keepclassmembers class rikka.shizuku.Shizuku {
    private static rikka.shizuku.ShizukuRemoteProcess newProcess(java.lang.String[], java.lang.String[], java.lang.String);
}

# The overlay helper is started by class name with app_process (OverlayBinder)
-keep class com.savsir.honortoolbox.features.theme.OverlayMain {
    public static void main(java.lang.String[]);
}
