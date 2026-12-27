# Visual Excellence and Motion

## Design philosophy

Create a distinctive visual identity suited to the product---not a
generic template. The selected target is adaptive flagship quality:
refined, intentional, coherent, and usable. Visual richness must serve
comprehension and product identity.

## Design process

1.  Study the product, audience, use context, and platform conventions.
2.  Define visual direction and rationale.
3.  Establish design tokens: color, typography, spacing, grid, radius,
    elevation, borders, iconography, and motion.
4.  Define reusable components and their states.
5.  Design navigation, hierarchy, and complete user journeys.
6.  Validate at representative screen sizes, densities, font scales, and
    themes.
7.  Iterate from usability and implementation feedback.

## UI requirements

Cover: - hierarchy and readability; - consistent spacing and
alignment; - purposeful typography and legible contrast; - touch target
sizing and clear affordances; - loading, empty, error, disabled,
selected, focused, and pressed states; - forms, validation,
confirmations, and undo where appropriate; - adaptive layouts and
orientation where relevant; - RTL and localization when required; -
accessibility semantics and scalable text; - dark/light themes when
appropriate to the product.

Avoid clutter, decorative dashboards with fake metrics, excessive glass
effects, indiscriminate gradients, tiny text, inconsistent icons, and
visual imitation that conflicts with the product.

## Motion engineering

Use cinematic motion selectively, with natural timing, coherent easing,
continuity, and clear cause-and-effect. Motion should communicate state,
hierarchy, spatial relationships, and feedback.

Include when useful: - navigation transitions; - shared-element or
continuity transitions; - micro-interactions; - gesture feedback; -
loading and progress motion; - meaningful haptics; - purposeful animated
illustrations.

Respect reduced-motion preferences where available. Avoid motion that
delays tasks, causes discomfort, blocks interaction, or degrades
accessibility.

## Performance guardrails

Prefer platform-native animation APIs and efficient rendering. Avoid
unnecessary overdraw, continuous animations when off-screen, expensive
blur/shader effects on low-end devices, and excessive recomposition.
Profile on representative hardware where possible. Target smooth frame
pacing, but report measured results rather than promising a fixed frame
rate.

## Design acceptance

A design review must assess distinctiveness, consistency, usability,
accessibility, responsive behavior, implementation feasibility, and
performance cost. A visually impressive screenshot is not sufficient
evidence that the implemented UI works.
