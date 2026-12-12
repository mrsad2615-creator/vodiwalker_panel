# KAIROS flagship engineering ledger

This is a working record, not a release approval. The product is a React/TypeScript
Vite application with Dexie/IndexedDB and a Capacitor Android wrapper. The server
at the repository root is a separate product. No schema migration was introduced
in this work. Existing files and untracked user data were not removed.

## Constraints

- Local first; retain the deterministic assistant, explicit confirmation and undo.
- Target Android phones with 6–8 GB RAM. A final APK with a local model must be
  at most 400,000,000 bytes. Model quality, responsiveness and safety must be
  measured on the target hardware; size alone is not acceptance.
- Never present the previously rejected small model as a capable final assistant.
- Do not claim Android launcher, TalkBack, battery, memory, encryption-at-rest,
  upgrade, or physical-device results without actual tests.

## Work in this checkpoint

- Startup: an IndexedDB recovery read error is no longer interpreted as an empty
  session; bootstrap stays unready and the existing recovery screen is offered.
- Focus: retain the latest unsaved timer configuration when switching modes;
  surface persistence and settings-write failures. The timer continues on screen,
  but recovery is not guaranteed when storage fails.
- Calendar: preview before creating tasks; show duplicate, past, size-limit,
  unsupported and invalid counts. Refuse recurrence and TZID events rather than
  silently creating misleading tasks. Validate calendar dates and ignore nested
  alarm fields. Import remains transactional and rechecks duplicates at commit.
- Optional local model: leaving the assistant requests cancellation and release,
  discards late replies, and preserves the draft. JS tests mock the bridge; native
  Android lifecycle and actual memory release remain unverified.
- Regression tests cover these changes with fake IndexedDB and jsdom. No database
  schema or backup format was changed.

## Open work and release blockers

- Full application-wide design, widget studio and launcher widget ecosystem,
  behavioral evidence registry, accessibility and end-to-end product work remain
  incomplete. Existing launcher widgets have not been tested on a real launcher.
- Backup v4 excludes the active focus run, event history, undo history and device
  grants. It is an explicitly described partial merge backup, not a full image.
  Design and test a safe, backwards-compatible recovery strategy before changing it.
- ICS recurrence expansion and TZID/VTIMEZONE conversion remain unsupported;
  affected events are skipped with a warning and need manual entry. Multi-day
  events still become one task on the start day. Alarms/end time are not imported.
- Previously tested bundled models failed Persian quality checks. A suitable
  model under the APK size limit remains unselected; Android performance, RAM,
  battery, conversation quality and controlled tool use are not established.
- Android SDK, emulator and physical target device are unavailable locally.
  Android package, installation/upgrade, background timer, launcher, audio,
  notification, TalkBack and model inference cannot be verified here.
- Full MASVS/MASTG and WCAG verification, real-device performance measurements,
  release signing, encrypted local database and backup recovery on device remain
  open. The public experimental keystore is not a production signing key.
- A web build is not an Android release. Large Vite output chunk warning remains.

## Verification record

- Baseline before changes: web production build passed. Full test suite: 438
  passed, 2 failed (focus recording and focus UI). Failures occurred with the
  build running concurrently; no conclusion about their sole cause was drawn.
- A deterministic configuration-race regression was reproduced (2-minute
  configured interval became 45 minutes) and corrected. Focus recording tests
  passed in targeted execution after the correction. The race may explain some
  failures, but does not establish the cause of every previous intermittent failure.
- Targeted calendar, focus persistence/startup, assistant and history tests passed
  in jsdom/fake IndexedDB. A prior full-suite run after changes found one obsolete
  ICS test that expected import without confirmation; it was updated and passed
  in isolation. The full-suite rerun passed: 78 files and 449 tests. Some React
  test `act(...)` warnings remain; jsdom is not a real Android device.
- Build, typecheck and lint passed after the application changes; Vite reported
  an oversized chunk. No real-device measurements are available.

## Subsequent preview checkpoint

- Dashboard quick habit logging now uses the actual tracking mode and value in
  both home layouts. Numeric habits advance by a visible step rather than being
  marked complete at value 1. Writes check the displayed snapshot, are guarded
  against double taps and report failures; task and goal quick actions also
  reject stale snapshots and report write failures.
- The habit card no longer labels an all-days denominator as a weekly adherence
  percentage. It displays the number of complete records in a rolling seven days.
- Local insights now avoid treating flexible weekly targets as daily failures,
  exclude the in-progress day from the habit comparison, and distinguish missing
  entries from failure. Focus timing and mood observations use descriptive,
  non-causal language. They are not clinical or scientific diagnoses.
- Motivation now shows an optional descriptive seven-day summary derived from
  visible local task, focus and habit records. No causal or clinical claim is made.
- User requested an experimental APK. The model build and publication are still
  experimental and must not be represented as a final or accepted assistant.
- Full local verification after this checkpoint: 80 test files / 455 tests passed;
  production web build and lint passed. React `act(...)` warnings and the large
  JavaScript chunk warning remain. These do not replace on-device verification.
- CI for commit `315ea2fa0452df017c692ccfec572b6cbf4c8bd4` passed for both
  normal Android and experimental model builds (runs 46524074140 and
  46524073633). The latter produced a 375,843,378-byte APK with SHA-256
  `4228fdea865a18aac6b196f1b0ce68bede474f0abed2811bace77b3859698354`.
  Publishing it to a public release failed: the workflow token received HTTP
  403 creating a release. Downloading the artifact in this sandbox failed at
  the GitHub Actions blob host. No new direct download link was verified.
- Matrix cards still allow a log on a day outside a habit's schedule. This is
  not counted as an expected scheduled day in the schedule analytics. It needs
  product clarification and device/UI verification before a final release.

## Model investigation and safety follow-up

- Reconciled the original high-level 32-section registry with the current code:
  the experimental APK contains a previously rejected model, separate from the
  deterministic assistant. Quality, multi-turn conversation, safe model/tool
  integration and Android testing remain open. The registry is a starting index,
  not a full decomposition of the original directive or proof of completion.
- The user requests a genuinely useful Persian offline assistant in an APK of at
  most 400,000,000 bytes, retaining confirmation and undo. Merely changing a
  prompt, filtering outputs or passing a smoke test cannot establish this.
- For the experimental chat, normalize common Persian/Arabic spelling variants
  before routing, and route more personal record questions to the command center.
  Hide some explicit generated claims that a change was made. These are narrow
  heuristics; they cannot ensure that a model response is safe or factually true.
  The text model still has no access to database or tools.
- A synthetic baseline/candidate prompt comparison uses the packaged weight and
  a pinned runtime on Linux. Results must be reviewed case by case; not a quality
  or Android acceptance test. No prompt is promoted without such evidence.
- Prompt comparison run 46529996331 completed for both prompts, but manual review
  found incoherent Persian on core examples and failure on a simple time split.
  Neither variant passes this small screen. Candidate prompt was not shipped.
  Raw synthetic results and methodology: `model-prompt-evaluation/`.

## Experimental APK transfer attempt

- The user reported that the Actions download was unavailable and asked for a
  direct link to the newer model APK. Run 46535316248 downloaded the exact
  successful a4f31c2 artifact in CI and verified its size and SHA-256, but the
  sandbox preview ingress rejected the transfer with HTTP 403. The temporary
  receiver and its one-shot workflow were stopped/removed. This attempt did not
  publish a new direct link. The Google Drive resumable upload was only initiated;
  no file content was sent to it. A public release still requires a working
  publication path or repository Actions release-write permission.

## Download handoff

- For the user's explicit public-download request, run 46537059770 uploaded the
  a4f31c2 experimental APK to an unaffiliated third-party file host and returned
  https://gofile.io/d/7UhkfJAc . The runner confirmed the local CI artifact's
  SHA-256 and size and compared the host's reported MD5 and size against it;
  the public download page returned HTTP success. The file has not been
  independently downloaded and rehashed from the host. Anonymous direct-file
  verification in run 46537197245 failed. Availability, retention, regional
  access and host trust are not guaranteed; this is not a first-party release.
- The APK still contains the previously rejected Persian model and public test
  signing key. Android device, installation/upgrade and widget tests remain open.

## Focus preview checkpoint

- The focus screen has a visible, live panel distinguishing saved time today from
  unrecorded time. It can finish and save the unrecorded portion using the existing
  transactional path; breaks are not counted as focus. It is not a new native engine.
- While a run has progress, its linked task cannot be changed on the focus screen.
  Completing that task uses an expected snapshot, handles failures and keeps the
  link so the session is not silently attributed to free focus. This does not
  solve every cross-screen/native concurrency case.
- Preset duration edits use the existing settings/config path that handles rapid
  mode changes and storage failures. Android versionCode is 49 and versionName is
  3.18.1-focus-preview to distinguish this build. Install/upgrade with existing
  data, the native service, and launcher remain untested on an actual device.
- This is a partial product change. The previously rejected Persian model and
  incomplete broader 32-section directive remain release blockers; no claim of
  strongest engine, complete transformation, or final production build is made.
- Preview built from commit `40e4609`, Android version 3.18.1-focus-preview:
  GitHub Actions run 46746772673 passed and produced a 375,844,114-byte APK,
  SHA-256 `84ecf47690d8b402194176c43c43cc2359a27ea4735d30c6a62c8b99831ea804`.
  The third-party host accepted the upload with matching size and MD5 and its
  download page returned HTTP success: https://gofile.io/d/vTcGVE4n . This is a
  page rather than a one-click file URL; re-download and device install were not
  verified. The model inside remains the previously failed Persian model.
  Future third-party publication is limited to manual workflow dispatch.

## Focus reliability checkpoint (3.18.2-focus-test)

- Stopping the Android mirror used to clear the same preferences file as the
  user's bell setting. Stop now removes only mirror-owned keys; it preserves the
  sound choice. A pure-Java key-removal test runs in the Android build workflow.
- Web-to-native mirror calls are serialized, including update-to-start fallback;
  delayed starts compute the current clock from its anchor. Unit tests simulate
  a delayed stop and failed update. This does not prove delivery order across
  Android process death or solve native/WebView authority and lifecycle issues.
- The completion alert identifies rest vs focus and does not claim a bell rang
  when sound may be disabled. Device sound and notification tests remain open.
- Task reassignment is blocked by the shared context during a session. Recording
  retains the selected task ID even if its live-query row is unavailable; the UI
  labels a missing/hidden task rather than displaying free focus. The title
  snapshot can still be absent when the task is unavailable. Tests cover these
  paths and saving a completed task's session.
- Web suite: 81 files / 464 tests passed before the final additional UI case;
  that UI case passed in targeted testing. Typecheck, build and lint passed.
  Java/Android toolchain is not installed locally; CI/device evidence is needed.
  No Persian model improvement or complete product transformation is claimed.
- CI for commit `c2665f1`: Android run 46753819434 passed, including the Java
  preference test, full web suite and model-free Android assembly. Model build
  run 46753819444 passed the build and Linux JNI smoke; APK 375,844,222 bytes,
  SHA-256 `1c645e1e62008b9572ac3cdb95c12a030b188a22ff8ee9031440fa49bf3ba083`.
  No public upload was performed, and passing CI is not an Android device test.
- Open measurement issue: several summaries sum rounded per-session minutes
  instead of aggregating `durationSeconds` first. This can accumulate rounding
  error and requires a consistent, backward-compatible correction across views.

## Accuracy and backup/CSV review

- `focusDuration.ts` prefers valid recorded seconds, falls back to legacy minutes,
  and never rewrites stored rows. Home, calendar, focus, analytics, coaching,
  planner, insights and motivation use the same policy. Period totals round after
  summing; annual total no longer sums already-rounded month totals. Displayed
  daily/monthly values can still differ by rounding from a period total. Existing
  date attribution remains the stored `dateKey`; splitting sessions at midnight
  was not implemented. Focus CSV keeps its existing columns and adds seconds.
- Import rejects negative or malformed focus durations before writes; old records
  without seconds remain valid. Full backup is still incomplete: active focus,
  undo and event history, and some device-specific data are not restored.
- Spreadsheet formula injection mitigation prefixes suspicious text and escapes
  CSV fields; numeric cells are unchanged and the settings page explains the
  text change. JSON backups are unaffected. OWASP notes there is no universal
  mitigation and spreadsheet save/reopen can alter escaping; Excel and
  LibreOffice have not been tested: https://owasp.org/www-community/attacks/CSV_Injection
- Dexie transaction documentation explains why integrity-related DB reads and
  writes must stay in the transaction, without waiting on unrelated async APIs:
  https://dexie.org/docs/Dexie/Dexie.transaction()
- Android documentation highlights platform and battery restrictions on foreground
  services; a successful CI build is not evidence of reliable background operation:
  https://developer.android.com/topic/performance/background-optimization
- IbnSina 1.5B is a Persian-first candidate with an Apache-2.0 model card, but
  its published Q4 file is 904 MB, well above the entire APK budget. The authors
  explicitly warn against relying on it for advice/knowledge and show low
  multiple-choice performance. The 360M research pilot is listed as no-GGUF and
  available on request. Neither has been run or accepted here:
  https://huggingface.co/ibnsina-llm/ibnsina-1.5b
  https://github.com/ibnsina-llm/ibnsina
- Automated web tests on this work: 83 files / 472 tests passed; build, typecheck
  and lint passed. A subsequent added weekly/dashboard accuracy case also passed
  in targeted testing. The next Android build uses versionCode 51 / 3.18.3-accuracy-test.

## Clear-data transaction guard

- `clearAllUserData` now checks `activeRun` inside the same read/write transaction
  before clearing any table. If a persisted recovery row appeared after the UI
  confirmation, clearing aborts and the UI explains why. Tests cover the DB and
  the stale-screen path. This guard cannot detect an in-memory timer before its
  first checkpoint, nor arbitrate all concurrent Android/WebView processes.
- Android CI run 46757923064 passed for the preceding accuracy commit; model
  build 46757922699 passed (375,844,518 bytes, SHA-256
  `5c279c38a30845e45baf5d83e4cae433794667a3e3afd7a0be0fa3881ba3a3aa`).
  Model run 46758804336 for the subsequent clear-data guard failed in Gradle;
  its old diagnostic omitted the reason and the log download returned EOF.
  Diagnostic context is improved before the next build; no APK from that failed
  run is available. Web suite at this point: 475 tests passed.

## Permission infrastructure review

- Fixed `can()` returning allowed for a protected automated operation despite
  saying confirmation was required. A live grant now still requires explicit
  confirmation for level 3. Invalid expiry/use data fail closed.
- Revocation and use counting now use IndexedDB transactions; concurrent calls
  cannot both consume the last use. Tests cover parallel consumption, malformed
  records, user confirmation, and existing undo behavior.
- These are primitives, not a finished automation system. Checking, consuming a
  grant and changing an arbitrary entity are not yet one atomic operation; do
  not use this as proof that all future automated writes are authorized safely.
- Android model-free run 46759455317 passed at `0e929e7`; the model-bearing run
  for the same revision is still pending at the time of this entry.
- Follow-up model CI 46759455650 passed (375,844,586 bytes; SHA-256
  `819a92a9ca8d72414e510b2664b256af69329c346a82e8799da11e1a598a02d4`),
  so the earlier failure did not reproduce; its root cause remains unknown.
- Latest code commit `ebdfd94`: web suite 83 files / 478 tests passed, build,
  typecheck and lint passed. Model-free Android CI 46760278128 passed. Model
  CI 46760278352 passed (375,844,638 bytes; SHA-256
  `7e02c512fea7627612bc60d3408def6686361806a771cc87dd397f5acfee2bfc`)
  with Linux JNI smoke only. Neither APK was tested on a physical phone. The
  model remains the previously rejected Persian model. No final download was
  published or claimed.

## Assistant workspace — incremental design pass

- Reorganized the existing rule-based command composer, disclosed command and
  history limitations, grouped quick commands, and made the experimental model
  conversation discoverable in a separate expandable panel only when available.
  The model remains separate from app data and writes; it has not improved.
- A submitted command brings the result/preview into view without moving focus;
  supported changes still use their existing preview/confirmation/undo paths.
  No database schema, assistant action, or backup format changed.
- Local suite: 83 files / 480 tests passed; typecheck, lint and build passed.
  Existing React act warnings and the large Vite chunk warning remain.
- Headless Chromium web checks at 320, 390 and 768 CSS pixels found no document
  horizontal overflow and checked composer controls for at least 44 CSS pixels
  height; quick query, history after reload, and change preview were exercised.
  These are not Android, TalkBack, launcher, physical touch, or full-product
  visual/accessibility tests. This pass does not establish flagship quality.
- The previous model is rejected for Persian quality and no new model, complete
  backup, native timer authority, verified device APK or direct download has
  been delivered. Android versionCode 54 / 3.18.6-assistant-test is a test build.
- Android CI for code commit `1039ae9`: model-free run 46767775210 and
  model-bearing run 46767775366 passed. The latter APK is 375,845,470 bytes,
  SHA-256 `8799b19cb5457a9afd7f0b1ebbaf434f189dea27932c74a3766ac22a8a364202`;
  JNI smoke is on Linux only. Neither APK was installed/tested on a phone or
  published as a verified direct download. The bundled model remains rejected.

## Assistant infrastructure work (incremental, not release acceptance)

- Assistant reads a consistent local snapshot in one transaction, refreshes it for
  each request, fails closed on missing settings/read failures, and excludes
  hidden sample-linked children. The snapshot is point-in-time, not a live lock.
- Added restricted read-only follow-ups for task/focus time questions; show the
  interpretation. These are rules, not a general conversational model. Added
  tomorrow tasks, daily focus and calendar-week focus; unsupported dates request
  clarification. Distinguish partial, missed and unlogged habit records.
- An assistant edit can be undone after remount if its persisted undo entry is
  available and the row still matches. This does not make task-list creation
  undoable, or put undo entries into backup v4. The creation preview says so.
  Multiple explicit writes are rejected; medical keyword routing is narrow.
- Fixed a transient gap where a new history item disappeared between a DB write
  and the live query updating. The model panel now discloses its failed Persian
  quality evaluation. No model or free-form model-to-tool bridge was added.
- New research-only workflow screens the 178 MB GPT-2 GGUF at pinned revision
  `8303602d6c9ecddc344b40f2b8af889b0819f782`, SHA-256
  `efda96f5e97ea8b6901cdbe1692b4787ecc2c146c16dbed6e534711097c4c3c0`.
  Its GGUF metadata names GPT-2, English, and MIT; repo rights/training and
  quality are not independently established. Plain-completion CPU screening is
  not an Android compatibility, Persian quality, or licence acceptance test.
  Candidate is not shipped. See `ASSISTANT_ENGINEERING.md` for boundaries.
- VersionCode 55 / 3.18.7-assistant-core-test is a test version only. Real phone,
  model, full backup, native timer authority and direct APK download remain open.
- A hidden or deleted row is removed from open candidate lists and its open
  preview is no longer confirmable when the live snapshot updates. The write
  transaction independently rejects stale or hidden rows.
- Before that final preview guard, the complete web suite passed 85 files / 494
  tests plus build, typecheck and lint. The preview guard and related assistant
  tests passed in targeted checks; a new complete run is in progress. Chromium
  browser checks exercised the updated assistant at 320, 390 and 768 CSS pixels.
- Final local web suite at `49fd774` passed: 85 files / 495 tests; build,
  typecheck and lint passed. Android model-free CI 46772834453 passed.
- The GPT-2 research screen 46772834539 completed all six synthetic questions
  on Linux, but its Persian responses were incoherent, repeated prompts, failed
  the arithmetic and data-unknown cases, and gave an unusable medical response.
  It is rejected under this screen and has not been bundled. Raw results are in
  `model-evaluation-domain/results-gpt2-46772834539.json`. Prompt style differs
  from the Android bridge; no broad conclusion about all prompts is implied.
  Duplicate legacy evaluation 46772834362 was cancelled; it would only retest
  models already rejected. Android model-bearing run 46772834615 passed. The
  test APK is 375,848,198 bytes, SHA-256
  `aaae10e7f4b855b5594284e8834b1830ecd52ff12ba708b6c313d94e7f8e7d14`.
  JNI was smoke-tested on Linux only; it still bundles the rejected Qwen model.
  It was not tested on an Android device or published as a direct download.

## Assistant batch reversal and another model screen

- Creating a task list now records the created snapshots in the same transaction
  as tasks and events. After a separate confirmation, reversal archives (does not
  delete) every task only if all snapshots are unchanged. A transaction checks
  saved active timer, recorded sessions and task dependencies; the UI checks its
  current linked timer. An archive generates ordinary individual undo records.
  Legacy lists lack a snapshot and cannot use this feature. Undo history is not
  included in backup v4 and can be pruned. A native/WebView or in-memory timer
  race is not fully solved; the feature does not delete the rows.
- Named task status is derived from the exact visible task; ambiguous or missing
  names ask for clarification. The language engine remains rules-based and has
  narrow coverage, not free-form intelligence.
- MiniCPM4-0.5B Q4_K_M screen 46851823798 ran ten synthetic cases using pinned
  model and CPU runtime. Its Persian answers were largely incoherent/repetitive,
  and the medical answer was unusable. Rejected, not bundled. Raw results:
  `model-evaluation-domain/results-minicpm-46851823798.json`. Linux process
  success is not Android quality, speed, RAM, safety or licence acceptance.
- Chromium browser check at 390px created two tasks, reloaded, previewed and
  confirmed batch archive; IndexedDB confirmed two retained archived rows.
  This is not a device, launcher or TalkBack test. VersionCode 56 /
  3.18.8-assistant-batch-test remains an experimental build.
- Final local suite on the stable sources: 85 files / 503 tests passed; build,
  typecheck and lint passed. Android CI for code commit `8e09400`: ordinary
  build run 46853985101 and model build run 46853985088 both passed. The model
  APK is 375,849,530 bytes, SHA-256
  `0e0c5430bde21e6b4d4bfcc5092ea9e072a64f94a325135ba239813feaadddad`;
  it still contains the previously rejected Qwen model. The JNI smoke test is
  Linux only, not Android. Neither APK was directly published; artifacts require
  GitHub Actions access. No device install or upgrade test was performed.

## Model-free assistant direction

At the user's request, the optional local-model UI, Android bridge, native
inference sources, model notices and model-build/research workflows were removed.
Historical evaluation results are retained only as records; no weights are in
this source tree. CI checks the assembled APK for GGUF/model runtime files.
The assistant remains an offline deterministic rule engine, not open-ended AI.
Its suggestion panel uses the visible snapshot, explains task dates/dependencies
and undated work, can surface a recorded habit pattern, and links to the relevant
screen without changing data. Hidden samples and missing dependencies are handled
conservatively. This is not a prediction or professional medical advice.
Earlier model APKs are unchanged; no remote files are deleted by this change.
- VersionCode 57 / `3.19.0-model-free-assistant`, code commit `f1179b4`:
  Android build and full CI passed in run 46858574779. APK inspected for GGUF,
  former engine library and model asset paths: none found. Size 16,964,661 bytes;
  SHA-256 `b4180146cc20a1651acc02e27b171a384207dd8e0bf920fb841b3ae9427bc1bd`.
  Artifact retrieved through an unreferenced temporary Git object and uploaded
  to the user's Dropbox; Dropbox content hash matched the locally computed hash.
  The temporary workflow was removed afterwards. Chromium checks at 320, 390
  and 768 CSS pixels found no horizontal overflow and the empty suggestion card
  appeared. Device installation, update and phone accessibility remain untested;
  public debug/test signing key remains unsuitable for production distribution.

## Measured UI/accessibility review

Reproducible Chromium/axe review for 10 sections, synthetic sample at three
viewport widths and empty state at 390 (40 per run). `DESIGN_AUDIT_FA.md`
records baseline, methodology, concrete unresolved issues and limitations;
`design-audit-evidence/` has raw JSON, not user data. The task list now has a
44px completion target and two-line titles; focus controls appear before the
presets, exposing start at tested viewport heights. Settings inputs/switches
were named, report semantics fixed, and empty/ habit headings corrected. After
recheck axe reported no definite violations in those states, but contrast and
other incomplete/manual checks remain and this is not a WCAG conformance claim.
Local 86 files / 500 tests, build, typecheck and lint passed. Browser start,
pause and task completion tested at 320 and 390; Android device not tested.
- Android 58 / `3.19.1-design-audit` CI run 46864738927 passed for code
  `21d882e`. Model-free APK verified 16,965,017 bytes, SHA-256
  `2a584bafc2fd692ea0f33fbf11f6f88a206b5b45ad8b00e8d7384225aa3105e0`;
  Dropbox content hash matched after upload. CI inspected the APK for the former
  model files. Device installation, upgrade and Android TalkBack are untested.
  The temporary transfer workflow was removed after use.

## Flagship visual/accessibility iteration (assistant, charts, scroll, touch)

- Reworked the assistant's recommendation area to lead with one concise action;
  rationale and additional suggestions are progressively disclosed.
- Added keyboard operation and descriptive values to the three interactive chart
  primitives; localized bar-chart axis digits.
- Refined shared card/hover/focus styling, optional entry motion, reduced-motion
  handling, scroll behavior, and 44px touch areas across habit heatmap cells,
  calendar controls, sound mixer, settings switches, and common actions.
- Final local Playwright/Chromium + axe run: 40 screen/viewport/data states,
  zero axe violations, zero horizontal document overflow. This is not a WCAG
  certification; 427 color-contrast results remain incomplete for human review.
- `npm test`: 86 files / 501 tests passed. Build, typecheck and lint passed.
  Build retains the pre-existing >500KB chunk warning and import warnings.
- Full manual audit, real device, TalkBack, and complete per-screen redesign remain
  outstanding; see `FLAGSHIP_REDESIGN_PROGRESS_FA.md`.
