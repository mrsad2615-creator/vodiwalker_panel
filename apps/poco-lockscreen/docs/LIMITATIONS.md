# Limitations — POCO Cinematic Lock Screen

> Read this before promising anything. These are platform facts, not
> engineering gaps. Any design that "solves" one of them by hiding it is
> a security bug.

## 1. The system Keyguard cannot be replaced

The lock screen is the **Keyguard**, implemented by SystemUI
(`com.android.systemui`). Its window lives on a high layer that third-party
apps cannot enter: drawing there requires the signature-level permission
`INTERNAL_SYSTEM_WINDOW`, and changing Keyguard state through
`IKeyguardService` requires `CONTROL_KEYGUARD`. A normal APK holds neither,
and cannot obtain them.

Consequence: **no normal Android application can replace, disable, or
bypass the secure lock.** Replacing it for real means building a custom
ROM. This project therefore keeps the system lock fully intact and only
adds a visual layer *above* it.

## 2. Drawing above ≠ unlocking

An activity with `FLAG_SHOW_WHEN_LOCKED` (+ `FLAG_TURN_SCREEN_ON`, or
`setShowWhenLocked(true)` / `setTurnScreenOn(true)` on API 31) can be
rendered above the Keyguard. It still does **not** authenticate anything:

- Only the system verifies PIN / pattern / password (Gatekeeper + Weaver,
  `LockSettingsService`). Its interesting binder methods are guarded by
  signature permissions (`ACCESS_KEYGUARD_SECURE_STORAGE`, `MANAGE_BIOMETRIC`)
  that unprivileged apps do not have.
- Only the system unlocks **credential-encrypted (CE) storage**. An app
  overlay that "unlocks" itself leaves the device still locked.
- `KeyguardManager.disableKeyguard()` / `requestDismissKeyguard()` are
  narrow, deprecated-era affordances; they do not grant a replacement
  lock, and `disableKeyguard()` on an insecure (swipe-only) device is not
  a security boundary. **This project does not use them to bypass auth.**

The honest unlock flow is: overlay shows visuals → user taps "Unlock" →
system Keyguard is shown and verifies the credential → system unlocks.
The overlay must never claim the user is authenticated before the system
says so.

## 3. Overlay windows cannot cover the Keyguard

`WindowManager` overlay windows (`TYPE_APPLICATION_OVERLAY`,
`SYSTEM_ALERT_WINDOW`) render **below** the Keyguard layer. Only
*activities* with `showWhenLocked` can appear above it. Designs based on
a floating `Service` + overlay window (common in app-lock tutorials) will
simply not appear over a secure lock screen. This project uses an
activity, not an overlay service.

## 4. Android 12 background-start bans

Apps targeting API 31+:

- cannot start **activities** from the background except for narrow
  exemptions (user interaction, FCM high-priority, exact alarm, home-app,
  device owner, …), and
- cannot start **foreground services** from the background except for a
  similar exemption list; violations throw
  `ForegroundServiceStartNotAllowedException`.

So the overlay **cannot reliably launch itself** the moment the screen
wakes. It must tolerate being absent, and any "auto-show" behaviour is
best-effort, not guaranteed. A foreground service may only be started
from a visible activity or an exemption.

## 5. MIUI / POCO background killing (non-negotiable)

MIUI layers its own controls on top of Android: **Autostart**
(`Settings → Apps → Permissions → Background autostart`), per-app
**Battery saver** (must be *No restrictions*), **Pause app activity if
unused**, the Security-app cleaner / *Clear all*, and Recents locking.
These **cannot be set programmatically** — the app can only deep-link to
Settings and guide the user. A force-stop also disables a
`NotificationListenerService` until the user re-enables it in Settings.

Design consequence: assume the process dies. Persist state in DataStore,
restart cleanly on `BOOT_COMPLETED` / next manual launch, and never make
correctness depend on a long-lived background service.

## 6. Biometrics: real, but bounded

- Use `androidx.biometric` + `BiometricManager.canAuthenticate()` with
  `BIOMETRIC_STRONG | DEVICE_CREDENTIAL`. The OEM decides Class 2 vs
  Class 3 — the POCO X3 Pro side fingerprint is *expected* to be Class 3
  but **must be verified on the device**; never assume.
- Biometrics require an enrolled device credential first.
- A successful `BiometricPrompt` authenticates **the app**, not the
  device. It does not unlock CE storage or dismiss the Keyguard.
- `CryptoObject`-bound keys (Keystore, `setUserAuthenticationRequired`)
  are the only way to bind a prompt to a cryptographic operation; a
  prompt shown in front of unencrypted data is a speed bump, not a lock.
- Whether `BiometricPrompt` can be shown *while the Keyguard is locked*
  on MIUI 13, and what it falls back to, is a **Phase 4 spike question**,
  not an assumption.

## 7. Notification privacy is system-governed

- Each notification has a visibility: **public** (fully shown), **private**
  (app name/icon + redacted summary), **secret** (hidden). The user can
  override globally (*Don't show / Hide sensitive / Show all*) and per
  channel. An app **cannot force-show** sensitive content above the
  user's lock-screen setting.
- `NotificationListenerService` sees **every** notification on the
  device (titles, bodies, senders). Granting it is a deliberate user
  action in Settings. It is a privacy-critical capability: opt-in only,
  on-device only, no logging of content, no sync. Force-stopped by MIUI
  → silently stops until re-enabled.
- Without the listener, the overlay shows only its own notifications and
  static content. **v1 must work fully in that mode.**

## 8. Wallpaper & animation limits

- Static wallpaper: `WallpaperManager.setBitmap()` / `setStream()` works
  (check `isSetWallpaperAllowed()` first). It is instant, but only
  changes the *current* wallpaper.
- Live wallpaper: a `WallpaperService` (`TYPE_WALLPAPER` surface).
  **Cannot be applied silently** — the user must confirm in the system
  preview (`ACTION_CHANGE_LIVE_WALLPAPER`). Whether the live wallpaper
  also appears on the *lock* screen on MIUI 13 is OEM-dependent and
  unproven.
- Lock-screen wallpaper on MIUI is also tied to Themes/wallpaper picker
  settings; do not promise lock-screen video until tested.
- Animations run on the 120 Hz panel but must pause when invisible
  (`onVisibilityChanged`), cap refresh, and respect battery: no always-on
  display, no wake locks held while idle. A live wallpaper is *never*
  a substitute for the Keyguard.

## 9. What this project will never do

- No root, no custom ROM, no `CONTROL_KEYGUARD`, no Device Admin
  password tricks, no credential storage of its own, no
  `disableKeyguard()` bypass, no overlay-over-lock windows, no silent
  wallpaper switching, no notification-content exfiltration, no claim
  that the overlay "unlocks" the phone.
