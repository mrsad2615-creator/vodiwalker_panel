# Build & Testing Strategy — POCO Cinematic Lock Screen

## 1. Current blocker (honest)

This sandbox has **no JDK and no Android SDK**:

```text
$ which java gradle sdkmanager adb   → (none found)
$ java -version                       → command not found
$ echo $ANDROID_HOME                  → unset
```

So **no APK can be built, linted, or tested here**, and the
`android/` skeleton cannot be verified until it runs on a machine with
JDK 17 + Android SDK (platform 31, build-tools 34). The Gradle wrapper
jar is likewise not generated yet — run `gradle wrapper` once on such a
machine and commit the result in Phase 4.

## 2. Local build (Phase 4, on a developer machine)

```bash
cd apps/poco-lockscreen/android
gradle wrapper            # once, if not committed yet
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
# install on a connected POCO X3 Pro:
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Requirements: JDK 17, Android SDK platform `android-31`, build-tools
`34.0.0`, `ANDROID_HOME` set (or `local.properties` with `sdk.dir=`).
Debug-only signing for the spike; **no release key in the repo**.

## 3. CI (proposed, NOT created in Phase 3)

To keep the Phase 3 gate clean and avoid touching `.github/` during
preparation, the following is *proposed* for Phase 4 as a **new** file
(existing 12 workflows untouched):

```yaml
# .github/workflows/poco-lockscreen.yml (proposed)
# on: push / pull_request, paths: apps/poco-lockscreen/**
# jobs: build (JDK 17, ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug)
#       + upload debug APK artifact. No secrets, no release signing.
```

Decision needed: keep CI debug-only until a reviewed release process
exists (recommended), or wire a store signing setup now (not
recommended — key management is a separate task).

## 4. Test strategy

### 4.1 Unit tests (emulator-independent)

- `NotificationPrivacyPolicy`: redaction mapping, system-visibility
  precedence, "don't show → nothing" cases.
- `OverlayLaunchPolicy`: decision table (screen-on, keyguard state,
  battery exemption, listener state) — pure logic, no Android calls.
- `SettingsStore` round-trips and defaults.
- `LockTheme` clock formatting / 12h-24h, locale handling.

### 4.2 Instrumentation tests (emulator, API 31)

- Launcher activity renders; setup wizard navigates; skip path works
  with zero permissions granted.
- Wallpaper preview intent fires; `isSetWallpaperAllowed()` handling.
- `BiometricGate` states with no hardware (emulator) degrade to
  "not available" — never crash.

### 4.3 Real-device matrix (the only proof that matters)

Physical **POCO X3 Pro, Android 12, MIUI 13, 8 GB RAM**. Emulator
results do **not** count for Keyguard, MIUI, or fingerprint behaviour.

| # | Scenario | Pass criterion |
|---|---|---|
| D1 | Fresh install, no optional settings | App opens; stock Keyguard unchanged; no crash |
| D2 | Screen wake while locked (autostart ON) | Overlay may appear; tap Unlock → **system** PIN/biometric prompt; wrong PIN rejected by system |
| D3 | Screen wake while locked (autostart OFF / killed) | Stock Keyguard appears; device never less locked |
| D4 | Fingerprint enrolled | `canAuthenticate(BIOMETRIC_STRONG)` true; prompt only for app-level gate; system still re-verifies on unlock |
| D5 | No fingerprint enrolled / no credential | Honest "not available" state; Settings deep link; no crash |
| D6 | Notification listener OFF (default) | Overlay shows zero notification content |
| D7 | Listener ON + lock-screen "Don't show" | Overlay shows nothing (system visibility wins) |
| D8 | Listener ON + "Hide sensitive" | Counts/icons only; no bodies, no senders |
| D9 | MIUI force-stop / *Clear all* | App recovers on next launch; listener re-enable hint shown |
| D10 | Live wallpaper set via system preview | Renders on home; lock-screen presence recorded as fact (may be absent) |
| D11 | 120 Hz fluid preset, 15 min idle | Drain within budget; no ANR; render pauses when invisible |
| D12 | Kill overlay mid-animation, rotate, low-memory | No state corruption; stock Keyguard intact throughout |

**Phase 4 gate:** D1–D9 must pass before any unlock-adjacent feature
work. D10–D12 gate the wallpaper / motion polish.

## 5. Manual MIUI checklist (to be shipped as in-app guidance)

1. `Settings → Apps → Permissions → Background autostart` → allow.
2. App info → **Battery saver → No restrictions**.
3. App info → **Pause app activity if unused** → off.
4. Recents → long-press app card → lock.
5. (Optional) Notification access → enable only if the user opts in.

The app detects where it can (battery exemption via
`PowerManager.isIgnoringBatteryOptimizations`) and deep-links to
Settings for the rest. It never claims these are set when they are not.

## 6. What "done" means for Phase 4

1. Skeleton builds green (`assembleDebug`, `testDebugUnitTest`,
   `lintDebug`) on a JDK 17 + SDK machine.
2. Device matrix D1–D9 passes on a physical POCO X3 Pro.
3. Findings written back into `docs/FEASIBILITY_REPORT.md` (this file
   is the gate record; update it, don't silently expand scope).
4. Only then: feature implementation, behind the architecture in
   `ARCHITECTURE.md`, still with the system Keyguard as the only lock.
