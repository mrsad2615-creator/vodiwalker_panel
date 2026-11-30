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
