# DYNOVA ProGuard / R8 Rules
-keep class com.dynova.notifications.DynovaNotificationListenerService { *; }
-keep class com.dynova.overlay.DynovaAccessibilityOverlayService { *; }
-keep class com.dynova.overlay.DynovaOverlayService { *; }
-keep class com.dynova.overlay.TestScenario { *; }
-keep class com.dynova.island.BootCompletedReceiver { *; }
-keep class com.dynova.island.MainActivity { *; }
-keep class com.dynova.island.DynovaApplication { *; }
-keep class com.dynova.domain.model.** { *; }
-keepclassmembers enum com.dynova.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    ** name();
}

# Keep DataStore & Coroutines intact
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}
-dontwarn kotlinx.coroutines.debug.**
