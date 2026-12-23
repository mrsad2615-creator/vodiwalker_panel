# Security & Privacy — POCO Cinematic Lock Screen

## Threat model (honest version)

The adversary is someone with **physical access to a locked POCO X3 Pro**.
The defence is the **system Keyguard + Gatekeeper + CE storage
encryption** — owned by Android/MIUI, not by this app.

This app must therefore guarantee:

1. **Never weaker than stock.** Every flow ends at the system credential
   check. The overlay never stores, compares, or bypasses a credential.
2. **Never a side channel.** The overlay must not reveal whether a PIN
   guess was right, must not cache previous unlock state, and must not
   accept any input as an unlock signal.
3. **No credential material.** No PIN, pattern, password, fingerprint
   template, or biometric data is ever read, stored, or transmitted.
   `BiometricPrompt` returns only success/failure/error — that is all
   this app ever sees.
4. **Fail closed.** If the overlay crashes, is killed, or cannot start,
   the stock Keyguard appears. There is no state in which the device is
   *less* locked because this app exists.

## Non-goals (explicitly out of scope)

- Replacing, disabling, or weakening the system lock screen.
- Device Owner / lock-task / kiosk mode (requires provisioning; separate
  review).
- App-locking other apps (would need Usage Access + background services
  that MIUI reliably kills — and is a different product).
- Any network, account, telemetry, or crash-report exfiltration.
  **No `INTERNET` permission.** Diagnostics stay on-device.

## Notification privacy

`NotificationListenerService` is the highest-risk capability in this
project: the system hands it **every** notification on the device —
message bodies, senders, banking alerts, one-time codes.

Rules, enforced by `NotificationPrivacyPolicy` (see ARCHITECTURE §4.4):

- **Opt-in only, default OFF.** The app fully works without it.
- **Redacted summaries only:** app icon, coarse count (`"2 new
  messages"`), timestamp. Never bodies, senders, subjects, or codes.
- **System visibility wins.** *Don't show* / *Hide sensitive* from the
  user → show nothing, not even counts.
- **No persistence of content**, no logging of extras, no sync of any
  kind. State is cleared on listener disconnect.
- **Honest UI:** the setup screen states plainly that enabling this lets
  the app *see* all notifications, and what it does with them.

If the user does not opt in, the overlay shows zero notification
content. That is the default and the recommended configuration.

## Biometrics

- `BiometricManager.canAuthenticate(BIOMETRIC_STRONG | DEVICE_CREDENTIAL)`
  before showing any prompt; handle *no hardware / not enrolled /
  no credential / lockout* as first-class states with system-Settings
  deep links.
- `CryptoObject`-bound keys only if the app ever stores a secret of its
  own (v1 stores none — settings are non-sensitive). A bare prompt in
  front of unencrypted data is not treated as security.
- Never attempt to read fingerprint data, never use `FingerprintManager`,
  never assume the POCO side sensor is Class 3 without
  `canAuthenticate()` confirmation on the device.

## Permissions & attack surface

- No `SYSTEM_ALERT_WINDOW` (overlay windows cannot cover the Keyguard
  anyway — see LIMITATIONS §3; an activity is used instead).
- No `BIND_DEVICE_ADMIN`, no `CONTROL_KEYGUARD` (signature permissions,
  unobtainable by design), no root APIs.
- All exported components are explicitly `android:exported` (required on
  API 31+); services/receivers are non-exported unless the system must
  bind them (`BIND_NOTIFICATION_LISTENER_SERVICE`,
  `BIND_WALLPAPER`).
- Backup disabled (`android:allowBackup="false"`) so settings never leak
  via cloud backup. No deep links that accept untrusted intent extras
  into the unlock flow.

## MIUI-specific risks

- **Force-stop disables the listener** until re-enabled in Settings.
  Detect `onListenerDisconnected()` and surface a re-enable hint; never
  attempt to rebind silently.
- **Battery cleaner / *Clear all*** can kill the overlay mid-render.
  State is kill-safe; no wake lock outlives the activity.
- **Autostart off** means no `BOOT_COMPLETED` handling until the user
  opens the app once. Documented in setup; not worked around.

## Release hygiene

- Debug builds only for the Phase 4 spike. Release signing key generated
  locally, stored **outside** this repository (never committed, unlike
  the KAIROS debug keystore precedent in `kairos-app/`).
- No Play Store signing secrets in CI in Phase 4; unsigned/debug APK
  artifacts only, until a reviewed release process exists.
- Dependencies pinned; `dependency-review` / CodeQL workflows already in
  this repo are not modified — a new, dedicated workflow for this
  project is proposed in BUILD_AND_TESTING (Phase 4).
