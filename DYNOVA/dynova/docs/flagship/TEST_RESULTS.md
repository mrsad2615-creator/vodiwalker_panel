# Test results
## Baseline 6.3.6
`bash gradlew testDebugUnitTest lintDebug :app:lintVitalRelease :app:assembleRelease --no-daemon --max-workers=1`: successful; 121 tests, 0 failures/errors/skips; log `/home/user/v636-validation2.log`. This result predates the first hardening changes and must not be attributed to them. APK was signed and zipaligned previously; no physical ADB device was attached.

## First hardening cycle
Focused history tests and any current full-suite run: see appended execution results below. Tests do not prove hardware behavior, backup/restore or actual device performance. No instrumentation or screenshot testing reported.

- Focused `bash gradlew :testing:testDebugUnitTest --tests '*NotificationHistoryIntegrityTests*' --no-daemon --max-workers=1`: **5 tests passed**, 0 failures/errors/skips. `/home/user/flagship-history-tests.log`; Robolectric API 32. These focused tests ran before the follow-up notification error-handling change; the full run must validate that change.
- Tests cover mutation before initial loader, delete before loader, malformed JSON preservation, explicit clear and stale incomplete AtomicFile replacement. They do not simulate real process crashes, disk-full, power loss or actual Android backup.

## 6.3.7-alpha.1 full validation
`bash gradlew testDebugUnitTest lintDebug :app:lintVitalRelease :app:assembleRelease --no-daemon --max-workers=1` completed successfully: 126 tests, 0 failures/errors/skips across 27 XML suites. `/home/user/flagship-validation.log` (12m 40s). Release APK: 637; zipalign and apksigner verified, including API 29–32. No ADB device attached. This does not establish end-to-end, hardware, backup/restore, full accessibility or performance.

## 6.3.8-alpha.1 JVM/CI-style validation
Command: `bash gradlew testDebugUnitTest lintDebug :app:lintVitalRelease :app:assembleRelease --no-daemon --max-workers=1`; completed successfully, full log `/home/user/dynova-v638-validation.log`. 29 XML suites, 137 tests, 0 failures, 0 errors, 0 skipped (includes 8 `TimerPersistenceTests`, 2 additional history tests, 1 switch semantics test). This covers JVM/Robolectric only; no device attached. No claim of field/OEM, performance, real accessibility, force-stop or reboot verification. Release APK signed with the same certificate digest as prior 6.3.7; zipalign and apksigner verify passed. Checkpoint recovery does not create scheduled alarms. UI error/confirmation flow has no dedicated UI test in this iteration.

## 6.3.9-alpha.1 validation
`bash gradlew testDebugUnitTest lintDebug :app:lintVitalRelease :app:assembleRelease --no-daemon --max-workers=1` succeeded; 32 XML suites, 143 tests, zero failures/errors/skips. Added profile DataStore lifecycle tests, interval boundary tests, profile navigation UI test and slider semantics test. Test execution uses JVM/Robolectric; scheduled-focus behavior during device sleep/time-zone changes and real app lifecycle are not validated. No physical device was connected. Full log: `/home/user/dynova-v639-validation.log`.

## 6.4.0-alpha.1 validation
`bash gradlew testDebugUnitTest lintDebug :app:lintVitalRelease :app:assembleRelease --no-daemon --max-workers=1` succeeded; 35 suites, 156 tests, no failures, errors or skips. An earlier full run found an offscreen LazyColumn UI test issue and a prior run found a missing transitive API dependency; both were fixed and the full suite rerun. Log: `/home/user/dynova-v640-validation3.log`. These are JVM/Robolectric tests and static lint, not physical-device, boot, OEM, production UX, accessibility or performance certification.
