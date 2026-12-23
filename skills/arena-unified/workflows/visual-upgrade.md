# Workflow: Visual Upgrade

**Purpose:** raise the visual quality of an existing product while keeping its identity. Typical requests: "more premium", "more professional", "more cinematic".

**Use when:** the user wants an existing UI or scene improved rather than replaced.

**Mode:** build (SKILL.md §4).

## Inputs
- The request.
- The project.
- Protected elements.
- References (optional).
- Target devices and budgets.

## Steps
| # | Step | Stage | Modules |
|---|---|---|---|
| 1 | Read the request and identify exactly what may change. Decode vague words (request decoder). Lock the identity inventory. | L1 | A |
| 2 | Audit the current implementation and identity: steps 2–8 of `workflows/project-audit.md`. | L2–L4 | A, B, I |
| 3 | Extract reference attributes if references exist (reference roles). | L5 | A |
| 4 | Define the art direction and reusable design tokens. Score the directions with the matrix. | L5 | A, B |
| 5 | Plan high-impact structural and hierarchy improvements before decoration. Use `templates/execution-plan-template.md`. | L6 | B, H |
| 6 | Implement in small, reviewable increments inside the existing architecture. Checkpoint before large refactors. | L7 | B, C, G |
| 7 | Validate typography, responsive behaviour, accessibility and all key states (B-V1 to B-V10). | L8 | B, I |
| 8 | Capture and inspect the actual output. Compare it with the baseline and the brief. | L9 | I |
| 9 | Fix inconsistencies and regressions. Rerun the affected checks. | L10 | I |
| 10 | Run `workflows/final-validation.md`. Deliver a change summary, evidence and the remaining limitations. | L11–L12 | I |

## Exit gates
- QG1–QG9 as applicable.
- QG2 Identity and QG8 Regression are mandatory.

## Outputs
- The implemented changes.
- A token diff.
- Screenshots before and after.
- `templates/quality-scorecard.md`.
- `templates/final-report-template.md`.

## Failure handling
- **An improvement would require changing a protected element:** stop that change and ask for approval (R10). Deliver the rest.
- **The direction is infeasible within the budget:** downgrade the technique (A-V6) and record the trade-off.
