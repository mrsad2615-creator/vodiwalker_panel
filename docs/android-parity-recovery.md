# Android parity recovery — evidence-system update

**Working branch:** `arena/c58cca3c-vodiwalker-panel`
**Baseline commit:** `c38258c278c90efd13d26b108eb68a1ba3f61c16`
**Baseline QA run:** [51507137486](https://github.com/mrsad2615-creator/vodiwalker_panel/actions/runs/51507137486)
**Baseline paired-metrics check:** `159181556382`
**Acceptance:** not granted. This document records tooling work and confirmed/unresolved findings, not parity completion.

## What the baseline annotations actually say

A machine-readable export of all 46 paired records is in [`android-parity-review-51507137486.json`](android-parity-review-51507137486.json). The check annotation summary had called these “26 unscaled pairs; 66 state, geometry, or inset blockers.” Inspecting the raw annotations shows the exact breakdown:

- **46/46 state fingerprints matched.** This only establishes equality of the serialized fixture fields; it does not prove that dynamic text or every feature state was frozen.
- **46/46 reported inset mismatches were capture-scope errors.** Both sides of these comparisons are app-content or floating-panel crops, not full device screenshots containing system bars. The native capture sidecar reported zero system-bar insets, so comparing that crop metadata with the fixture's 24dp/32dp viewport bars incorrectly created a blocker. This is not evidence that Android runtime insets are zero or wrong. Runtime insets remain a separate API 31 measurement via `DynovaApp.kt` `ViewCompat.getRootWindowInsets` and `tools/android-qa/verify-window-insets.py`.
- **26 pairs had equal raster dimensions** and received direct pixel metrics (the 13 English/Persian routes). Their metrics are descriptive; route visuals remain unaccepted and the measurements do not decide whether differences are defects.
- **20 panel pairs had different intrinsic dimensions** and were skipped by the old pixel comparator: all 10 scenes in Standard and all 10 in Titanium. These are real measured geometry discrepancies in the captures, but their cause and acceptability have **not** been established.
- **Timer is dynamic.** The captured state fingerprint does not freeze wall-clock/countdown text. Numerical image differences around a moving clock must be inspected as dynamic content, not silently masked or treated as pass.

The old artifact CDN returned `EOF` when retrieving full ZIP artifacts in this sandbox. The metrics annotations remain available from the linked run; their attached visual review thumbnails are scaled for annotation delivery and are not substituted for original captures.

## Recovery changes in this branch

1. **Inset checks are now scoped correctly in paired-capture analysis.** Cropped route/panel images explicitly record system insets as not applicable to that image; they are no longer compared to full-screen inset expectations. The live API 31 window-inset probe remains independent and strict.
2. **Mismatched-size image pairs are no longer dropped.** The comparator retains original web/native images and emits a transparent common canvas, a 50/50 overlay, and an overlap-only heatmap. It top-aligns and horizontally centers images without scaling or warping, reports origins/overlap/extents, and retains a geometry blocker. Common-area pixel metrics cannot hide the separate size mismatch.
3. **Timer pairs are explicitly flagged for human review.** No countdown region is masked, normalized, or promoted to an acceptance verdict.
4. **Regression tests** cover exact metric answers, geometry-preserving canvas placement, all 46 inventory records, inset scope, and timer review metadata. The Android QA workflow runs the acceptance-gate unit tests and the all-pairs comparison test.
5. **The parity gate is fail-closed on evidence quality.** Free-form strings are not acceptable evidence. Structured records require a status, specific observation, existing source paths, traceable test identifiers for implementation/interaction claims, and—for visual claims—hashed screenshot references, capture geometry/state, and a named visual inspection method/finding. `BLOCKED` and `FAIL` require concrete blockers; `JUSTIFIED DIFFERENCE` requires a technical justification and equivalence tests. The gate still requires every field to be `PASS` or a justified difference and rejects the present empty matrix.

## All 20 measured panel geometry discrepancies (pixels)

These values are from the raw paired-metrics annotations for the baseline run. Web and native screenshots used the same shared xhdpi fixture; no resizing was done by the old comparator. Every row remains **UNRESOLVED** pending a controlled fresh capture and code-level diagnosis.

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

`docs/android-parity-status.json` still has 42 empty records and therefore 126 unaccepted evidence fields. No entry was populated with a generic claim or marked accepted. The strengthened gate deliberately continues to fail until each record has real, category-specific evidence; this commit does not claim all implementation, interaction, or visual work is complete.

## Reproduction

```sh
python3 tools/android-qa/test_parity_gate.py
python3 tools/android-qa/test_parity_metrics.py
python3 tools/android-qa/test_pair_parity_review.py
python3 tools/android-qa/parity-gate.py
```

The first three commands validate the new evidence rules and comparison machinery. The final command is expected to fail against the current empty matrix; that is the intended safety behavior, not a regression to work around.
