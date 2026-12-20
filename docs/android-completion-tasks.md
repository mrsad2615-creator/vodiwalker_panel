# DYNOVA Android completion tasks

One deliverable: the complete native app. Small commits are for verification, not partial APK deliveries. Keep the packaging gate closed until the agreed acceptance evidence is recorded.

1. **Scope and reachability — verified structurally.** All 13 web routes are reachable in the native app in Persian and English; ten native panel scenarios render in each island. Preserve unrelated native routes and preferences.
2. **Visual comparison — in progress.** Capture web and native states with matching inventory names; review Home/Hub, then the 11 other routes and 20 panels. Record issues per view (content hierarchy, sizing, visual states, clipping, motion); fix and re-capture. Neither existence nor an image checksum is visual approval.
3. **Interaction parity — in progress.** Test live versus sample isolation and the details of presets, timer lifecycle, playback, notification actions, call controls, accessory facts, focus/ringer, and flashlight. For Settings, cover preference write/read round trips and both island policies. Confirm Home Movie and panel Movie remain independent and the panel hold cancels early on release or drag.
4. **Device and performance acceptance — open.** Verify real permission denial/return, hardware integrations, startup and frame pacing, background work and saver/reduced-motion behavior. Separate user-independent CI evidence from checks that need physical devices.
5. **Build and deliver — intentionally blocked.** Complete the [acceptance inventory](android-parity-status.json); do not substitute links to old builds or mark a row accepted solely from navigation. Compile, test, install, verify signature and produce the new APK on this branch. No public release.

Latest evidence: run `50672169079` passed native regression and browser checks and generated both sets of 46 named captures. Next checkpoint: compare Home and Activity Hub actionable states, file concrete differences, implement and verify before visual acceptance. Both sets are snapshots, not a verdict; package gate remained closed.
