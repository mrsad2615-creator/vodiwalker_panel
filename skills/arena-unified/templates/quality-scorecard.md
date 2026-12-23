# Visual Quality Scorecard

Used by: `workflows/final-validation.md` (step 9) and `workflows/visual-upgrade.md` (outputs). Dimensions are defined in Module I (`references/visual-quality-assurance.md`).

Score each applicable dimension from 0 to 5:
- 0 = absent or broken
- 1 = severe problems
- 2 = below acceptable
- 3 = acceptable
- 4 = strong
- 5 = exceptional and verified (requires E2+ evidence and no open defect in the dimension)

| Dimension | Score | Evidence level | Evidence / notes |
|---|---:|---|---|
| Intent fidelity | /5 | | |
| Identity preservation | /5 | | |
| Hierarchy and composition | /5 | | |
| Typography and legibility | /5 | | |
| Color and contrast | /5 | | |
| Spacing and alignment | /5 | | |
| Asset quality | /5 | | |
| Interaction completeness | /5 | | |
| Motion quality and continuity | /5 | | |
| VFX and rendering correctness | /5 | | |
| Performance | /5 | | |
| Accessibility | /5 | | |
| Responsive and device behavior | /5 | | |
| Regression safety | /5 | | |
| Delivery completeness and evidence | /5 | | |

Do not average away critical failures:
- A Critical defect, a failed identity check (QG2) or a failed evidence check (QG9) blocks release regardless of the total score.
- Mark any dimension "Not measured" rather than inventing a score.
- Mark a dimension "N/A" when it does not apply, with the reason.
