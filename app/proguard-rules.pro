# Keep Kotlinx Serialization backup & telemetry models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class com.hadaf.** {
    companion object;
}
-keepclasseswithmembers class com.hadaf.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Room database & entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**
