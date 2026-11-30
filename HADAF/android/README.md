# HADAF Android — development build

This is an incomplete development build, not a production release. It provides one basic task in each of four labs, local history, English/Persian selection, and light/dark palettes. It has no network permission. Backgrounding cancels the current task; only completed sessions are saved. Timing uses elapsed realtime, not wall clock, and is not laboratory-grade. No claim is made that task performance transfers to everyday activities.

Requirements: JDK 17, Android SDK with platform 35 and build tools, Gradle 8.9, and access to Google Maven, Maven Central and the Gradle plugin portal. From this directory run `gradle testDebugUnitTest assembleDebug`. The debug APK is under `app/build/outputs/apk/debug/`. Debug builds are not release builds.

The typing result uses entered Unicode code points / 5 / elapsed minutes. It includes mistakes, and elapsed time starts when the prompt is shown. Edit distance is calculated after NFC normalization and mapping Arabic yeh/kaf to their Persian forms; ZWNJ is preserved. This is not corrected-error tracking or a language-independent typing measure. The reading result has one question and is not a validated comprehension test. The visual task identifies the symbol in accessibility labels, which may make it unsuitable for comparable screen-reader measurement.

Not implemented: most requested exercises, raw trial events, assessment, adaptation, a scientific registry, secure backup/restore, database migrations, full accessibility and RTL validation, a full design system, bundled fonts, 3D/audio, and release signing. No Android device or emulator verification has been performed. Do not distribute as a finished product.
