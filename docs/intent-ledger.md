# DYNOVA decision ledger

## Confirmed scope and constraints
- Web first: the active preview is `dynova-preview-legacy.html` served at `/` by `tools/serve_preview.py`. `/redesign` is separate. Transfer the approved web work to Android afterward; do not treat web tests as native validation.
- Latest Titanium request supersedes the previous redesign scope: change only the web island palette from colorful to dark/graphite/silver. Preserve existing layouts, graphics, motion, and controls. Do not change Android for this pass.
- Respect activity eligibility, privacy, Titanium motion and lighting policies, reduced motion and battery saving. No fake progress, signal quality, audio response, or hardware capabilities. Label simulated system behavior.
- Prioritize quality over speed. Ask only material questions; avoid repeated checkpoints for ordinary decisions. Public release, destructive actions and permission changes need specific authority.

## Corrections and prevention checks
- Background recolors, borders and generic overlays were repeatedly rejected as substitutes for a full redesign. Verify composition, information hierarchy, interaction and state-driven motion per scene, not just a new CSS selector per activity.
- The user asked for all Titanium activities together. Track the full coverage matrix: music, call, timer/stopwatch, battery, volume, focus, ringer, flashlight, notifications and connectivity. Report omissions instead of calling a subset complete.
- User asked to see web first. Do not move an unverified web design to Android as if approved. Do not claim an Android APK is verified without actual build and relevant runtime evidence.

## Evidence and open work
- `tools/parity/check-titanium-scenes.mjs` checks scenario-to-scene wiring, not rendered visual quality. `tools/parity/check-activity-hub.mjs` checks selected hub interactions. Rerun before reporting current status.
- Browser mobile visual quality and full interaction coverage remain unverified. Native QA run `50184325095` failed in the regression suite; check later run results directly before reporting a current APK status.
- Next acceptance gate: inspect the actual Titanium scenes at narrow and wider viewport widths, verify controls and policy toggles, and record what is still missing before Android transfer.

- Latest clarification: “طراحی گرافیک باید مثل جزیره اصلی باشه” means Titanium web uses the standard activity renderers, not its own artwork. Keep the dark Titanium palette and existing engine policies. `check-titanium-scenes.mjs` now compares component structure across all ten scenarios, excluding the existing Titanium-only Movie shell control.

- Intent protocol: preserve corrections as project-level rules. “Think bigger” in the graphics task means improve the actual shared island scenes and their state-driven motion, not replace that deliverable with a gallery, generic overlays, or a partial rollout reported as complete. Apply that check before claiming progress toward graphical acceptance.

## Ten-island mission update (2026-12-21)
- Confirmed user scope: autonomous pass across all ten islands, policies, interactions, integration and QA; no intermediate approval checkpoints; quality over speed. Keep this as a single mission but report evidence-based partial status where platform/device validation is unavailable.
- Refactored the single LUNA/Shigure stage, rig, and frame assets into the `overlay` module so the expanded Music island and Presentation screens share one implementation. Added the stage after Music metadata, bounded scrolling, and regression checks. Fixed simulated timer elapsed/remainder behavior, added the timer gauge/three metrics, improved Call button order/size, always-visible Notification app identity, and violet Reply style.
- DND correction: the old island button called the app-only `FOCUS_MODE` setting despite saying “Do Not Disturb.” It now uses `NotificationManager` special access, stores/restores only the filter value it changes, offers a user-context route to policy settings, and refuses to override external DND changes. Ringer write refusal is surfaced. A2DP profile proxy no-op was removed; codec/latency remain unknown instead of being represented as available.
- The workspace has no Java, so local Android Gradle tests/build cannot run. Latest QA run `51204768941` on `2eaa04c` passed native regressions, required-group checks, native capture inventory, browser preview, and paired-render/review-thumbnail generation. The CI now caches Robolectric artifacts and retries once only for the specific SDK artifact retrieval assertion. The acceptance parity gate blocked APK build because evidence is missing for all 13 routes, 20 Standard/Titanium panels, and 9 cross-cutting cases; API 31 install/exercise was consequently skipped.
- Fresh paired artifact `17608839928` (native `17609571688`, web `17607534286`) was generated, but earlier download via Actions artifact CDN returned EOF. Treat this only as a transfer failure; it is not manual visual approval. Native review-image generation/publishing is capture evidence, not parity acceptance.
- Detailed current coverage, platform limits, and CI evidence are in `DYNOVA/dynova/docs/ten-island-implementation-audit.md`. Ten-island visual acceptance and hardware/device acceptance remain unverified; next work is to inspect the paired files via a successful transfer, record evidence honestly, and test on physical hardware where applicable.
