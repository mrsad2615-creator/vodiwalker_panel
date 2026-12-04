# R8 rules for the release build.
#
# Every entry here has a reason, and the reason is about this codebase rather than a
# template. The app has no reflective framework: the dependency container is hand-written,
# there is no Room, no Hilt, no kotlinx.serialization and no JSON parser. Media3, DataStore
# and Compose each ship their own consumer rules, which R8 applies automatically.

# Compose has one real requirement: the runtime finds composables by generating methods
# whose names carry parameter information. Without this, a debug build works and a release
# build throws at the first recomposition of a lambda that captured state.
-keepclassmembers class ** {
    @androidx.compose.runtime.Composable <methods>;
}

# Enums are read by name in the persisted settings (`RepeatMode.name`, `HgThemeMode.name`).
# R8 does not rename enum constant names in practice, but `values()`/`valueOf()` are
# reflective and are the one place a minified build can differ from a debug build. Keeping
# the members is cheap and removes the question.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# `MediaItem` and the other core value types are put into a Bundle-backed saved state and
# read back after process death. R8 must not strip their no-argument constructors.
-keepclassmembers class dev.hgallery.core.** {
    <init>();
}

# Keep the line numbers, so a stack trace from a published APK maps back to source with the
# mapping file the release job already uploads.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Silence the annotations Compose and Kotlin reference but do not ship.
-dontwarn org.jetbrains.annotations.**
