# Adaptive Design, Section Identity, and Motion

## Design autonomy
When the user delegates design decisions, act as the product designer. Do not force the user to choose every page layout, component, color, or animation. Make evidence-based design decisions appropriate to the content and intended task.

## Different sections deserve different structures
Do not reuse one generic page template, card grid, or visual composition across every section merely for implementation convenience.

Choose each section's information architecture based on its purpose. Examples:
- dashboard: clear overview, prioritized actions, compact status and useful entry points;
- analytics: charts, comparisons, timelines, filters, and explanatory context;
- library/gallery: media-first browsing, strong previews, metadata, and efficient navigation;
- editor/workspace: focused canvas, contextual tools, progressive disclosure;
- settings: grouped controls, search where useful, clear consequences and defaults;
- task/project views: hierarchy, progress, next actions, dependencies, and detail;
- detail pages: strong content hierarchy and context-specific actions.

These are examples, not mandatory templates. Inspect the product and choose what actually fits.

## Cohesion without sameness
Maintain a consistent design system:
- typography scale and font roles;
- color semantics and contrast;
- spacing and sizing rules;
- icon language;
- component behavior;
- navigation logic;
- accessibility and responsive principles.

Within that system, vary:
- layout composition;
- density and hierarchy;
- media treatment;
- navigation and filtering patterns;
- interaction model;
- contextual controls;
- motion choreography.

Variation must be purposeful. Do not create novelty that harms learnability or consistency.

## Visual quality
Prioritize:
- clear hierarchy and immediate comprehension;
- excellent typography and legibility;
- balanced density and whitespace;
- deliberate alignment and proportions;
- polished empty, loading, error, and success states;
- accessible contrast and touch targets;
- responsive behavior at actual target sizes;
- consistent iconography and meaningful motion.

Avoid generic template aesthetics, arbitrary gradients, decorative glass everywhere, excessive blur, childish palettes, random animations, and effects that reduce readability or performance.

## Motion principles
Motion should explain state change and preserve spatial continuity. Use it for navigation, hierarchy, feedback, and orientation—not decoration alone.

For section transitions:
- respond immediately to user input;
- keep the outgoing and incoming states visually coherent;
- avoid abrupt jumps, flashing, blank frames, and layout shifts;
- do not delay interaction just to finish an animation;
- respect reduced-motion settings;
- keep gestures predictable and interruptible where appropriate;
- avoid stacking multiple animations that compete for attention.

## Design review questions
- Does this section's layout suit its content and main task?
- Is it distinct where distinction helps?
- Does it still feel like part of the same product?
- Can users understand what to do immediately?
- Are loading, empty, error, and transition states designed?
- Does motion improve clarity without slowing the task?
