# DYNOVA 6.0.1 — verification

- Package `com.dynova.island`, version code 601, Android 10+ (API 29), target API 35.
- Release APK SHA-256: `bf37ff4ef179d680f447bc8aa54a051d4ba230141886cd430e5fdb0b8a7f2d0d`.
- Signing certificate SHA-256: `567af904dd1bec47cd02a9c76fa6c47f20250bed868dfa44ab03c4f23b689e23` (same as v6.0.0); APK v1/v2/v3 signatures and zip alignment verified.
- `testDebugUnitTest lintDebug :app:lintVitalRelease :app:assembleRelease` succeeded with JDK 17. 38 unit/Robolectric tests passed, including four 6.0.1 tests for geometry, notification routing/priority and album accent bounds. Lint may still report warnings.
- Notification routing policy tests do not simulate every Android notification source or OEM. Media/call notifications have dedicated routes. Notification-listener access and an active overlay are required. The "all apps" action clears exclusions/mute rules and disables Focus; lock-screen privacy continues to apply.
- No physical-device tests have been performed, so actual collapse smoothness, app-specific notification delivery and color appearance need verification on target phones. No frame-rate claim is made.
