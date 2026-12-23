# Workflow: Project Audit

**Purpose:** diagnose the visual, motion, accessibility and performance state of a project, with evidence, and produce a prioritised plan.

**Use when:** the user asks for an audit, review or critique, or wants to know what is wrong or how to improve it. It is also the first half of any upgrade.

**Mode:** audit-only (SKILL.md §4). Do not modify the project during a pure audit unless explicitly asked.

## Inputs
- The request.
- The project files or build.
- References, if any.
- Target devices.

## Steps
| # | Step | Stage | Modules |
|---|---|---|---|
| 1 | Restate the goal and the protected elements. Fill in the intent record. | L1 | A |
| 2 | Inventory the files, framework, versions, assets, screens, scenes and build/test commands. | L2 | — |
| 3 | Identify the relevant implementation path: the screens, components, shaders and assets involved. | L2 | B–G |
| 4 | Run the baseline build and tests when possible. Record pre-existing failures exactly. | L3 | I |
| 5 | Capture the baseline: screenshots per state and size, plus probe runs (contrast, targets, reflow, animations, frames). Record the evidence level. | L3 | H, I |
| 6 | Inspect current visuals and interaction states against the dimensions in Module I. | L4 | I |
| 7 | Record defects with severity, evidence and likely cause. | L4 | I |
| 8 | Separate required fixes from optional opportunities. | L4 | A |
| 9 | Produce a prioritised plan with risks, dependencies and acceptance criteria. | L4 | — |
| 10 | Deliver the report. If implementation is requested, continue with `workflows/visual-upgrade.md` or `workflows/animation-upgrade.md`. | L12 | — |

## Exit gates
- QG9 Evidence: every finding cites evidence.
- QG5 Technical: the baseline commands are recorded.

## Outputs
- `templates/visual-audit-template.md`, completed.
- An evidence index (Module I).

## Failure handling
- **No build or tool access:** audit from source inspection (E1), label the findings accordingly, and list what would need running.
- **Pre-existing failures:** report them as baseline, never as caused by the audit.
