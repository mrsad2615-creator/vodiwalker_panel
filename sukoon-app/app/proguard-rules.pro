# SUKOON ProGuard rules.
# Minification is intentionally disabled in this release (see DELIVERY notes):
# interaction reliability is prioritized over APK size. These rules are kept so
# a future minified build has a safe baseline.
-keepattributes *Annotation*, InnerClasses, Signature, SourceFile, LineNumberTable
-keep class com.sukoon.dhikr.data.db.** { *; }
-keep class com.sukoon.dhikr.domain.model.** { *; }
