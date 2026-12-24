# Timer panel geometry investigation

**Status:** width root cause identified and code correction prepared; recapture and Android execution remain blocked in this workspace. The Timer visual field remains `BLOCKED` until a controlled capture demonstrates the result and an independent reviewer accepts it.

## Evidence inspected

The best available geometry sidecar is from the unscaled CI comparison recorded in [`android-parity-review-e221b4a.json`](android-parity-review-e221b4a.json), source commit `e221b4a62d24f81182f234baa45dc5c932e7fac9`, QA run [51510189253](https://github.com/mrsad2615-creator/vodiwalker_panel/actions/runs/51510189253). The paired fixture is 393dp wide at density 2, with 1 CSS px per dp in Web and no capture transform. Its Timer measurements are:

| Measurement | Web reference | Native capture | Difference |
|---|---:|---:|---:|
| Timer target width | 312 CSS px | 677 physical px / 2 = 338.5dp | Native +26.5dp |
| Timer target height | 403.328 CSS px | 776 physical px / 2 = 388dp | Native −15.328dp |
| Capture raster | 626×810 px | 677×776 px | −51×+34 px (Web − Native) |

The Web sidecar reports the target's `offsetWidth` as 312 CSS px and `transform: none`; the native sidecar reports density 2 and bounds `(left=52, top=0, right=729, bottom=776)`. Both are panel crops, so system insets are not part of this comparison. There is no evidence that viewport scale, density, insets, or position caused the Timer width discrepancy.

## Width root cause

At this fixture's 393dp display width, `IslandPlacementEngine.computePlacement` computes the safe width as `393 − 12 − 12 = 369dp`. The old `DynovaIslandCapsule` width formula instead took `maxAvailableWidth × expandedWidthFraction` for every activity. In the captured regression fixture, `SharedIslandPanelMatrixTests` supplied a hard-coded 360dp maximum and the default fraction was 0.94, yielding `360 × 0.94 = 338.4dp` (rounds to the observed 677px at xhdpi). That is a universal-width policy, not the Timer's measured 312 CSS px content width. In production the safe width is 369dp; applying 0.94 to that already-inset value would still apply margins twice and produce about 346.9dp.

The correction in `ExpandedPanelWidthPolicy.kt` uses the measured 312dp Timer content target, caps it to the safe display bounds, and applies the configured fraction to the full screen width before that safe-bound clamp. The shared fixture now records 369dp as its native safe width, derived from the same 12dp placement margins, and both panel capture tests use that fixture value. Regression assertions cover the measured Timer target and ensure the configured fraction is not incorrectly applied to the already-inset width.

At density 2, the intended Timer target is 624px; the recorded Web raster is 626px while its measured CSS target is exactly 312px. The small raster-vs-CSS edge rounding is not accepted as parity yet; it must be checked from the regenerated originals and their bounds metadata.

## Height mismatch: one confirmed internal cause, outer budget still unresolved

The source-level Timer stage is demonstrably different: Web `assets/preview/studio-skin.css` sets `.chrono-fold-stage` to `min-height: 158px`; Android `ExpandedTimerContent` gives `timer_gauge` a fixed `100.dp` height. In this fixture, one CSS px maps to one dp, so the native hero is at least 58dp shorter before surrounding layout is counted. This is a confirmed internal visual mismatch and a concrete contributor to the Timer presentation.

That alone does **not** explain the measured outer panel height: the native panel also has different top padding, a separate sample/movie top bar, different vertical gaps, and Titanium's 396dp scroll-height cap. Those terms can offset one another; Standard was 15.328dp shorter while Titanium was 7.328dp shorter in the recorded comparison. The already-existing sidecars do not give child-by-child bounds for the Web/native Timer hierarchy. New capture instrumentation now records Web DOM bounds/styles and native Compose bounds for the console, header, gauge, readout, telemetry, progress spine, action group, and scroll viewport/content, plus per-node viewport visibility and inferred vertical gaps. The pair report converts native px by measured density and writes component-by-component CSS-px/native-dp deltas as descriptive evidence only. This instrumentation has not yet run on fresh captures, and this workspace cannot execute the Android suite. Do not assume that changing the gauge to 158dp alone fixes the total height; it could make the overall bounds worse or push native controls below the fold. The outer height and safe interaction reachability remain blocked until controlled full-resolution captures measure the children after the width correction.

## Fresh Web measurement (working-tree capture)

I executed `tools/android-qa/web-parity-captures.cjs` against the checked-in legacy preview with Chromium 158, the shared fixture (`393×873 CSS-px phone`, 2× DPR, `393×817` content viewport, UTC, fixture wall clock, font scale 1, NOIR_GLASS, reduced motion). The run produced all 46 Web images and sidecars in the ignored `qa-output/web-parity/` directory. This is fresh Web evidence only; it is not yet paired with a fresh Native capture.

For both Web Timer modes, the current sidecar records the panel at `312×403.328 CSS px`, no transform, `clientHeight=scrollHeight=403`, and scroll offset 0. Standard Timer child measurements relative to the panel are: datum row `(x=15,y=7,w=282,h=39)`; console `(15,52,282,340.328)`; header height 22; hero `(15,83,282,158)`; telemetry `(15,250,282,48.641)`; timeline `(15,307.641,282,31.688)`; actions `(15,348.328,282,44)`. Timer text is `04:01`, and its end label is `17:24` at the captured fixture instant. The Web hero therefore has a 158 CSS-px rendered bound; this makes the native source's fixed 100dp hero a concrete 58dp child mismatch at density 2, independent of the outer-height difference.

The older paired CI run `51512128161` (`6c6d50435ce7b3c828996db30bcb6acfa873b102`) measured Web `312×403.328 CSS px` and Native `338.5×388dp` (Standard), and Web `312×403.328` vs Native `324×396dp` (Titanium). Those are baseline observations, not captures of the current working tree. Current Native child geometry, same-clock end text, and post-width-policy outer dimensions still require a new CI run on this implementation.

## Dynamic timer state

The prior report explicitly noted that equal serialized state IDs did not freeze countdown or end-time text. The capture changes inject the same fixture wall and elapsed clocks into native test scenarios and freeze Web wall time only during screenshots; elapsed-time and animation clocks continue advancing between capture instants. The fresh Web sidecar now shows the fixture end time (`17:24`); a fresh Native sidecar must confirm the same display before the pair can be treated as controlled.

## Next validation required

1. Run `:testing:testDebugUnitTest` and `:testing:testDebugAndroidTest` (as configured by the workflow) on this exact working tree.
2. Regenerate native and Web full-resolution captures and compare the new Timer target bounds, timer text, and child geometry without resizing.
3. Inspect both Standard and Titanium Timer originals plus related panels; keep any residual geometry or interaction difference blocked.
4. Run the strict parity gate. It must continue to block APK creation while any of the 126 fields is unaccepted.

No regenerated capture, Kotlin/Gradle test, APK, API 31 runtime, or physical POCO X3 Pro test is claimed by this investigation.