-keep class io.github.xkkabishou.vtgoogle.xposed.VtGoogleEntry { *; }
-keep class * implements de.robv.android.xposed.IXposedHookLoadPackage { *; }
-keep class io.github.xkkabishou.vtgoogle.xposed.ModuleStatus { *; }
-keepclassmembers class io.github.xkkabishou.vtgoogle.xposed.ModuleStatus {
    public static *;
}
-keep class io.github.xkkabishou.vtgoogle.walletpass.TripNotificationListenerService { *; }
-keep class io.github.xkkabishou.vtgoogle.walletpass.PassImportActivity { *; }
-keep class io.github.xkkabishou.vtgoogle.ui.GmsPowerReapplyReceiver { *; }
-dontwarn de.robv.android.xposed.**
