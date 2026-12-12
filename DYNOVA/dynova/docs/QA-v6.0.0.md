# DYNOVA 6.0.0 — release verification

- Package `com.dynova.island`, version code 600, Android 10+ (API 29), target API 35.
- Release APK SHA-256: `1461418e43262105d60da5e8a6c8e728e4ce7043273114224aad4e538c00491d`.
- Signing certificate SHA-256: `567af904dd1bec47cd02a9c76fa6c47f20250bed868dfa44ab03c4f23b689e23` (same certificate as the v5 release). `apksigner verify --min-sdk-version 23` verifies v1, v2 and v3; `zipalign -c 4` succeeds.
- `testDebugUnitTest lintDebug :app:lintVitalRelease :app:assembleRelease` completed successfully using JDK 17. The `:testing` suite ran 34 tests with no failures, including 4 new v6 priority tests and existing Robolectric native-Skia/Compose tests.
- Rendered compact music, expanded music, and Persian notification screenshots were visually inspected in the Robolectric harness. This does not substitute for physical-device testing, nor does it certify frame rate or system-specific behavior.
- Production Kotlin sources have no `!!` assertions or `Color(0x...)` literals outside `DynovaTokens.kt`. The merged release APK declares neither INTERNET nor ACCESS_NETWORK_STATE nor RECORD_AUDIO.
- Lint reports may still contain warnings. Native libraries `libandroidx.graphics.path.so` and `libdatastore_shared_counter.so` were packaged unstripped by the Android build tools.
- No hardware/emulator runtime test was performed; MediaSession custom actions, output picker, overlay placement, notification replies, and OEM-specific behavior should be checked on target devices.
