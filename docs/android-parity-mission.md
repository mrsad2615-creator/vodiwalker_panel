# DYNOVA Android parity mission

## Scope and quality gates
- Source of truth: active web preview, current branch. Native Compose port; no webview substitution or old APK reuse. Preserve existing Android data, native capabilities, and permissions unless a confirmed incompatibility requires a migration.
- A feature counts as migrated only when its native route or overlay, behavior, policy and visual acceptance are verified. Web smoke, unit tests, emulator checks and physical device checks are separate gates.
- Permissions: keep system prompts and settings user-driven, show current capability state, refresh on Android resume, and avoid requiring unrelated permissions. No additional permissions introduced in this change.

## Coverage matrix
| Web surface | Native implementation state | Required verification |
|---|---|---|
| Home, activity hub | Existing home preserved; new native hub, ten scenario entries, preset timers, stopwatch and active tool actions | Build, route and RTL checks; custom countdown implemented; cinematic home parity still open |
| Activities, appearance, settings, customization, profiles, legacy, diagnostics | Existing native routes retained | Compare route features and persistence against current web |
| Permissions | Existing Android flows retained | Denial/return/resume and OS-version behavior |
| Expanded timer | Native layered monochrome scene, existing timer engine/controls | Timer and stopwatch transitions, layout, reduced motion |
| Music, call, notifications, battery, flashlight, volume, focus, ringer, connectivity | Existing native activities remain; current web artwork and interaction parity not yet verified or fully ported | Standard/Titanium matrix, privacy, lifecycle, accessibility, device integrations |
| Titanium policy | Existing engine retained | Compare graphite palette and sizing, 2-second Movie action reveal implemented; visual and gesture validation pending |

## Execution and delivery
1. Freeze the current web reference on this branch; compare page and overlay matrices against native routes.
2. Use modular Compose components, current state flows and native controls. Do not duplicate engines or add polling to graphical layers.
3. Run native regression suite and emulator navigation. Capture error excerpts and audit the physical-device-only capabilities separately.
4. Retain a verified debug APK as CI evidence only after gates pass. No public release or permission escalation in CI.

Run `50503634008`: debug build passed; regression suite returned 7 failures out of 1376 tests and prevented emulator/APK delivery. This branch moved the new overlay colors out of hardcoded hex literals; remaining failures require separate diagnosis and a fresh CI run.

## No partial APKs on this branch
The user confirmed that the earlier QA APK opens and works. It remains a historical test artifact only. Do not assemble or distribute a new Android APK from this branch until the web-to-native inventory is complete. `android-parity-status.json` tracks the 13 web routes, 10 scenarios in each mode, and cross-cutting behavior. Each entry needs independently reviewable implementation, interaction, and visual acceptance evidence before marking it complete. Keep fields blank where prior testing does not establish full web parity. The branch CI runs `tools/android-qa/parity-gate.py` before Android build; browser checks can still run independently. Record performance measurements separately; lifecycle-aware subscriptions are not proof of a measured speedup.

Shared focus/ringer updates are in the source tree: native cached moon/terrain and folded glass, accessibility-selected ringer controls and local sample interactions. The hub now switches the real island preference and accepts localized countdown digits. The code is not compiled or visually accepted; do not promote the corresponding inventory entries until the evidence exists. No APK was assembled for these updates.

CI `50517133870` for `95adb41`: native regression suite and browser preview smoke passed. The parity gate blocked APK assembly as intended, so there is no emulator, physical-device or visual-parity result for this revision. The native home preview now uses the same silver-flow artwork as the web reference behind the live capsule; that does not establish complete Home parity.

CI `50528156894` for `ff69df7` passed the native regression suite, including the new 20-case matrix (ten expanded scenarios in each island) and the torch accessibility interaction. Matrix coverage proves the native panel routes render in Robolectric; it does not prove all controls, visual parity, or real hardware. Call field now honors light and reduced-motion policy and does not load a redacted avatar; accessory simulations no longer read live device connection metrics. APK assembly was blocked intentionally by the unfulfilled parity inventory.

CI `50529030912` for `53eb22d` passed the native regression suite, including real click navigation to all 13 web-equivalent routes in both Persian and English. Activity Hub uses the web preset faces and labels while enforcing the existing live timer replacement and mode guards. Route navigation is narrower than full interaction acceptance: no parity evidence fields were promoted on this basis. The pre-APK gate continued to block assembly.
