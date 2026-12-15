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

**Validation:** a local Python XML/resource-name check passes. The Robolectric regression test and Android build have not run in this sandbox because Java/JDK is absent.

### P1 — Credentials are stored without application-level encryption — open

The Android settings adapter uses `MODE_PRIVATE` SharedPreferences and the shared repository writes service credentials and access tokens directly as strings. Desktop settings persist properties to `~/.config/AetherST-Tunnel/settings.properties` (or the Windows AppData directory) without an OS credential vault. App-private storage is a meaningful boundary, but it is not a cross-platform encrypted-secret design.

**Next action:** introduce a narrow platform secret-store API (Android Keystore-backed storage; Windows credential protection/vault), migrate existing values safely, delete legacy plaintext only after successful migration, and test migration/restore/failure paths. Keep non-secret preferences in their existing store. This is a deliberate security change, not a quick format rewrite.

### P1 — Current working-tree changes lack a build/test gate — open

The last successful Android Actions run available on this branch is for committed baseline `31425a5` (run `49371418767`). Its debug build, screenshot job, and quality job—including unit/Robolectric tests, detekt, lint, and quality scoring—passed. Emulator-install and release jobs were skipped. That run does **not** contain the current uncommitted stdin/lifecycle/Settings changes or this backup-rule fix. Local Gradle verification is blocked because no Java executable or `JAVA_HOME` is available.

**Next action:** run the full Android CI gate against the completed worktree before merging or publishing; keep device/emulator install evidence distinct from compilation/test evidence.

### P2 — Android/desktop process-runner behavior is not yet at parity — open

The Android runner now has an optional stdin pump, but `composeApp/src/commonMain/.../core/AetherProcessRunner.kt` still defaults to an empty provider and starts a loop that repeatedly polls it without a delay. The current desktop controller passes a suspending `loginCodeChannel.receive()` provider, so this audit did **not** establish an active busy-loop incident in that call path. A future/non-interactive caller that relies on the default or returns an empty string could still spin, and the two platforms now have different contracts.

**Next action:** make the shared/desktop input provider optional, back off on empty input, and add deterministic coroutine tests; retain the same interactive-login semantics on both platforms.

### P2 — Connection root cause and recovery quality still need device evidence — open

The connection-quality program correctly says that logs, a single failed request, and a probe result are evidence rather than proof. The documented root cause remains unconfirmed, and the current branch has no new device/emulator run. CI can validate policy and races, but not carrier-specific reachability, app background behavior, thermal impact, or whether a user-selected egress path works in practice.

**Next action:** after the build gate, use a consented test matrix (Wi-Fi, cellular, metered, Wi-Fi↔cell handoff, chain on/off, screen/background transitions). Record startup-to-usable time, false switches, recovery time, probe bytes, battery/thermal state, and the local redacted decision diagnostics. Do not add silent destination probes.

### P2 — Release-version truth is fragmented — open, owner confirmation needed

The Android Gradle file currently builds `1.18.20` with a `.preview` application suffix; `update.json` says `1.18.13` and `is_beta=false`; the README labels Android `1.7.1` as latest stable. These may represent different stable/preview channels, so changing the values without confirming the intended release channel could publish incorrect metadata.

**Next action:** name one canonical source for stable and preview versions/changelogs, then generate or validate README/update metadata from it in CI. Preserve stable-versus-preview semantics explicitly.

### P2 — RTL and responsive UX deserve explicit validation — open

Persian strings are present, while the Android manifest declares `supportsRtl=false`; the screenshot suite demonstrates useful phone layouts but does not by itself establish correct RTL behavior or Windows/window-resize accessibility. Treat this as a validation item, not a confirmed visual defect: inspect actual composed layout direction and render RTL, large-font, narrow-phone, landscape/tablet, and resizable desktop cases before changing layout behavior.

**Progress in the current worktree (not yet rendered):** the Settings home now has localized search across categories and quick actions, a current-configuration summary, clearer groups, and a no-results state. Dashboard, Settings, and Logs content are capped and centered on wide windows; onboarding has a narrower centered layout; top-level tabs expose selected/tab semantics. These are implementation changes only—the existing RTL, large-font, and layout-audit screenshots remain the acceptance gate and have not been run against this worktree.

**Next action:** run the layout matrix for narrow phone, RTL, larger font, landscape/tablet, and resized Windows window after the build gate. Keep network/device tests separate so UI validation does not imply any new route or egress behavior.

## Execution roadmap

| Phase | Objective and work | Acceptance gate |
| --- | --- | --- |
| 0. Stabilize current branch | Run targeted stdin/lifecycle/Settings/backup tests, full Android unit/Robolectric suite, debug build, detekt, lint, screenshots, and quality score. Keep emulator installation separate. | All CI jobs applicable to the patch pass; no unresolved test failures; working-tree change is represented in the tested commit. |
| 1. Protect credentials | Keep the backup-rule correction; design and implement platform secret storage and safe migration; review logs and exported data paths. | Regression tests prove the actual Android preferences file is excluded in every backup mode; migration tests prove secrets survive upgrade but are removed from legacy storage; no secret appears in logs. |
| 2. Unify process lifecycle | Bring Android and desktop stdin behavior into parity; validate spawn/stop/reap and port reservation against real child processes; retain structured failure reasons. | Deterministic race tests pass on both targets; no busy loop; no port is considered reusable while an owned process/listener remains. |
| 3. Prove connection intelligence | Run the controlled network/device matrix; tune scan and recovery only from measured false-switch, recovery, speed, and resource data. | A documented report separates CI correctness from device outcomes and demonstrates preserved chain/egress policy. |
| 4. Raise UX quality | Verify RTL, accessibility labels/contrast/large text, onboarding clarity, settings discoverability, and Android/desktop responsive screenshots. | Screenshot and accessibility review passes for agreed device/window profiles; all optional/conditional settings remain reachable and correctly gated. |
| 5. Release integrity | Establish canonical stable/preview metadata, verify signing/package identity, and exercise fresh install plus upgrade on a clean emulator/device where available. | Published metadata matches the tested artifact; install/update and rollback evidence is recorded; no skipped release gate is described as passed. |

## Risk register and operating decisions

| Risk | Impact | Mitigation / decision |
| --- | --- | --- |
| Secret-bearing settings were not excluded by the old filename | Credential material could be included in configured Android backup/device transfer | Corrected the filename in all three rule sections and added a regression test; Android test remains to be run. |
| Plaintext secret storage on Android and desktop | Greater impact if app-private files or the desktop user profile are exposed | Treat as the next security design task; do not silently change the storage format before a migration plan exists. |
| No JDK in the local sandbox | New Kotlin/resource changes cannot be compiled here | Use the repository's JDK 17 GitHub Actions gate before merge; report local verification as blocked, not passed. |
| No device log or test matrix | Connection/runtime root cause cannot be established from code alone | Keep route-policy changes evidence-driven; request a sanitized, consented diagnostic capture when device validation begins. |
| Stable/preview version ambiguity | Incorrect update prompts or release claims | Confirm the channel owner/source before changing release metadata. |

## Verification record

- Local XML check: **passed** for the Android preference filename and all three exclusion paths.
- `git diff --check`: **passed** for the tracked working-tree diff; Python whitespace check: **passed** for the untracked UI test files.
- Translation-key coverage check: **passed**, all 916 `AppStrings` properties are implemented in both Persian and English.
- Python XML/resource-name check: **passed** for the legacy, cloud-backup, and device-transfer exclusions.
- Settings category-order and search regression tests were added but are **not run**. Android build, Robolectric tests, lint, screenshots, and device/emulator validation for the current worktree are also **not run** because the sandbox has no Java/JDK. The committed baseline's successful CI run is not evidence for uncommitted changes.
