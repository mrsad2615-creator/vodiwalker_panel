# Android parity recovery — evidence-system update

**Working branch:** `arena/c58cca3c-vodiwalker-panel`
**Original source commit:** `c38258c278c90efd13d26b108eb68a1ba3f61c16`
**Original QA run:** [51507137486](https://github.com/mrsad2615-creator/vodiwalker_panel/actions/runs/51507137486)
**Controlled rerun commit:** `e221b4a62d24f81182f234baa45dc5c932e7fac9`
**Controlled rerun:** [51510189253](https://github.com/mrsad2615-creator/vodiwalker_panel/actions/runs/51510189253) · paired metrics check `159191242663`
**Acceptance:** not granted. This document records tooling work and confirmed/unresolved findings, not parity completion.

## What the baseline annotations actually say

A machine-readable export of all 46 paired records is in [`android-parity-review-51507137486.json`](android-parity-review-51507137486.json). The check annotation summary had called these “26 unscaled pairs; 66 state, geometry, or inset blockers.” Inspecting the raw annotations shows the exact breakdown:

- **46/46 state fingerprints matched.** This only establishes equality of the serialized fixture fields; it does not prove that dynamic text or every feature state was frozen.
- **46/46 reported inset mismatches were capture-scope errors.** Both sides of these comparisons are app-content or floating-panel crops, not full device screenshots containing system bars. The native capture sidecar reported zero system-bar insets, so comparing that crop metadata with the fixture's 24dp/32dp viewport bars incorrectly created a blocker. This is not evidence that Android runtime insets are zero or wrong. Runtime insets remain a separate API 31 measurement via `DynovaApp.kt` `ViewCompat.getRootWindowInsets` and `tools/android-qa/verify-window-insets.py`.
- **26 pairs had equal raster dimensions** and received direct pixel metrics (the 13 English/Persian routes). Their metrics are descriptive; route visuals remain unaccepted and the measurements do not decide whether differences are defects.
- **20 panel pairs had different intrinsic dimensions** and were skipped by the old pixel comparator: all 10 scenes in Standard and all 10 in Titanium. These are real measured geometry discrepancies in the captures, but their cause and acceptability have **not** been established.
- **Timer is dynamic.** The captured state fingerprint does not freeze wall-clock/countdown text. Numerical image differences around a moving clock must be inspected as dynamic content, not silently masked or treated as pass.

## Controlled rerun and visual review

The revised pipeline ran on commit `e221b4a` in CI. It reprocessed all 46 pairs and published the machine-readable per-pair report at [`android-parity-review-e221b4a.json`](android-parity-review-e221b4a.json). Results: 26 equal-size direct pixel comparisons (the 13 route screens in English and Persian), 20 panel pairs with intrinsic size differences, 46 matching serialized state fingerprints, and **zero** crop-inset blockers. For each of the 20 differently sized panel pairs, the run now emits a no-resize, top-aligned/centered transparent overlay and an overlap-only heatmap; the distinct source dimensions remain an explicit geometry blocker. All 46 pairs have descriptive metrics, but the visuals remain unaccepted. Route MAE spans 11.26–37.35 (median 19.75) and global luma SSIM spans 0.077–0.783 (median 0.276); the panel common-overlap MAE spans 24.86–50.53 (median 39.10) and SSIM spans −0.084–0.319 (median 0.093). These scores have no acceptance threshold and are included only to prioritize visual investigation.

I inspected contact sheets of all 26 route pairs and all 20 Standard/Titanium panel pairs at the available GitHub annotation image resolution. The overview suggests broadly similar information hierarchy on many routes, but the contact-sheet scale is insufficient for typography, spacing, clipping, or control-hit-target acceptance. The panel pairs also visibly differ in sample-disclosure badges, styling, and content arrangement (notably Charging, Headphones, Focus/DND, Timer, and Volume HUD). These are **unresolved visual differences**, not automatically classified as defects or intentional platform adaptations; no technical equivalence evidence yet justifies them. Timer captures show differing elapsed/end-time details between instants, so dynamic text remains a separate review caveat.

The controlled run passed `preview-smoke`, native test-group checks, native reference-capture inventory, all-pair comparison self-tests, and `pre-apk-visual-review`. The evidence-quality gate test passed. `Require complete web parity before building Android` correctly failed because the 126 matrix fields are explicitly BLOCKED. The APK build and post-build emulator install were not run.

The old artifact CDN returned `EOF` when retrieving full ZIP artifacts in this sandbox. The linked run’s check annotations and image attachments remain available; native review images are 0.5× annotation previews. Their hashes and source-capture geometry are distinguished in the matrix; they are not substituted for full-resolution originals or treated as acceptance.

## Recovery changes in this branch

1. **Inset checks are now scoped correctly in paired-capture analysis.** Cropped route/panel images explicitly record system insets as not applicable to that image; they are no longer compared to full-screen inset expectations. The live API 31 window-inset probe remains independent and strict.
2. **Mismatched-size image pairs are no longer dropped.** The comparator retains original web/native images and emits a transparent common canvas, a 50/50 overlay, and an overlap-only heatmap. It top-aligns and horizontally centers images without scaling or warping, reports origins/overlap/extents, and retains a geometry blocker. Common-area pixel metrics cannot hide the separate size mismatch.
3. **Timer pairs are explicitly flagged for human review.** No countdown region is masked, normalized, or promoted to an acceptance verdict.
4. **Regression tests** cover exact metric answers, geometry-preserving canvas placement, all 46 inventory records, inset scope, and timer review metadata. The Android QA workflow runs the acceptance-gate unit tests and the all-pairs comparison test.
5. **The parity gate is fail-closed on evidence quality and cannot be opted out.** Free-form strings are not acceptable evidence. Structured records require a status, specific observation, existing source paths and literal component/function symbols, traceable test identifiers for implementation/interaction claims, and—for visual claims—hashed screenshot references, capture geometry/state, and a named visual inspection method/finding. For an accepted visual field, CI retrieves the linked Actions/check-run metadata and annotation bytes, confirms source commit provenance, reassembles the attached image, and verifies its SHA-256. `BLOCKED` and `FAIL` require concrete blockers; `JUSTIFIED DIFFERENCE` requires a technical justification and equivalence tests. The `device_test_candidate` dispatch input that previously skipped the gate was removed; the gate now runs unconditionally before APK build. It requires every field to be `PASS` or a justified difference and rejects the current all-BLOCKED matrix.
6. **Parent constraints are now captured for panel geometry diagnosis.** The Web capture records the panel target, its parent, and up to eight ancestor bounds/styles; the comparator requires those measurements for every panel and compares measured CSS target bounds with native semantic bounds converted by native density. It does not resize the images or apply an assumed inset correction.

## All 20 measured panel geometry discrepancies (pixels)

These values are from the original raw paired-metrics annotations and were reproduced by the controlled rerun. Web and native screenshots used the shared xhdpi fixture; neither the original nor revised comparator resized source images. The revised tool additionally emits an unscaled common-area overlay/heatmap for each row. Every row remains **UNRESOLVED** pending a product-level decision supported by measured parent constraints, code-level root-cause confirmation, and a justified correction or explicit usability-equivalence evidence. The captures are not density-scaled or transformed: Web metadata reports DPR 2 and `transform: none`; native reports density 2 and captures the `activity_panel_*` semantics bounds. Web Timer is 312 CSS px wide while Web Music is 369 CSS px; native panel bounds are fixed per engine in the capture (677 px Standard, 648 px Titanium). The native renderer derives expanded width from `maxAvailableWidth × expandedWidthFraction` in `DynovaIslandCapsule.kt`, while the Web `ExpandedPanelSlot` sets `width:100%` and its measured containing width varies by scene. The exact ancestor constraint causing that variation has not yet been isolated. This identifies a likely parent-constraint divergence, but does not prove whether the intended correction belongs in the native layout, the Web parity contract, or a platform usability justification; therefore the geometry remains blocked.

| Panel | Web | Native | Panel | Web | Native |
|---|---:|---:|---|---:|---:|
| Standard / CHARGING | 674×778 | 677×496 | Titanium / CHARGING | 674×778 | 648×546 |
| Standard / FLASHLIGHT | 594×712 | 677×584 | Titanium / FLASHLIGHT | 594×712 | 648×634 |
| Standard / FOCUS_DND | 594×538 | 677×526 | Titanium / FOCUS_DND | 594×538 | 648×576 |
| Standard / HEADPHONES | 676×418 | 677×394 | Titanium / HEADPHONES | 676×418 | 648×444 |
| Standard / INCOMING_CALL | 690×394 | 677×424 | Titanium / INCOMING_CALL | 690×394 | 648×474 |
| Standard / MUSIC | 740×944 | 677×792 | Titanium / MUSIC | 740×944 | 648×792 |
| Standard / NOTIFICATION | 722×544 | 677×546 | Titanium / NOTIFICATION | 722×544 | 648×596 |
| Standard / RINGER_SILENT | 626×456 | 677×578 | Titanium / RINGER_SILENT | 626×456 | 648×628 |
| Standard / TIMER | 626×810 | 677×776 | Titanium / TIMER | 626×810 | 648×792 |
| Standard / VOLUME_HUD | 618×712 | 677×458 | Titanium / VOLUME_HUD | 618×712 | 648×508 |

## Evidence matrix status

`docs/android-parity-status.json` now contains structured source/test/capture references for all 42 records and all 126 categories. Every field is explicitly `BLOCKED`, with record-specific evidence, a concrete gap, and (for visuals) hashed run attachments plus source and delivered-image geometry. The route and panel records identify actual dispatch/render symbols and tests; cross-cutting entries cite the bounded native tests that exist and state exactly what they do not prove. All references are validated by the gate against repository paths and literal source/test identifiers.

These BLOCKED entries are not parity acceptance. The strengthened gate intentionally continues to fail until each category is upgraded using new, complete evidence. No field is marked PASS or JUSTIFIED DIFFERENCE, and this change does not claim all implementation, interaction, or visual work is complete.

## Reproduction

```sh
python3 tools/android-qa/test_parity_gate.py
python3 tools/android-qa/test_parity_metrics.py
python3 tools/android-qa/test_pair_parity_review.py
python3 tools/android-qa/parity-gate.py
```

The first three commands validate the evidence rules and comparison machinery. The final command is expected to fail with 126 explicitly BLOCKED fields; all record paths, source symbols, test identifiers, and visual attachment references validate. That failure is the intended safety behavior, not a regression to work around.

## Latest CI on the evidence-gate commit

On `6c6d50435ce7b3c828996db30bcb6acfa873b102`, [Android and Preview QA run 51512128161](https://github.com/mrsad2615-creator/vodiwalker_panel/actions/runs/51512128161) completed with an expected overall failure at **Require complete web parity before building Android**. The native regression suite, required-group verification, native capture inventory, evidence-quality gate tests, and preview smoke all passed; the `pre-apk-visual-review` job succeeded. All 46 paired outputs were published as neutral review annotations (26 same-size full-frame comparisons, 20 unscaled geometry-mismatch/common-area reviews, and 20 geometry blockers); no visual acceptance verdict was made. The APK build, signing/checksum step, and API 31 emulator exercise were skipped because the parity gate correctly rejected the 126 BLOCKED fields. The run retained its native, web, and paired review artifacts, including `dynova-paired-parity-review` (about 85.8 MB); no APK artifact exists.

The separate [Code security analysis run 51512128162](https://github.com/mrsad2615-creator/vodiwalker_panel/actions/runs/51512128162) succeeded. Thus CI confirms the guardrail, regression suite, preview, evidence-quality checks, and security analysis, but does **not** establish full parity, a built APK, API 31 install/runtime success, or physical-device behavior. The native workflow job log ZIP could not be fetched from this sandbox (GitHub log endpoint returned EOF); step conclusions, check annotations, artifact metadata, and run links are available through GitHub API.
