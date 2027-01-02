# AetherST flagship-readiness audit and roadmap

## Mission charter

**Product objective:** make AetherST a dependable, privacy-first circumvention client whose route selection is measurably intelligent and whose controls remain understandable across Android and Windows.

**Scope reviewed:** Android app and services, shared Compose/Kotlin code, desktop-specific code, settings persistence, backup rules, the connection-quality program, release metadata, and the existing GitHub Actions gates.

**Out of scope for this static pass:** penetration testing, live network experiments, device/emulator installation, and a user study. No destination-specific reachability checks or changes to route/egress policy are justified without user-provided targets and device evidence.

### Success criteria

1. A working tunnel survives startup, stop, process reaping, network handoff, and recovery without stale listeners or false route switches.
2. Smart search decisions are explainable and measured, respect user traffic/privacy/egress choices, and stay within battery/data/thermal budgets.
3. Credentials are neither backed up nor exposed in logs, and have a platform-appropriate secure-storage design.
4. The interface is polished, localized, accessible, and validated at representative phone and desktop sizes.
5. Every release candidate has reproducible build, unit/Robolectric, lint, static-analysis, screenshot, and install/update evidence; device connectivity is reported separately from CI success.

## Audit evidence and findings

### P1 — Backup rules name the wrong Android preferences file — fixed in this worktree

`AndroidSettings` opens `aether_settings` (`composeApp/src/androidMain/.../Settings.android.kt`), which Android stores as `aether_settings.xml`. `AetherConfigRepository` persists Zero Trust `access_id`, `access_secret`, and `access_token` in that same settings store. The app enables backup and includes all shared preferences, but both legacy and Android 12+ rules previously excluded `aether_prefs.xml`, not the file actually used. The intended exclusion therefore did not match the credentials-bearing preferences file.

**Action taken:** corrected the exclusion in `app/src/main/res/xml/backup_rules.xml` and in both `cloud-backup` and `device-transfer` sections of `data_extraction_rules.xml`. Added `AetherBackupRulesTest` to assert all three rules exclude `sharedpref/aether_settings.xml`.

**Validation:** the Python XML/resource-name check passes, and `AetherBackupRulesTest` passes in Android CI run `49463552358`. Local Android tests remain unavailable because this sandbox has no Java/JDK.

### P1 — Plaintext credentials in settings — migration implemented; platform CI pending

`AetherConfigRepository` previously wrote Zero Trust service identifiers/secrets/tokens and upstream proxy URIs into ordinary settings. This worktree adds a separate secure-string API: Android stores AES-GCM ciphertext in `aether_secure_credentials` with a non-exportable Android Keystore key and key-bound AAD; Windows Desktop protects one encrypted credential payload with DPAPI CurrentUser outside `settings.properties`. Other desktop OSes report secure storage as unsupported rather than silently accepting new plaintext writes.

The one-time migration discovers unprefixed, `manual_`, and all `protocol_*_` credential keys. It removes each legacy value only after secure write plus exact read-back verification; unavailable, failed, or unverifiable secure writes leave the legacy value intact for retry. Portable backups omit these credentials and retain the local credentials when a sanitized backup is restored. Both Android backup-rule files now exclude the new encrypted preferences file as well as the old settings file.

**Validation added:** fake-store tests cover all key prefixes, write/read-back/removal failure and retry, secure-only new writes, backup redaction, and Android backup exclusions. The Android workflow now compiles the Desktop JVM source set, and a Windows workflow runs a DPAPI persist/reopen/read/remove round trip. Those CI gates have not run from this worktree yet; local Gradle compilation is blocked because the sandbox has no Java/JDK.

### P1 — Build/test gate for the current redesign — passed in CI

GitHub Actions run `49465683349` for commit `e880bcf` passed the debug APK build, Roborazzi screenshots, all unit/Robolectric tests, detekt, Android Lint, and quality scoring (97/100). This includes the backup-rule, Settings, dashboard-strategy, and shared stdin-pump changes. The emulator-install and release jobs were skipped; this is CI evidence, not device connectivity validation. Local Gradle verification remains unavailable because the sandbox has no Java executable or `JAVA_HOME`.

**Next action:** retain the gate on future changes; keep device/emulator install evidence distinct from compilation/test evidence.

### P2 — Shared process-runner stdin could busy-poll — fixed and CI-validated

The Android runner already uses an optional stdin pump and backs off for 100 ms on empty replies. The shared/desktop runner previously defaulted to an empty provider and spun without a delay; the current desktop controller passes a suspending `loginCodeChannel.receive()` provider, so no live incident was established. The shared runner now defaults to no provider, creates no pump for non-interactive cores, and uses the same bounded 100 ms empty-input backoff through `SharedProcessInputPump`. Deterministic coroutine tests cover absent, empty, interactive, and failed-writer paths.

**Validation:** the new shared-pump tests and all CI jobs applicable to the patch passed in run `49465683349`. Process spawn/stop/reap and port ownership still need their separate real-child/device validation.

### P2 — Connection root cause and recovery quality still need device evidence — open

The connection-quality program correctly says that logs, a single failed request, and a probe result are evidence rather than proof. The documented root cause remains unconfirmed, and the current branch has no new device/emulator run. CI can validate policy and races, but not carrier-specific reachability, app background behavior, thermal impact, or whether a user-selected egress path works in practice.

**Next action:** after the build gate, use a consented test matrix (Wi-Fi, cellular, metered, Wi-Fi↔cell handoff, chain on/off, screen/background transitions). Record startup-to-usable time, false switches, recovery time, probe bytes, battery/thermal state, and the local redacted decision diagnostics. Do not add silent destination probes.

### P2 — Release-version truth is fragmented — open, owner confirmation needed

The Android Gradle file currently builds `1.18.20` with a `.preview` application suffix; `update.json` says `1.18.13` and `is_beta=false`; the README labels Android `1.7.1` as latest stable. These may represent different stable/preview channels, so changing the values without confirming the intended release channel could publish incorrect metadata.

**Next action:** name one canonical source for stable and preview versions/changelogs, then generate or validate README/update metadata from it in CI. Preserve stable-versus-preview semantics explicitly.

### P2 — RTL and responsive UX — phone screenshot matrix passed; desktop resize remains open

Persian strings are present, while the Android manifest still declares `supportsRtl=false`. The latest Roborazzi/layout audit rendered 21 frames, including the 360×760 dp phone in RTL/LTR and normal/large-font variants; CI reported zero overlaps, render failures, or clipped text. This validates the Compose layouts exercised by those screenshots, not native RTL mirroring or Windows/window-resize accessibility.

**Progress:** the Settings home now has localized search across categories and quick actions, a current-configuration summary, clearer groups, and a no-results state. Dashboard, Settings, and Logs content are capped and centered on wide windows; onboarding has a narrower centered layout; top-level tabs expose selected/tab semantics. The dashboard's Normal/Turbo/Strong selector is localized and exposes radio-button semantics.

**Next action:** review Windows at resized window dimensions and native RTL surfaces before changing the manifest flag. Keep network/device tests separate so UI validation does not imply any new route or egress behavior.

## Execution roadmap

| Phase | Objective and work | Acceptance gate |
| --- | --- | --- |
| 0. Stabilize current branch | Run targeted stdin/lifecycle/Settings/backup tests, full Android unit/Robolectric suite, debug build, detekt, lint, screenshots, and quality score. Keep emulator installation separate. | All CI jobs applicable to the patch pass; no unresolved test failures; working-tree change is represented in the tested commit. |
| 1. Protect credentials | **Implemented in this worktree:** platform secret-store adapters, verified migration for base/manual/protocol keys, backup redaction, and secure-preferences exclusions. | Android CI and Windows DPAPI validation pass; migration/failure tests prove legacy values are kept until secure read-back succeeds; exported backups and logs contain no credential values. |
| 2. Unify process lifecycle | **Done:** align optional stdin behavior and empty-input backoff on Android/desktop. **Open:** validate spawn/stop/reap and port reservation against real child processes; retain structured failure reasons. | Stdin-pump coroutine tests pass; remaining lifecycle/race tests pass on both targets; no port is considered reusable while an owned process/listener remains. |
| 3. Prove connection intelligence | Run the controlled network/device matrix; tune scan and recovery only from measured false-switch, recovery, speed, and resource data. | A documented report separates CI correctness from device outcomes and demonstrates preserved chain/egress policy. |
| 4. Raise UX quality | Verify RTL, accessibility labels/contrast/large text, onboarding clarity, settings discoverability, and Android/desktop responsive screenshots. | Screenshot and accessibility review passes for agreed device/window profiles; all optional/conditional settings remain reachable and correctly gated. |
| 5. Release integrity | Establish canonical stable/preview metadata, verify signing/package identity, and exercise fresh install plus upgrade on a clean emulator/device where available. | Published metadata matches the tested artifact; install/update and rollback evidence is recorded; no skipped release gate is described as passed. |

## Risk register and operating decisions

| Risk | Impact | Mitigation / decision |
| --- | --- | --- |
| Secret-bearing settings were not excluded by the old filename | Credential material could be included in configured Android backup/device transfer | Corrected all three exclusion paths; `AetherBackupRulesTest` passed in CI run `49463552358`. |
| Secure-storage migration has not yet passed this patch's platform build gates | A compiler/runtime error could block credential migration or desktop vault use | Keep legacy values until write/read-back succeeds; validate the Kotlin suite on CI and exercise DPAPI on Windows before merge. |
| No JDK in the local sandbox | New Kotlin/resource changes cannot be compiled here | Use the repository's JDK 17 GitHub Actions gate before merge; report local verification as blocked, not passed. |
| No device log or test matrix | Connection/runtime root cause cannot be established from code alone | Keep route-policy changes evidence-driven; request a sanitized, consented diagnostic capture when device validation begins. |
| Stable/preview version ambiguity | Incorrect update prompts or release claims | Confirm the channel owner/source before changing release metadata. |

## Verification record

- XML parsing and resource-name checks: **passed** for the legacy, cloud-backup, and device-transfer exclusions of `sharedpref/aether_settings.xml`.
- `git diff --check`: **passed** for the implementation patches.
- Translation-key coverage check: **passed**, all 925 `AppStrings` properties are implemented in both Persian and English.
- Strategy-selector Compose tests cover all three radio choices, selected semantics, callback wiring, and disabled behavior; model tests cover exclusivity and legacy conflicting values. Settings search/category, backup-rule, and shared stdin-pump coroutine tests also passed in the full suite.
- Android CI run `49465683349` on `e880bcf`: debug APK build, all unit/Robolectric tests, screenshots, detekt, Android Lint, and quality score **97/100** passed. The layout audit reported 21 frames, zero overlaps, zero render failures, and zero clipped text. Three pre-existing detekt findings remain in `ConnectionController` (LongMethod, LargeClass, UnusedPrivateMember).
- The emulator-install and public release jobs were skipped (`[verify-only]`); no real-device connection, network handoff, battery, or thermal test was run. The empty-input regression test proves at most 10 polls/s, not a measured device CPU or battery improvement.
- A first push run (`49462709675`) hit a transient Maven Central HTTP 429 while fetching Robolectric's native runtime; subsequent full runs `49463552358` and `49465683349` passed.
- Local Gradle remains blocked because this sandbox has no Java/JDK; CI supplied the compilation and test evidence.
