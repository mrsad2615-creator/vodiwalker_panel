# SUKOON — README

**SUKOON (سکون)** — a premium, fully offline digital Dhikr & Tasbih experience
for Android. Persian RTL + English, with authentic Arabic dhikr text.

- **Flagship tasbih:** a curved strand of luminous 3D pearls, a living progress
  ring, cosmic dust that reacts to your counting, and a tasteful celebration
  when a target completes. Undo, reset, rounds/laps, volume-key counting.
- **Curated library:** well-known adhkar with Arabic text, Persian translation,
  transliteration, meaning and source notes; favorites, search, categories;
  full custom dhikr create/edit/delete.
- **Goals & history:** daily/weekly goals, streaks, daily totals, 7/30-day
  charts, per-dhikr statistics — all computed from real sessions only.
- **Reminders:** local notifications with quiet hours and day masks; survives
  reboot and clock changes.
- **Personalization:** three bead materials (Pearl/Amber/Teal), three motion
  levels (incl. reduced motion), haptic and synthesized-sound feedback.
- **Data:** Room + DataStore, crash/restart counter recovery, JSON backup
  export/import (merge or replace), full local reset.
- **Privacy:** no internet permission, no accounts, no trackers, no ads.

## Structure

- `app/` — the Android application (Kotlin + Jetpack Compose)
- `docs/` — design system, architecture, build/install, test report, delivery
- `tools/run-local-tests.sh` — run the domain suite on any JVM
- `dist/SUKOON-v1.0.0.apk` — installable release build
- `signing/sukoon-release.jks` — the release signing key (see docs)

## Quick start

```bash
cd sukoon-app
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

See `docs/BUILD_INSTALL.md` for details and `docs/TEST_REPORT.md` for results.
