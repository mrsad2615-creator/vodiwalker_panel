# Module I — Visual Quality Assurance

QA finds and fixes problems in:
- consistency, pixel alignment, typography, contrast and layout;
- motion continuity and rendering artifacts;
- assets, responsiveness and interaction;
- accessibility and performance;
- regressions.

QA owns the quality gates (SKILL.md §10), the defect log and the scorecard.

Core rules applied: R03, R04, R05, R09. Lifecycle stages: L3, L4, L8–L11.

## Responsibilities
- Plan and run the inspection matrix; log defects with evidence and severity.
- Drive the correction loop until no Critical or High defect remains open, or each open one is disclosed with its impact.
- Evaluate gates QG1–QG9 and assign statuses with evidence (SKILL.md §3).
- Score deliverables with `templates/quality-scorecard.md`.

## Inputs
- Acceptance criteria from the brief and the plan (Modules A, B, C; the execution plan).
- Baseline evidence from L3: screenshots, metrics, test results.
- A runnable build plus the probe tools (`scripts/visual_probe.cjs`, the project's test runners, and platform profilers).

## Outputs
- A defect log, an evidence index, gate results, and a scorecard.
- Inputs to the final report (`templates/final-report-template.md`).

## Workflow
1. Build the inspection matrix: changed screens × states × sizes × themes × scripts and directions × motion settings.
2. Capture evidence for the baseline and the current build under equivalent conditions.
3. Inspect each cell against the acceptance criteria and the dimension list.
4. Log defects (I-V2), fix them, rerun the affected checks, and compare with the baseline.
5. Evaluate the gates, assign statuses, and score.

## Validation rules
- **I-V1** The matrix covers every changed screen and state:
  - widths of 320 CSS px and a common phone width, plus tablet and desktop if supported;
  - each supported theme and text direction;
  - reduced motion on.
- **I-V2** Each defect records: ID, severity, location, expected result, actual result, evidence, cause if known, and status.
- **I-V3** Regression:
  - baseline and current are compared under equivalent viewport, content, theme, state and device conditions;
  - pixel differences are classified as intentional or unintentional;
  - dynamic regions (time, random data) are masked or frozen.
- **I-V4** Each gate is evaluated with the concrete checks below. A gate without evidence is "not evaluated", never "passed".
- **I-V5** The task is not closed with an unresolved Critical or High defect. If a blocker cannot be fixed, disclose its impact and the next step.
- **I-V6** Scores need evidence. Use "Not measured" when there is none. A 5 requires E2 or higher evidence and no open defect in that dimension.

## Quality dimensions
These are used by the scorecard; one list replaces v1's two diverging lists.
1. Intent fidelity
2. Identity preservation
3. Hierarchy and composition
4. Typography and legibility
5. Color and contrast
6. Spacing and alignment
7. Asset quality
8. Interaction completeness
9. Motion quality and continuity
10. VFX and rendering correctness
11. Performance
12. Accessibility
13. Responsive and device behavior
14. Regression safety
15. Delivery completeness and evidence

## Defect severity
- **Critical:** blocks core use, causes data loss, a severe rendering failure, an inaccessible essential action, a seizure risk (fails SC 2.3.1), or a major regression.
- **High:** a major visual defect, broken interaction, severe jank, unreadable content, or an identity violation.
- **Medium:** a noticeable inconsistency, awkward motion, clipping, a layout issue, or an avoidable performance cost.
- **Low:** a minor polish issue with limited user impact.

## Gate checks
| Gate | Concrete checks | Typical evidence |
|---|---|---|
| QG1 Intent | Each objective and expected-output item in the intent record maps to a delivered artefact | Intent record ↔ deliverable table |
| QG2 Identity | Every identity-inventory check passes (A-V1, G-V2): hashes, protected tokens, content and layout order | Hash list, token diff, DOM or text diff |
| QG3 Visual | Token use (B-V1), alignment, type scale, hierarchy squint test (A-V4), consistency sheet (B-V9) | Screenshots, grep output |
| QG4 Motion | C-V1 to C-V10: interruption trace, reduced-motion run, loop audit, flash check | Probe traces, recordings |
| QG5 Technical | Build, typecheck, lint and tests pass, or pre-existing failures are unchanged; no console, shader or runtime errors; APIs verified | Command outputs, console log |
| QG6 Performance | H-V1 to H-V9 at a stated evidence level | Measurement records |
| QG7 Accessibility | B-V2 to B-V5, B-V8, B-V10; focus visible; keyboard and touch operable; names and roles; G-V8 | Probe output, automated audit (e.g. axe-core) plus manual checks |
| QG8 Regression | I-V3 plus the existing test suite; unchanged screens unchanged | Diff images, test output |
| QG9 Evidence | Every claim in the report maps to an evidence-index row at a sufficient level | Evidence index |

## Measurement methods
- **Contrast (WCAG 2.2):**
  - relative luminance L = 0.2126 R + 0.7152 G + 0.0722 B, where each sRGB channel c (0–1) is linearised as c/12.92 if c ≤ 0.04045, otherwise ((c + 0.055)/1.055)^2.4;
  - ratio = (L1 + 0.05) / (L2 + 0.05), where L1 is the lighter colour;
  - for text over gradients, images, glass or effects, sample the actual rendered pixels behind the glyphs across frames and use the worst case.
- **Flashing:**
  - a general flash is a pair of opposing changes in relative luminance of 10 % or more of maximum, where the darker state is below 0.80;
  - fail when there are more than three flashes in any one second **and** the flashes occurring at the same time cover more than 25 % of any 10° field. The WCAG definition approximates the 10° field with a 341×256 px rectangle (87,296 CSS px), so 25 % is 21,824 CSS px. Use this conservative reading;
  - include saturated-red transitions;
  - a sampled-luminance probe (`flash` mode) screens for risk. A certified analyser is needed for broadcast-grade assurance.
- **Targets:** measure the bounding boxes of interactive elements (B-V3), and check the spacing exception for undersized targets.
- **Reflow:** render at 320 CSS px and check `scrollWidth ≤ clientWidth` for the document and key containers (B-V4).
- **Motion:**
  - sample animated values per frame at real speed (`trace` mode);
  - run the interruption protocol in Module C;
  - count running animations at rest; it should be zero unless a loop is justified (C-V6).
- **Pixel alignment:** at rest, check that transforms and sizes produce whole device pixels on 1× and 2× renders. Look for blurred text and hairlines.
- **Script coverage:** apply the Module B check and look for tofu in screenshots.

## Rendering artifacts checklist
| Artifact | Remedy |
|---|---|
| Banding in gradients | Dither or add noise |
| Aliasing and shimmering | MSAA / FXAA / SMAA / TAA, and mipmaps |
| Z-fighting | Adjust near/far planes, apply a polygon offset |
| Shadow acne or peter-panning | Tune shadow bias |
| Texture seams and mip bleeding | Add UV padding |
| Dark or bright halos | Fix premultiplied-alpha mismatches |
| Washed-out or oversaturated colour | Correct the colour-space handling |
| Clipping, overflow and truncation | — |
| Layout shift and flicker | — |
| Missing glyphs (tofu) | Fix script coverage |
| Stray focus rings or missing focus | — |

## Evidence
For every important claim, identify the evidence: build output, test result, screenshot, recording, profiler capture, source inspection, or manual check. Mark unavailable evidence as unverified.

**Evidence index**

| E-ID | Claim | Artefact (path or command) | Method | Level (E1–E3) |
|---|---|---|---|---|

## Visual regression
- Compare equivalent viewport, content, theme, state and device conditions, and account for intentional differences.
- Check key screens and interaction states, not only the landing page.
- Use a pixel-diff tool (for example pixelmatch) with a stated threshold.
- Inject a known regression once, to prove the check can fail (a mutation check).

## Automation and its limits
- **Automated:** the `scripts/visual_probe.cjs` modes (contrast, targets, reflow, focus, animations, trace, frames, flash, webgl), automated accessibility audits (such as axe-core), and pixel diffs.
- **Always manual:**
  - judging aesthetics against the brief;
  - motion feel at real speed;
  - meaning conveyed by imagery;
  - cognitive load;
  - screen-reader flow quality.
- Report manual checks as manual.
- Passing automated checks never replaces inspecting rendered frames. In this package's own runs, a particle effect, a 3D scene and a shader passed every automated criterion and still failed inspection (see tests 4, 5 and 6 in `tests/ADVERSARIAL_TESTS.md`). Inspect the frame edges as well as the subject: leaves sliced by an invisible canvas edge passed every Test 5 check.
- Probe limits: `contrast` fails an element on its single worst background pixel (conservative), so use `p02Ratio` and `worstAt` to triage specks; `flash` is a screening check, not a certified analysis.

## Completion rule
Do not close a task with unresolved Critical or High defects. If a blocker cannot be fixed, disclose it and explain its impact and the next step.
