# Proposed Architecture — POCO Cinematic Lock Screen

**Status: PROPOSAL. Nothing below is built yet (Phase 3 gate).**
Every component is designed around [`LIMITATIONS.md`](LIMITATIONS.md):
the system Keyguard stays in charge; the app is a visual layer.

## 1. Principles

1. **System is the lock, we are the wallpaper.** No auth decision, no
   storage unlock, no credential handling in this app.
2. **Default-safe.** With every optional permission denied (no listener,
   no autostart, no battery exemption), the app still opens and shows a
   static cinematic preview. Degradation is a feature, not an error.
3. **On-device, no network.** No `INTERNET` permission. No accounts.
   This matches the KAIROS precedent in this repo (offline-first).
4. **Killable.** MIUI will kill the process. All state is in DataStore /
   files; every entry point cold-starts cleanly.
5. **API 31 only.** `minSdk 31`, `targetSdk 31`. Android 13/14 behaviour
   changes (runtime notification permission, FGS types, exact alarms) are
   explicitly deferred until re-audited.

## 2. Stack

| Layer | Choice | Rationale |
|---|---|---|
| Language | Kotlin | Only sane choice for API 31 + `androidx.biometric`. |
| UI (settings / preview) | Jetpack Compose + Material 3 | Fast to build polished settings; 8 GB RAM is ample. |
| UI (lock overlay hot path) | Plain `Activity` + `SurfaceView`/`Canvas` | Avoids Compose recomposition cost while locked; pauses when invisible. |
| State | Jetpack DataStore (Preferences) | Kill-safe, async, small. No Room needed for v1. |
| Background | `WorkManager` (non-urgent only) | No reliance on background services; respects Doze. |
| Biometrics | `androidx.biometric` (`BiometricPrompt`, `BiometricManager`) | Compatibility wrapper over platform API; never raw `FingerprintManager`. |
| Wallpaper | `WallpaperService` (track B) | Only legitimate animated-wallpaper mechanism. |
| DI | Manual construction in `Application` | No Hilt for a single-module spike; revisit if module count grows. |
| Tests | JUnit 4/5 (unit), Espresso (UI), manual device matrix | Emulator cannot prove Keyguard/MIUI behaviour. |

Package: `app.poco.lockscreen` (placeholder — confirm before first
release build; changing it later breaks updates).

## 3. Module layout (single Gradle module for v1)

```
android/app/src/main/java/app/poco/lockscreen/
├── LockscreenApplication.kt        # manual DI, ProcessLifecycleOwner hooks
├── ui/
│   ├── MainActivity.kt             # launcher: setup wizard + preview (Compose)
│   ├── setup/                     # permission & MIUI checklist screens
│   └── preview/                   # live preview of the cinematic theme
├── lock/
│   ├── LockOverlayActivity.kt      # showWhenLocked + turnScreenOn; visuals only
│   ├── LockVisualRenderer.kt       # SurfaceView/Canvas; visibility-gated
│   └── LockTheme.kt                # clock, gradients, ambient motion presets
├── auth/
│   ├── BiometricGate.kt            # canAuthenticate() + BiometricPrompt wrapper
│   └── UnlockHandoff.kt            # dismiss Keyguard → let SYSTEM verify
├── notify/
│   ├── LockscreenNotificationListener.kt  # OPT-IN only; redacted summaries
│   └── NotificationPrivacyPolicy.kt       # visibility mapping, never leak bodies
├── wallpaper/
│   └── CinematicWallpaperService.kt       # WallpaperService.Engine, pauses off-screen
├── system/
│   ├── KeyguardState.kt            # KeyguardManager.isKeyguardLocked / isDeviceSecure
│   ├── BootReceiver.kt             # BOOT_COMPLETED → schedule, never auto-launch UI
│   ├── BatteryAndAutostartGuide.kt # deep-links to Settings; detect exemption state
│   └── OverlayLaunchPolicy.kt      # decides whether auto-show is even attempted
├── data/
│   └── SettingsStore.kt            # DataStore: theme, motion, listener opt-in, haptics
└── diagnostics/
    └── HealthCheck.kt              # "why isn't it showing?" self-test screen
```

## 4. Runtime flows

### 4.1 First run (user opens the app)

`MainActivity` → setup wizard:
1. Confirm a device credential exists (`KeyguardManager.isDeviceSecure()`).
   If not, send user to system Settings — biometrics require it.
2. Check biometric capability (`canAuthenticate(BIOMETRIC_STRONG |
   DEVICE_CREDENTIAL)`); show honest state (available / not enrolled /
   no hardware / no credential).
3. **Optional** steps, each with a plain-language explanation and a
   "Skip" path: Notification access (opt-in), battery *No restrictions*,
   Autostart, Recents lock.
4. Choose a theme; preview on the unlocked screen.

### 4.2 Screen wakes while locked (best-effort)

`ACTION_SCREEN_ON` / `USER_PRESENT` receivers + `OverlayLaunchPolicy`
decide whether to start `LockOverlayActivity`. The activity declares
`showWhenLocked` + `turnScreenOn` and renders the cinematic theme
(clock, art, ambient motion, optional redacted notification *counts*).

Honest caveat: Android 12 background-start bans + MIUI killing mean
this may not fire. If it doesn't, the system Keyguard simply appears
as usual — the device is never less secure. The `HealthCheck` screen
tells the user which setting is blocking it.

### 4.3 Unlock handoff (the critical one)

1. User taps "Unlock" in the overlay.
2. `UnlockHandoff` finishes the overlay and dismisses the Keyguard
   (`FLAG_DISMISS_KEYGUARD` on the *next* activity, or `requestDismissKeyguard`
   where supported) so the **system** shows its own PIN / pattern /
   fingerprint prompt.
3. Only the system verifies the credential and unlocks CE storage.
4. On `USER_PRESENT` the overlay never resurrects itself.

Alternative (spike decision): if Phase 4 shows `BiometricPrompt` works
reliably while locked *and* the system still re-verifies afterwards,
an optional in-overlay fingerprint *hint* may be added. It must still
hand off to the system — a successful prompt alone never unlocks.

### 4.4 Notification display (opt-in only)

`NotificationListenerService` receives posted/removed notifications,
maps them through `NotificationPrivacyPolicy`:
- Respect system lock-screen visibility: if the user set *Don't show* or
  *Hide sensitive*, show **nothing** (not even counts).
- Store only redacted summaries (`"2 new messages"`, app icon, time) in
  memory / DataStore — never message bodies, senders, or OTPs.
- Never write notification content to logs; crash reports are local-only.
- Listener disabled by default; force-stop by MIUI leaves the app fully
  functional in "no notifications" mode.

### 4.5 Live wallpaper (track B)

`CinematicWallpaperService` renders the animated theme to the
`TYPE_WALLPAPER` surface, pausing in `onVisibilityChanged(false)`.
Applying it requires the user to confirm in the system preview
(`ACTION_CHANGE_LIVE_WALLPAPER`). Static fallback via
`WallpaperManager.setBitmap()` after `isSetWallpaperAllowed()` check.
Lock-screen visibility of the live wallpaper on MIUI 13 is **unverified**
— test before promising it.

## 5. Permissions (minimal set, each justified)

| Permission | Why | When requested |
|---|---|---|
| `RECEIVE_BOOT_COMPLETED` | Schedule WorkManager after reboot | Install |
| `WAKE_LOCK` | Brief, only while overlay visible | Install |
| `FOREGROUND_SERVICE` (+ `specialUse` subtype, justified) | Only while overlay is up | Install |
| `VIBRATE` | Haptic feedback on unlock tap | Install |
| `SET_WALLPAPER` | Static wallpaper fallback | Install |
| `POST_NOTIFICATIONS` | Not needed on API 31 target (install-time) — declared anyway for future target bump | — |
| `USE_BIOMETRIC` | `BiometricPrompt` | Runtime check only |
| `BIND_NOTIFICATION_LISTENER_SERVICE` | Opt-in listener | User toggles in Settings |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Deep-link to exemption screen | User-initiated |

Explicitly **not** requested: `INTERNET`, `SYSTEM_ALERT_WINDOW`,
`BIND_DEVICE_ADMIN`, `REQUEST_INSTALL_PACKAGES`, `ACCESS_*_STATE`
(location, etc.), `READ_*` contacts/SMS, `CAMERA`.

## 6. Performance & battery budget (POCO X3 Pro)

- Motion capped at 60 Hz on the overlay (120 Hz only for user-opted
  "fluid" preset, gated by a battery check).
- Rendering pauses when the surface is invisible; no wake locks while
  idle; no timers polling state — event-driven only.
- Targets: idle drain < 3 %/day attributable; overlay RSS < 150 MB;
  cold start of overlay < 800 ms. Measured on device, not emulator.

## 7. What is deferred

- Android 13/14 targeting, lock-task / kiosk mode, Device Owner,
  custom ROM work, any server component, any notification sync.
  All require separate security review and are out of scope.
