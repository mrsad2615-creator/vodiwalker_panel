# Design system

## Existing foundation

The app uses a dark, Persian RTL interface with locally bundled Vazirmatn and variable display fonts. Shared style tokens and components are in `src/styles/design-system.css` and `src/components/ui`. The current appearance settings retain the user's supported background, accent and motion choices.

## Motion

Use CSS transforms/opacity or Framer Motion for purposeful transitions. Respect `prefers-reduced-motion`. Avoid animating layout dimensions on every frame. Keep touch targets at least 44 CSS pixels where practical.

## Current limits

The repository has a shared visual language but not a complete documented token catalogue for every surface, chart, error, loading and empty state. The recent Civic Power graphic is a local SVG with reduced-motion behavior. It is a component-level design, not proof that every module has flagship-level parity.

## Extension rules

- Use existing accent tokens; do not introduce a second global palette.
- Keep Persian content RTL and numeric/code labels explicitly LTR where required.
- Add accessible names and keyboard states to interactive graphics.
- Test narrow phones and large viewports before marking responsive design TESTED.
