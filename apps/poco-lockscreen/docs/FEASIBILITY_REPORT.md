# Phase 3 Report — POCO Cinematic Lock Screen

**Date:** 2026-12-23 · **Target:** POCO X3 Pro, Android 12 (API 31), MIUI 13,
8 GB RAM · **Gate:** no features implemented; approval required before Phase 4.

## 1. Branch creation status — honest deviation

The task asked for a new branch `feature/poco-lockscreen` from `main`.
**That branch was not created.** This Arena session is pinned to branch
`arena/ba805c89-vodiwalker-panel`; creating or switching to another branch
would detach the work from the session, so the instruction that takes
precedence here is: work only on the pinned branch.

What was verified instead:

| Check | Result |
|---|---|
| Pinned branch | `arena/ba805c89-vodiwalker-panel` |
| Pinned branch HEAD | `1fd57675deb345914d860591ed690bdd12bdf448` |
| Local `main` | identical commit `1fd57675deb345914d860591ed690bdd12bdf448` |
| `origin/main` | identical commit |
| Baseline message | `docs: archive old KAIROS version docs and reports` (2026-12-22) |
| Working tree before creation | clean |

**Consequence:** all Phase 1 work lives as new files under
`apps/poco-lockscreen/` on the pinned branch. Nothing was pushed to `main`
and nothing was merged. To promote, after Phase 3 approval, run locally:

```bash
git fetch origin
git checkout -b feature/poco-lockscreen origin/main
git cherry-pick <this-phase-1-commit>   # or merge the pinned branch into it
```

If the user prefers, they can rename/branch from this session branch in the
Arena UI instead. Either way, `main` stays untouched until a reviewed PR.

## 2. Repository baseline

- 587 tracked files (Vodiwalker VPN panel: `main.py`, `pages.py`,
  `telegram_bot.py`, relays; KAIROS Capacitor app under `kairos-app/`).
- 12 GitHub Actions workflows under `.github/workflows/` — **none touched.**
- `apps/` did not exist before this phase; the new project is the only
  addition.

## 3. Existing-project preservation verification

- `git status` was clean before any file was written.
- Only `write_file` calls creating **new** paths under `apps/poco-lockscreen/`
  were used. No existing file was edited, deleted, renamed, or overwritten.
- Re-verify after this phase with:

```bash
git status --short            # must show only ?? apps/poco-lockscreen/
git diff --stat               # must be empty
git ls-files | wc -l          # 587 before, 587 + new files after
```

## 4. Proposed architecture

Full detail in [`ARCHITECTURE.md`](ARCHITECTURE.md). Summary:

- **Native Kotlin, minSdk 31 / targetSdk 31** (Android 12 only — do not
  target 33/34 until the behaviour changes are re-audited).
- **System Keyguard stays in charge.** The app is an overlay *activity*
  (`FLAG_SHOW_WHEN_LOCKED` / `FLAG_TURN_SCREEN_ON`, `setShowWhenLocked` +
  `setTurnScreenOn` on API 31) that renders cinematic visuals **over** the
  Keyguard and hands authentication back to the system. It never calls
  `KeyguardManager.disableKeyguard()`, never holds `CONTROL_KEYGUARD`,
  `SYSTEM_ALERT_WINDOW`-over-lock, Device Admin, or root.
- **Two tracks:** (A) locked-overlay activity (clock, art, ambient motion,
  optional shortcut hints — visual only); (B) a legitimate
  `WallpaperService` live wallpaper, set only via the system preview
  (`ACTION_CHANGE_LIVE_WALLPAPER` — user must confirm; no silent switching).
- **Biometrics only via `androidx.biometric` `BiometricPrompt`**, gated by
  `BiometricManager.canAuthenticate(BIOMETRIC_STRONG | DEVICE_CREDENTIAL)`,
  and only for *app-level* decisions — a successful prompt does **not**
  unlock the device or credential-encrypted storage. The spike must prove
  what happens when the prompt is shown while the Keyguard is locked.
- **Notifications: opt-in `NotificationListenerService`, default OFF,**
  on-device only, redacted to `VISIBILITY_PRIVATE` summaries, never synced,
  never shown when the system says "don't show" / "hide sensitive".
  Default experience works with **zero** notification access.
- **MIUI survival:** no assumption of background persistence. Explicit
  user setup checklist (Autostart, Battery saver → *No restrictions*,
  lock in Recents, *Pause app activity if unused* off), plus graceful
  degradation — the overlay appears on next manual launch if killed.
- **Performance:** 120 Hz capped, animation paused when not visible,
  `SurfaceView`/`Canvas`, no network, no polling, WorkManager only for
  non-urgent work. Budget target: < 3 % battery/day idle, < 150 MB RSS.

## 5. Technical limitations (hard stops, no workarounds claimed)

See [`LIMITATIONS.md`](LIMITATIONS.md). The decisive ones:

1. A normal app **cannot replace, disable, or bypass** the system Keyguard.
   Its window lives in a layer only system-signed apps can enter
   (`INTERNAL_SYSTEM_WINDOW` / `CONTROL_KEYGUARD` are signature permissions).
2. `FLAG_SHOW_WHEN_LOCKED` draws *above* the Keyguard but does **not**
   authenticate anything. Only the system verifies the credential and
   unlocks CE storage (Gatekeeper/Weaver, `LockSettingsService`).
3. `TYPE_APPLICATION_OVERLAY` windows **cannot** be drawn over the Keyguard;
   only activities with `showWhenLocked` can. Overlay-service designs fail.
4. Android 12 bans background activity starts and background foreground-
   service starts (except narrow exemptions) — the overlay cannot reliably
   pop itself up when the screen wakes. MIUI's Autostart / battery killer
   makes this worse and cannot be disabled programmatically.
5. Live wallpapers cannot be applied silently and may not appear on the
   lock screen on MIUI — device test required.
6. Notification content on the lock screen is governed by the *system*
   visibility setting (`public` / `private` / `secret`) and per-app
   channels; an app cannot force-show sensitive content.

## 6. Build and testing strategy

See [`BUILD_AND_TESTING.md`](BUILD_AND_TESTING.md).

- **Blocker (honest):** this sandbox has no JDK and no Android SDK
  (`java` not found, `ANDROID_HOME` unset), so no APK can be built or
  tested here. A new CI workflow is *proposed* but not created in Phase 3,
  to keep the gate clean; it lands with Phase 4.
- **Required:** physical POCO X3 Pro, Android 12 / MIUI 13. Emulator
  (API 31) only for layout/unit tests — it cannot prove Keyguard, MIUI,
  or side-fingerprint behaviour.
- **Acceptance gate for Phase 4:** Keyguard intact after every flow;
  no auth bypass; overlay degrades safely when killed by MIUI; notification
  privacy respected with the listener off *and* on.

## 7. Blockers / decisions needed from the user

1. **Branch promotion:** keep work on the pinned Arena branch, or rename/
   branch to `feature/poco-lockscreen` yourself (see §1).
2. **Device access:** is a physical POCO X3 Pro available for the Phase 4
   spike? Without it, only docs + unit tests can proceed.
3. **Notification listener:** confirm opt-in-only / default-off (recommended),
   or drop the listener entirely for v1 (also acceptable and simpler).
4. **Signing:** debug-only for the spike; a release key must be generated
   and stored *outside* this repo before any distributable build.

## Sources consulted (Phase 2 research)

- Android Developers — Biometric authentication / `BiometricManager`
  (`BIOMETRIC_STRONG`, `DEVICE_CREDENTIAL`, `canAuthenticate`).
- Android Developers — Notifications (lock-screen visibility:
  public / private / secret; sensitivity override rules).
- Android Developers — Background work: foreground-service background-start
  restrictions (API 31+), `ForegroundServiceStartNotAllowedException`.
- Android Developers — `WallpaperManager` (`setBitmap`, `isSetWallpaperAllowed`,
  live-wallpaper preview action) and `WallpaperService` behaviour.
- Android Developers — Android 12 behaviour changes (exported components,
  background activity starts, exact alarms).
- Stack Overflow / Keyguard history: "You cannot replace the lock screen
  with a user application… you need to build your own ROM."
- Nelenkov, "Unlocking Android devices using an OTP via NFC": Keyguard
  window layer, `IKeyguardService`, `CONTROL_KEYGUARD` signature permission.
- GSMArena / POCO — POCO X3 Pro specs: Snapdragon 860, 6.67″ 120 Hz
  1080 × 2400, 5160 mAh, Android 11 upgradable to Android 12 / MIUI 13,
  8 GB RAM variant, side-mounted fingerprint.
- RuStore / llcloud / tado° help — MIUI/POCO background controls:
  Autostart, Battery saver → *No restrictions*, Recents lock,
  *Pause app activity if unused*, Android 12 foreground-service limits.
- DEV Community — Live Video Wallpaper: no silent live-wallpaper switching;
  pause rendering when invisible.
