# POCO Cinematic Lock Screen — `apps/poco-lockscreen/`

**Status: PHASE 3 — FEASIBILITY GATE. No lock-screen features implemented yet.**

This directory is a completely isolated Android project. It contains no code,
assets, or configuration that touches the existing Vodiwalker panel or the
KAIROS app. Nothing outside this directory was modified to create it.

## What this is (and is not)

- **Is:** a cinematic *visual layer* that runs **on top of** the Android
  system Keyguard on a POCO X3 Pro (Android 12 / MIUI), plus an optional
  legitimate `WallpaperService` live-wallpaper track.
- **Is not:** a replacement for, bypass for, or weakening of the Android
  secure lock. The original system Keyguard remains the only component that
  verifies PIN / pattern / password and unlocks credential-encrypted storage.
  A normal third-party application cannot do otherwise — see
  [`docs/LIMITATIONS.md`](docs/LIMITATIONS.md).

## Target

| | |
|---|---|
| Device | POCO X3 Pro (8 GB RAM variant) |
| SoC | Qualcomm Snapdragon 860, Adreno 640 |
| Display | 6.67″ 1080 × 2400, 120 Hz |
| Battery | 5160 mAh |
| OS | Android 12 (API 31), MIUI 13 for POCO |
| Sensor | Side-mounted fingerprint (Class 3 / `BIOMETRIC_STRONG` expected — **must be verified on device**) |

## Layout

```
apps/poco-lockscreen/
├── README.md                  ← this file
├── .gitignore                 ← local to this project only
├── docs/
│   ├── FEASIBILITY_REPORT.md   ← Phase 2 findings + Phase 3 report
│   ├── ARCHITECTURE.md         ← proposed architecture (not yet built)
│   ├── LIMITATIONS.md          ← hard platform limits, no workarounds claimed
│   ├── SECURITY_AND_PRIVACY.md  ← threat model, notification privacy, permissions
│   └── BUILD_AND_TESTING.md    ← build + test strategy, blockers, device matrix
└── android/                   ← Gradle skeleton ONLY (Phase 1 preparation)
    ├── settings.gradle
    ├── build.gradle
    ├── gradle.properties
    └── app/
        ├── build.gradle
        └── src/main/
            ├── AndroidManifest.xml   ← single placeholder launcher activity
            ├── java/.../MainActivity.kt  ← "Phase 3 gate" notice only
            └── res/values/           ← strings + theme
```

The `android/` tree is intentionally a *stub*: it declares one launcher
activity that shows a static notice. It contains **no** Keyguard handling,
**no** biometric prompt, **no** overlay windows, **no** notification
listener, and **no** wallpaper service. Feature code starts only after the
Phase 3 report is approved and a real-device spike proves the handoff
behaviour (see `docs/BUILD_AND_TESTING.md`).

## Baseline / isolation guarantees

- Created on top of `main` commit
  `1fd57675deb345914d860591ed690bdd12bdf448` ("docs: archive old KAIROS
  version docs and reports", 2026-12-22).
- All 587 pre-existing tracked files were verified untouched
  (`git status` clean before creation; only files under `apps/` were added).
- No existing file, workflow, or `kairos-app/` tree was modified, deleted,
  renamed, or overwritten.
- Nothing was merged into `main`; nothing was pushed to `main`.

## Next step (requires approval)

Phase 4 spike on a physical POCO X3 Pro — see
[`docs/BUILD_AND_TESTING.md`](docs/BUILD_AND_TESTING.md) for the exact
acceptance criteria. Do not start feature work from an emulator alone.
