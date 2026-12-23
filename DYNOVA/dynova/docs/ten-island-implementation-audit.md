# Ten-island implementation audit

**Branch:** `arena/c58cca3c-vodiwalker-panel`
**Reference:** `dynova-preview-legacy.html` (current approved web island reference)
**Evidence cutoff:** latest QA run is `51204768941` on commit `2eaa04c`; native regression/capture inventory, browser preview, and paired-render generation passed. The deliberate parity gate still blocks APK build because acceptance evidence remains unrecorded.

This document deliberately separates implementation from verification. A rendered panel, a source-level check, a passing unit test, an emulator run, a device run, and a web/native pixel comparison are different kinds of evidence.

## Current per-island assessment

| Island | Current implementation / change in this pass | Status |
|---|---|---|
| Music | Standard and Titanium share the same native Music renderer. The page's existing LUNA/Shigure stage, jointed rig, source frame crops, reduced-motion/lifecycle gating and duet geometry have been moved to the lower-level `overlay` module and reused inside expanded Music after the media header. The panel now scrolls within its bounded height so the stage does not force controls out of reach. Session/transport/seek/volume use the MediaSession/AudioManager paths; unsupported cue functions remain visibly inactive rather than pretending to work. | **IMPLEMENTED — VERIFICATION PENDING** |
| Timer | Replaced the five-bar decorative spine in the expanded panel with a circular countdown/stopwatch gauge and three labeled values. Fixed test-simulation time: it now anchors to elapsed realtime, counts down for countdown mode, counts up for stopwatch mode, and correctly freezes/resumes/adds one minute. Production timing remains owned by `TimerStateMachine` and the persisted timer engine. Added UI coverage for the gauge and sample controls. | **IMPLEMENTED — VERIFICATION PENDING** |
| Notification | App identity is always shown above the notification title. Reply is visibly violet. Existing inline reply/action/OTP paths remain capability- and privacy-gated; simulated OTP does not write to clipboard. Reply availability still depends on a real notification `RemoteInput` and notification-listener access. | **IMPLEMENTED — VERIFICATION PENDING** |
| Charging | Preserves actual battery percentage/charging state/temperature and reported power; three instrument cells now label estimated power, temperature, and plug source, and unknown values remain `—`. A ten-cell gauge visualizes the reported battery percentage. | **IMPLEMENTED — VERIFICATION PENDING** |
| Volume | Existing panel controls media stream volume through `AudioManager`; output action opens Android's output switcher when the platform supports it. Volume percentage originates from the system broadcast/stream query. The latest changes did not alter this path. | **IMPLEMENTED — VERIFICATION PENDING** |
| Call | Incoming-call controls are now full-width, equal actions in preview order (Decline then Answer); existing capability gates and failure feedback remain. Added a UI test for ordering and simulated Answer state. Real call acceptance/end remains subject to Android telephony role/permission and carrier/OEM behavior; failures are not represented as success. | **IMPLEMENTED — VERIFICATION PENDING** |
| Headphones | Actual audio route/name and optional reported battery are displayed. The prior implementation opened an asynchronous A2DP profile proxy but could not read codec/latency from it; that no-op proxy request was removed. Codec/latency stay unknown (`—`) because reliable values are not provided to ordinary apps by public Android APIs. | **PARTIALLY IMPLEMENTED** |
| Flashlight | Torch action uses Android `CameraManager` through the quick-action path; hardware availability gates the action. Beam-level selection is explicitly labeled visual-only because public torch APIs do not provide a reliable multi-level control. | **IMPLEMENTED — VERIFICATION PENDING** |
| Focus / DND | DND now calls `NotificationManager.setInterruptionFilter` only with Notification Policy Access. A user tap without access explains the requirement and opens Android's policy-access settings. DYNOVA stores the prior filter only when it changes ALL → Priority and restores it only while the current filter is still DYNOVA's Priority mode; an external user change is not overwritten. The separate in-app `focusModeEnabled` policy remains distinct. Added a denied-access regression test. | **IMPLEMENTED — VERIFICATION PENDING** |
| Ringer | Three-position selection calls the absolute `AudioManager` ringer API. A rejected operation now produces an explicit user message and does not optimistically change selected state. Android may require Notification Policy Access for Silent. | **IMPLEMENTED — VERIFICATION PENDING** |

## Permission and policy audit (source review)

- `INTERNET` and `ACCESS_NETWORK_STATE` are removed in the app manifest merge; no network permission is requested for these features.
- Overlay drawing uses `SYSTEM_ALERT_WINDOW` and the system overlay settings flow; it is not a runtime permission dialog.
- The accessibility overlay service has `BIND_ACCESSIBILITY_SERVICE`, requests no accessibility events, cannot retrieve window content, cannot inject gestures, and cannot filter keys. It is not used as a workaround for unavailable system APIs.
- The notification listener is guarded by `BIND_NOTIFICATION_LISTENER_SERVICE`; notification actions/reply are only available when a notification actually carries the corresponding action/RemoteInput. OTP preview content is simulated and never copied.
- `POST_NOTIFICATIONS` is a runtime permission on Android 13+ and is requested by the app flow; `RECEIVE_BOOT_COMPLETED` supports restoring a user-enabled overlay.
- `READ_PHONE_STATE` and `ANSWER_PHONE_CALLS` are declared only for optional call event/action support. The call UI honors per-call capabilities and reports action failure.
- `BLUETOOTH_CONNECT` is optional on Android 12+ and gated by platform permission state. Devices without Bluetooth/flash hardware remain installable (`uses-feature required=false`). Codec, latency, and accessory battery are not guessed.
- DND policy access is special system access, not a manifest runtime permission. It is requested only after a user invokes Start/End focus, with explanation and a route to the system access screen. DYNOVA does not overwrite an externally changed DND filter.
- Ringer silent-mode writes can be rejected by Android/OEM policy; the UI now reports that refusal instead of claiming success.
- The floating overlay service is non-exported and declares the Android special-use foreground-service type/subtype. The notification listener and accessibility services use their corresponding system bind permissions. Boot receiver handles boot/package-replaced actions.
- Full permission grant/deny/revoke lifecycle and real OEM Settings screens have not been re-exercised on a physical device in this change set.

## Interaction inventory highlights and explicit limits

- **Music:** play/pause, previous/next, seek, session selection, media volume and app-open use system/media capability paths. Loop/EQ/quantize are real local state or supported transport actions. WAV export and trim are not implemented as island actions; these controls remain inactive rather than receiving no-op callbacks.
- **Timer:** production Pause/Resume, +1 minute and Stop route to the timer engine; simulation state is explicitly local and now uses elapsed realtime correctly.
- **Notification:** Reply uses native RemoteInput; action chips dispatch the notification's actual PendingIntent; dismissal/open use the notification engine. Content and OTP are privacy-gated.
- **Volume:** slider writes STREAM_MUSIC volume; output switcher delegates to Android. It is not a decorative route selector.
- **Call:** controls require model capability and do not optimistically transition real calls. The simulated preview is marked as simulation.
- **Headphones:** there is no app-owned Bluetooth device switch in this panel; it reports the currently routed device only. Codec/latency are unavailable.
- **Flashlight:** low/mid/high is explicitly visual only; only on/off is a hardware operation.
- **Focus:** app notification suppression and Android DND are separate policies. The island Start/End action controls system DND with explicit special access; app-only focus remains available from settings/quick actions.
- **Ringer:** all three positions attempt the real absolute system state and retain reported state on refusal.

## Verification evidence and blockers

- Latest QA run [`51204768941`](https://github.com/mrsad2615-creator/vodiwalker_panel/actions/runs/51204768941) on `2eaa04c` passed the native regression suite, required-native-test-group check, native capture inventory, browser preview, paired-render generation/upload, and all review-thumbnail jobs. The Music stage, timer gauge/sample semantics, call order/state, and denied-DND-access checks ran in the successful suite. The workflow now caches Robolectric artifacts and retries once only when the specific `MavenArtifactFetcher.java:129` retrieval failure occurs; an earlier run had five such transient failures.
- APK build did **not** run: `Require complete web parity before building Android` intentionally failed the repository's acceptance gate. `python3 tools/android-qa/parity-gate.py` lists all 13 route records, all 20 Standard/Titanium island-panel records, and all 9 cross-cutting records as missing implementation/interaction/visual acceptance evidence. This is an acceptance-evidence blocker, not a Kotlin/Gradle build failure.
- Fresh paired artifact ID `17608839928` (native captures `17609571688`, web captures `17607534286`) was produced. Earlier local download attempts with `gh run download` returned `EOF`; visual assets therefore could not be manually inspected in this workspace. Treat as transfer limitation, not evidence that visual comparison passed or failed.
- Run [`51201749903`](https://github.com/mrsad2615-creator/vodiwalker_panel/actions/runs/51201749903) successfully rendered and published native review images; this is capture generation, not human visual approval or parity acceptance.
- Local Android Gradle remains unavailable because this sandbox has no Java. CI supplied execution evidence for unit/UI regression tests; the APK build and API 31 install/exercise were gated off.
- No physical Android device, hardware Bluetooth/torch/ringer, real notification RemoteInput, real call, background/reboot, or OEM permission transition has been tested. No manual pixel-difference score, physical-device performance measurement, or visual parity pass is claimed.

## Current acceptance summary

All ten activity routes have an existing native renderer. This change improves selected parity and real behavior, and CI generated fresh paired screenshots, but the ten-island visual acceptance gate is **not passed**: artifact CDN EOF prevented manual inspection, and the gate has no recorded implementation/interaction/visual acceptance evidence for the routes, panels, or cross-cutting cases. Android APK build and API 31 exercise were gated off. Do not upgrade island statuses until the pair is inspected and the evidence matrix is honestly completed; hardware/OEM claims remain pending physical-device testing.
