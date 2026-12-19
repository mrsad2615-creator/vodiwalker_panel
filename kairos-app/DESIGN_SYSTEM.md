# Design system

## Existing foundation

The app uses a dark, Persian RTL interface with locally bundled Estedad (Persian text and headings) and variable display fonts. The Android home-screen widgets (API 26+) use the same Estedad release (8.5) as two static TTFs in `android/app/src/main/res/font`, with its OFL licence in `res/raw`. Shared style tokens and components are in `src/styles/design-system.css` and `src/components/ui`. The current appearance settings retain the user's supported background, accent and motion choices.

## Motion

Use CSS transforms/opacity or Framer Motion for purposeful transitions. Respect `prefers-reduced-motion`. Avoid animating layout dimensions on every frame. Keep touch targets at least 44 CSS pixels where practical.

## Room scenes

Five rooms (knowledge, assistant, settings, planner, calendar) carry an animated scene in their flagship hero: `FlagshipHero scene={…}` puts it beside the hero stats in `.flagship-stage`. Scenes live in `src/components/scenes/` and are styled in `src/styles/room-scenes.css`. The contract, pinned by `src/test/roomScenes.test.tsx`:

- **Decorative only.** `RoomScene` renders `aria-hidden`, text-free SVG on a 200×172 board: no names, roles, focus stops or characters. Every meaning the scene shows is also present as text in the room.
- **Drawn from real data.** Knowledge: notes as stars joined by shared tags. Assistant: rings plus the user's real last seven days; it speeds up while answering. Settings: a dial set to the actual accent hue, motion level and background. Planner: the day's tasks as a flight path lit up to real progress. Calendar: the sun at the real time of day over the month's day ticks.
- **One palette.** Rooms differ by motif, motion signature and tempo, not by hue: every colour comes from the accent tokens (`.scene-stop--*`), as the extension rules below require.
- **Motion only where welcome.** The still picture is complete. Animation (transform and opacity) is declared only under `prefers-reduced-motion: no-preference` and `:root:not([data-motion='standard'])`; ULTRA runs faster. A scene pauses when it leaves the screen or the app goes to the background (`useSceneLive`, `data-live`).

## Current limits

The repository has a shared visual language but not a complete documented token catalogue for every surface, chart, error, loading and empty state. The recent Civic Power graphic is a local SVG with reduced-motion behavior. It is a component-level design, not proof that every module has flagship-level parity.

## Extension rules

- Use existing accent tokens; do not introduce a second global palette.
- Keep Persian content RTL and numeric/code labels explicitly LTR where required.
- Add accessible names and keyboard states to interactive graphics.
- Test narrow phones and large viewports before marking responsive design TESTED.
