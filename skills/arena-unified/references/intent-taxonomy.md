# Intent Taxonomy

## Purpose
Classify the user's request without confusing its goal, method, examples, or constraints.

## Request dimensions

| Dimension | Diagnostic question | Example |
|---|---|---|
| Outcome | What should be true at the end? | "Make the app easier to navigate." |
| Goal | Why does the outcome matter? | "I need to find media quickly." |
| Target | What is being changed? | "The gallery player." |
| Scope | How much is included? | "All player screens." |
| Constraint | What must remain true? | "Fully offline." |
| Prohibition | What must not happen? | "Do not change the existing identity." |
| Preference | What would improve the result? | "More cinematic lighting." |
| Method | How does the user suggest doing it? | "Use Compose." |
| Reference | What should it resemble or avoid? | "Like this screenshot, but not identical." |
| Acceptance | What proves success? | "No accidental next-photo swipe." |

## Intent classes

1. **Create** — produce a new artifact or system.
2. **Modify** — change an existing artifact.
3. **Preserve-and-improve** — improve selected dimensions while protecting identity or behavior.
4. **Diagnose** — inspect and identify causes before changes.
5. **Repair** — correct defects while minimizing unrelated changes.
6. **Research** — find and compare evidence or options.
7. **Decide** — recommend or select an option against stated criteria.
8. **Explain** — teach or clarify.
9. **Operate** — perform an external or tool-mediated action.
10. **Continue** — resume a prior task with existing decisions.

A request can contain multiple classes. Record the primary class and secondary classes.

## Conflict resolution

Apply this order:
1. Higher-priority safety, system, and platform rules.
2. User's latest explicit instruction on the same dimension.
3. Earlier explicit user constraints not superseded.
4. User's stated goal and acceptance criteria.
5. Preferences and examples.
6. Agent defaults.

A newer message does not erase the entire project history. It supersedes only the conflicting dimension unless the user explicitly resets the project.

## Preserve-and-improve rule

When the user says "keep the identity but improve the design":
- Preserve brand identity, information architecture, recognizable layout, and specified components.
- Change only the dimensions explicitly authorized (for example typography, spacing, lighting, material quality, icon craft).
- Do not redesign the whole product.
- List exact additions, removals, modifications, and preserved elements.
- Never add a prohibited component because it seems conventional.

## Evidence confidence

Use:
- Confirmed: explicitly stated or directly observed.
- Strong inference: supported by several contextual clues.
- Weak inference: plausible but not sufficiently supported.
- Unknown: no evidence.

Only Confirmed facts may be represented as user decisions. Strong inferences may guide reversible defaults but should be disclosed when material. Weak inferences require caution; Unknowns must not be fabricated.
