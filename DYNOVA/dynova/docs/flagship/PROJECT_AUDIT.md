# Project audit — baseline 6.3.6 and first hardening cycle

## Scope and confidence
This is a **preliminary**, evidence-linked audit, not a claim that all 38 production Kotlin files or every screen have been examined line-by-line. No production redesign or device validation has been completed. Full coverage remains open in REQUIREMENTS_TRACEABILITY.md.

## System and inventory
Android 10+ / target 35, Kotlin, Compose; 13 Gradle modules: app (manual composition, lifecycle), core (clock, diagnostics, caches), domain (models, contracts, priority), designsystem, settings (Preferences DataStore), data (history, timer, quick actions), permissions, media (MediaSession), notifications, battery, overlay, presentation, testing. Entry `app/.../DynovaApp.kt`; manifest `app/src/main/AndroidManifest.xml`. Existing contexts include media, calls, notification and actions, countdown/stopwatch, battery/connectivity, quick actions and per-activity routing. Titanium and legacy are separate presentation modes; 6.3.6 adds optional legacy compact music; approved legacy controls must remain. Specific integration success depends on Android and the originating app.

## Findings
| Priority | Finding and evidence | Action/status |
|---|---|---|
| P0 | App-private `notification_history_v2.json` can retain up to 80 titles, body text and OTP; history is on by default; `allowBackup=true` and no custom backup rules. Not evidence of dedicated field encryption. | User explicitly chose existing cloud/device backup behavior. Preserve data; clearly document exposure. Audit historical backups separately. |
| P0 | Original history loader runs outside mutation mutex; immediate record/delete may overwrite pre-existing history, or a late load may overwrite UI state. `data/.../DataRepositories.kt`. | Hardened using serialized lazy initialization and atomic replacement; focused tests separately recorded. Device recovery testing still open. |
| P0 | Disk read/write errors were silently swallowed and file writes non-atomic; loss risk. | Atomic write; mutation failures reach the notification engine, which logs a content-free diagnostic rather than crashing; recovery/error UI not yet implemented. Clear deletion confirmation remains a follow-up. |
| P1 | Timer state lives in `TimerEngineImpl` memory; reboot/process kill can lose countdown; movie mode uses separate persisted wall-clock deadline and running coordinator, not reliable scheduled wakeups. | Lifecycle design and device tests needed; do not promise alarms. |
| P1 | Real POCO/MIUI overlay visibility problem is not definitively diagnosed; W1 fallback work exists but no connected device. Window geometry/cutout and touch must be verified on hardware. | BLOCKED on device testing. No anchor adjustment. |
| P1 | Preview simulation exists in production as explicit test mode (`isTestSimulation`); light/visualizers are synthetic rather than real audio analysis (UI mentions this). | Audit every entry point/label. No invented data should be presented as real. |
| P1 | `DynovaToggle` draws at 28dp; effective 48dp touch bounds, TalkBack order, scalable text and clipping across settings/overlays are not comprehensively verified. | Accessibility audit and device tests required. |
| P1 | `DynovaIslandCapsule.kt` ~207 KB, `PrimaryScreens.kt` ~137 KB, `StudioScreens.kt` ~107 KB, coordinator ~73 KB. | Complexity/ownership risk, not proof of jank. Extract only after characterization tests. |
| P1 | Hard-coded fallback signing password exists in local Gradle source; release key is present locally. | Treat as exposed; don't distribute key or credentials, plan signing rotation separately because it affects upgrade continuity. |
| P2 | README includes promotional “120Hz/0% CPU” language; no measurements here substantiate these claims. | Replace claims as touched; benchmark real hardware before performance claims. |
| P2 | Notification content/actions and Android 15 OTP are OS/source dependent; not all remote reply actions are available. | Capability-based UI, explain missing actions, test with real apps. |
| P2 | Permissions/onboarding, settings complexity and feature discoverability need screen-by-screen usability work; current broad controls are valuable and must not be removed. | Mapping and screenshots pending; no claim of visual audit. |
| P2 | No `src/androidTest` found; JVM/Robolectric tests do not prove actual window behavior, permissions, MIUI, battery or accessibility. | Build device test matrix and document results. |
| P2 | Current dependency versions in `gradle/libs.versions.toml`: AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.10.01, DataStore 1.1.1. | No sweeping upgrade without compatibility, license, maintenance and migration assessment. |

## Provenance
Baseline full suite log `/home/user/v636-validation2.log`; sources listed above. Prior report `DYNOVA-v6.3.6-alpha.1-report-fa.md`. No physical device connected during this audit. This file is an evolving inventory, not security certification.
