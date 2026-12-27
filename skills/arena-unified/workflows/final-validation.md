# Workflow: Final Validation

**Purpose:** decide, with evidence, which status each deliverable has reached (SKILL.md §3), and make sure nothing regressed.

**Use when:** this is L11 of every build or fix task, and before any claim of completion.

## Inputs
- The acceptance criteria.
- The baseline evidence.
- The current build.
- The defect log.
- The evidence index.

## Steps
| # | Step | Stage | Modules |
|---|---|---|---|
| 1 | Run the available build, type, lint and test commands. Compare the results with the baseline failures. | L11 | I |
| 2 | Verify the changed features and the relevant unaffected features. | L11 | I |
| 3 | Inspect key screens, responsive sizes and interaction states across the inspection matrix (I-V1). | L11 | B, I |
| 4 | Check typography, overflow, clipping, contrast, alignment and script coverage. | L11 | B, I |
| 5 | Check animation continuity, interruption and reduced-motion behaviour. | L11 | C, I |
| 6 | Check runtime, console and shader errors, and performance against the budget at the stated evidence level. | L11 | F, H |
| 7 | Run the regression comparison (I-V3) and the identity checks (A-V1, G-V2). | L11 | A, G, I |
| 8 | Compare against the acceptance criteria. Fix Critical and High defects and rerun the checks; loop back to L10 if needed. | L10–L11 | I |
| 9 | Record the exact commands and outcomes in the evidence index. Score the work with `templates/quality-scorecard.md`. | L11 | I |
| 10 | Assign one status per deliverable and report the limitations honestly with `templates/final-report-template.md`. Never claim checks that were not run. | L12 | — |

## Exit gates
- QG1–QG9.
- Critical defects, QG2 failures and QG9 failures block Verified regardless of score.

## Outputs
- Gate results.
- The scorecard.
- The final report.

## Failure handling
- **A check cannot run:** mark it NOT RUN with the exact reason. The status stays below the level that needs that check.
