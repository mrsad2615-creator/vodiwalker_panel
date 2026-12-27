# Workflow: Visual Reference Reconstruction

**Purpose:** adopt specific attributes of reference images or products, such as style, composition, lighting, motion or material, without copying them and without losing the user's identity.

**Use when:** the user says "like this", "in this style", or supplies screenshots, renders or videos as targets.

**Mode:** build, or design-only if requested.

## Inputs
- The references.
- The user's words about what they like.
- The target project and its identity inventory.

## Steps
| # | Step | Stage | Modules |
|---|---|---|---|
| 1 | Identify the user's target: overall style, composition, colour, typography, material, lighting, motion, or a specific element. | L1 | A |
| 2 | Inspect every supplied reference. Do not assume one image defines all the properties. Assign roles (reference roles). | L1 | A |
| 3 | Create an attribute map: preserve, adapt or ignore each attribute. | L5 | A |
| 4 | Separate visual inspiration from protected identity and copyrighted expression. List reference-owned assets that must not appear. | L5 | A, G |
| 5 | Translate the reference into implementation rules and measurable observations: ratios, radii, spacing rhythm, palette relationships, light direction, timing. | L5–L6 | A, B, C, E |
| 6 | Reconstruct using the project's actual tools and assets. The user's identity stays locked. | L7 | B–G |
| 7 | Compare the output with the intended attributes one by one, using the measurable observations, not vague similarity claims. | L9 | I |
| 8 | Preserve the original content and functionality unless asked otherwise. Run the regression checks. | L10 | I |
| 9 | Report what was matched, what was adapted, and what could not be reproduced, and why. | L12 | — |

## Exit gates
- QG2 Identity: protected elements unchanged, and no reference-owned assets present (A-V2).
- QG1 Intent: attribute matches are measured.
- QG8 Regression.

## Outputs
- An attribute map with the measured comparison.
- The implementation.
- `templates/final-report-template.md`.

## Failure handling
- **An attribute is not reproducible in the stack:** substitute the nearest feasible technique and state the gap.
- **The reference contains protected IP the user does not own:** extract the abstract attributes only, and tell the user.
