# DYNOVA Android parity audit — commit `9188f1f`

## Executive result

This is an evidence audit, not a parity sign-off. The Android/web implementation audit is **incomplete**: the 42 requirement records in `android-parity-status.json` remain unaccepted, the parity gate still fails, the APK build and API 31 install remain skipped, and no device/release approval is claimed.

No product UI behavior or styling was changed in the commits covered here. The code changes correct the review pipeline so it can expose metrics despite the artifact-download restriction, and correct the pixel-metric implementation itself.

## Evidence sources and retrieval

CI run: [51378990299](https://github.com/mrsad2615-creator/vodiwalker_panel/actions/runs/51378990299), head `9188f1f7aaaf8607eb9453ed3608086bd0b7525d`.

| Evidence | Check run | Outcome |
| --- | ---: | --- |
| Web references | `158749158238` | 46 attached image renders (13 routes × 2 locales + 20 panels) |
| Native renders | `158749227034` | 46 attached review renders; route images are half-scale API copies, panel captures are also scaled for review |
| Pair metrics | `158749268036` | 46 pair records; descriptive metrics for 26 same-size route pairs; 20 panel geometry blockers |
| Pair overlays | `158749319414` | 26 overlays, route pairs only |
| Pair heatmaps | `158749364420` | 26 heatmaps, route pairs only |

The 75,020,242-byte `dynova-paired-parity-review` artifact from run `51319246823` was not downloadable from this environment: `gh api .../zip` returned EOF while following GitHub's redirect to the Actions-results blob host. That host is outside the sandbox's outbound allowlist. This did not get treated as a successful archive download. Instead, the existing screenshot annotations were reconstructed from their chunked GitHub check annotations and reviewed. Subsequent workflow commits publish compact per-pair metrics and expose overlays/heatmaps through check annotations, while retaining the full artifact as the canonical evidence bundle.

## Visual review findings

The English and Persian route screenshots, their overlays, and their heatmaps were reviewed. There are visible widespread layout, typography, spacing and surface differences; the overlays show doubled/misaligned content across multiple screens. This is not a visual acceptance. The strongest descriptive route outliers are Notifications, Music, Activity Hub, Profiles and Appearance; specific bilingual route averages are in the table below.

All 20 Standard/Titanium panel screenshots were also reviewed side by side. Their direct comparisons could not produce overlays or pixel metrics because the captured rectangles do not have equal dimensions. The screenshot inventory is complete, but the comparison geometry is not.

### Route pair metrics

All 26 route images are 786×1634 px and share matching recorded state IDs. Values below average the English and Persian captures per route. These are descriptive measurements only, with no acceptance threshold. `MAE` is mean absolute RGB error on 0–255; `changed` is the pixel fraction with a channel difference above 16; `SSIM` is global grayscale SSIM.

| Route | MAE | Changed fraction | Global SSIM |
| --- | ---: | ---: | ---: |
| Activities | 11.6010 | 0.1253 | 0.4567 |
| Activity Hub | 20.0647 | 0.1897 | 0.1190 |
| Appearance | 22.5388 | 0.1848 | 0.2435 |
| Customization | 22.0334 | 0.1765 | 0.3933 |
| Dashboard | 17.8994 | 0.2224 | 0.4505 |
| Diagnostics | 14.4654 | 0.1723 | 0.3248 |
| Legacy Additions | 12.5566 | 0.0956 | 0.4592 |
| Music | 30.2797 | 0.3627 | 0.1803 |
| Notifications | 36.6961 | 0.3965 | 0.1454 |
| Permissions | 12.5684 | 0.1295 | 0.7472 |
| Profiles | 23.9176 | 0.2277 | 0.1343 |
| Settings | 12.6620 | 0.1358 | 0.3808 |
| Titanium | 19.7448 | 0.1380 | 0.2216 |

### Panel capture dimensions

Dimensions are the original image sizes from the unscaled comparison report. No resize or registration was applied. Every listed mismatch correctly prevented a direct pixel comparison.

| Scene | Standard web | Standard native | Titanium web | Titanium native |
| --- | ---: | ---: | ---: | ---: |
| Charging | 674×778 | 677×496 | 674×778 | 648×546 |
| Flashlight | 594×712 | 677×584 | 594×712 | 648×634 |
| Focus / DND | 594×538 | 677×526 | 594×538 | 648×576 |
| Headphones | 676×418 | 677×394 | 676×418 | 648×444 |
| Incoming Call | 690×394 | 677×424 | 690×394 | 648×474 |
| Music | 740×944 | 677×792 | 740×944 | 648×792 |
| Notification | 722×544 | 677×546 | 722×544 | 648×596 |
| Ringer Silent | 626×456 | 677×578 | 626×456 | 648×628 |
| Timer | 626×810 | 677×656 | 626×810 | 648×706 |
| Volume HUD | 618×712 | 677×458 | 618×712 | 648×508 |

## Metric correction

The prior pairing implementation used Pillow's concatenated three-channel histogram as if it were one 256-bin histogram. That produced invalid MAE/PSNR values (including MAE above 255 and negative PSNR) in the earlier review run; those values are **discarded** and must not be cited. Commit `9188f1f` fixes the histogram aggregation and adds three known-answer tests (uniform color difference, identical captures, and rejecting unequal dimensions). The `Verify pixel-metric known answers` CI step passed before the table above was produced.

## System insets and capture environment

A follow-up geometry-instrumentation run (`c84dac4`, [CI run 51441467282](https://github.com/mrsad2615-creator/vodiwalker_panel/actions/runs/51441467282), metrics check `158961882289`) exposed the complete native sidecar fields in the comparison annotations. All 46 captures report `systemInsetsAvailable: true`, but the measured system-bars, status-bars and navigation-bars insets are **0 px** on every render; the shared xhdpi fixture expects top/bottom system insets of 48/64 px. The issue is therefore not missing metadata: the Robolectric Compose host is a content-only 393×817dp root and does not model the fixture's full-window system bars. These renders cannot prove real API 31 inset behavior. The route bitmap dimensions match 786×1634 px, but that is not a substitute for a full-window emulator/device inset check.

The same instrumentation confirms panel capture positions and densities. Web bounds are measured in CSS px at 1 CSS px per dp, DPR 2; native panel bounds come from `captureBoundsPx` at density 2. The image-size mismatches in the table above are real captured-bound differences; no resampling was applied. This gives actionable evidence for diagnosis without changing capture bounds to force a match.

## CI and requirements status

- `preview-smoke`: passed.
- Native regression suite and required test-group summary: passed on the rerun after the first attempt encountered Robolectric Maven artifact-fetch failures (`MavenArtifactFetcher.java:129`).
- Native full-reference capture inventory: passed on that rerun.
- Paired-review job and metric known-answer tests: passed; this means evidence generation completed, **not** that parity passed.
- Parity gate: failed because 126 acceptance evidence fields across the 42 requirements remain unpopulated.
- APK build, signature/checksum verification and API 31 install/smoke: skipped by the existing gate.
- `docs/android-parity-status.json` remains intentionally unchanged and blank; no requirement was marked complete based on a screenshot or source path alone.

## Before/after summary

- **Before this audit:** the visual-review artifact existed but its CDN download failed in this sandbox; check annotations exposed screenshots only, and metric publication was not independently known-answer tested.
- **After the tooling changes:** web/native screenshots, descriptive pair records, route overlays/heatmaps and capture-geometry sidecars are available through check annotations; the pixel metric code has known-answer tests. The audit identifies 26 measurable route pairs, 20 panel geometry mismatches, and all 46 Robolectric captures reporting zero system-bar insets against the fixture's non-zero expectation.
- **Product parity:** no UI fix has yet been applied, so there is no product-level before/after improvement to claim.

## Remaining blockers

1. Review and correct native route visual mismatches, then repeat bilingual paired captures and human visual acceptance.
2. Align native and web panel capture/component bounds without resizing captures or weakening the fixture; investigate all 20 panel dimensions above, then produce unscaled comparisons and review their overlays/heatmaps.
3. Obtain actual system-inset/device evidence from API 31 rather than inferring it from Robolectric.
4. Audit and document actual implementation and interaction coverage for all 13 routes, 20 panels and 9 cross-cutting requirements; preserve all 42 acceptance records as incomplete until evidence and review exist.
5. Re-run the strict gate, build/sign/checksum the APK, and install/smoke it on API 31 only after the accepted evidence makes the gate pass.
