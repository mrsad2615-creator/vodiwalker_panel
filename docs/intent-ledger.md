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
