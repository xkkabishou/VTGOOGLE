-keep class io.github.vtgoogle.xposed.VtGoogleEntry { *; }
-keep class * implements de.robv.android.xposed.IXposedHookLoadPackage { *; }
-keep class io.github.vtgoogle.xposed.ModuleStatus { *; }
-keepclassmembers class io.github.vtgoogle.xposed.ModuleStatus {
    public static *;
}
-dontwarn de.robv.android.xposed.**
