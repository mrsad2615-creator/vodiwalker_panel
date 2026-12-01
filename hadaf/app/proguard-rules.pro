# HADAF — R8 configuration.

# Keep the Kotlin serialized backup DTOs. The encrypted backup file uses kotlinx.serialization,
# which resolves serializers reflectively for polymorphic fields.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class ir.hadaf.data.backup.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class ir.hadaf.data.backup.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room generates implementations that R8 must see.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-dontwarn androidx.room.paging.**

# The scientific registry is loaded from assets by class name in unit tests only.
-keep class ir.hadaf.science.** { *; }

# Compose is handled by the Compose compiler; no rules are necessary.
