# Design system

## Existing foundation

The app uses a dark, Persian RTL interface with locally bundled Estedad (Persian text and headings) and variable display fonts. The Android home-screen widgets (API 26+) use the same Estedad release (8.5) as two static TTFs in `android/app/src/main/res/font`, with its OFL licence in `res/raw`. Shared style tokens and components are in `src/styles/design-system.css` and `src/components/ui`. The current appearance settings retain the user's supported background, accent and motion choices.

## Motion

Use CSS transforms/opacity or Framer Motion for purposeful transitions. Respect `prefers-reduced-motion`. Avoid animating layout dimensions on every frame. Keep touch targets at least 44 CSS pixels where practical.

**Battery governor.** The motion level defaults to *automatic* (`src/lib/motionGovernor.ts`, `src/lib/battery.ts`). Above 30 % battery the app runs at ULTRA; at 30 % or below, while discharging, it steps down to STANDARD, which holds every living effect still. While charging it stays at ULTRA. Where the platform does not report the battery (Firefox, Safari, tests) it stays at ULTRA and Settings says so. A level chosen by hand in the appearance studio always wins, and the system's reduced-motion setting always wins over both. `<html data-motion>` carries the effective level.

## Living shell

`src/components/layout/LivingBackdrop.tsx` and `src/styles/living-shell.css`: behind every room a multi-layer backdrop (three aurora fields, three parallax star planes, a light sweep and a one-shot bloom on room change), a glass header with a section chip (its label is drawn by CSS, so it adds no duplicate text) and a reading-progress hairline, a dock glider that slides to the active tab, and a tile sheet for «بیشتر». Every layer animates transform/opacity only and stops in the background, at STANDARD and under reduced motion.

## Room scenes

All twelve rooms open with one `FlagshipHero` (one h1) that carries an animated scene: `FlagshipHero scene={…}` puts it beside the hero stats in `.flagship-stage`. Scenes live in `src/components/scenes/` and are styled in `src/styles/room-scenes.css` and `src/styles/section-scenes.css`. The contract, pinned by `src/test/roomScenes.test.tsx`:

- **Decorative only.** `RoomScene` renders `aria-hidden`, text-free SVG on a 200×172 board: no names, roles, focus stops or characters. Every meaning the scene shows is also present as text in the room.
- **Drawn from real data.** Home: three orbits for today's tasks, habits and focus. Tasks: open work by priority flowing into a prism, the beam out as wide as the completion rate. Habits: a helix whose rungs are the last fourteen days. Projects: a skyline in which each active project is a tower built to its real progress, late ones blinking. Focus: a breathing nebula with the session and today's goal as arcs. Analytics: fourteen days of focus as a spectrum with a trend line. Political insight: four clusters weighted by the saved lessons per category. Knowledge: notes as stars joined by shared tags. Assistant: rings plus the user's real last seven days; it speeds up while answering. Settings: a dial set to the actual accent hue, motion level and background. Planner: the day's tasks as a flight path lit up to real progress. Calendar: the sun at the real time of day over the month's day ticks.
- **Signature light.** Inside `.room-scene` the accent tokens are re-pointed to the room's signature hue (see *Palette* below), so scenes and glows wear the room's colour while every control keeps the user's accent.
- **Motion only where welcome.** The still picture is complete. Animation (transform and opacity) is declared only under `prefers-reduced-motion: no-preference` and `:root:not([data-motion='standard'])`; ULTRA runs faster. A scene pauses when it leaves the screen or the app goes to the background (`useSceneLive`, `data-live`).

## Palette (hybrid)

- **One interactive accent.** Buttons, inputs, toggles, selected states, links and focus rings use the user's accent tokens in every room.
- **One decorative signature per room.** `src/lib/sectionSignature.ts` gives each of the twelve rooms one hue; all twelve share the same OKLCH lightness and chroma (`--sig`, `--sig-ink`, `--sig-deep` in `src/styles/signature.css`, keyed on `<html data-section>`), so they read as one family. Signatures colour only decoration: scenes, the backdrop, glows, seams and eyebrow ink (`--sig-ink`, at least 7:1 on the canvas). `src/test/sectionSignature.test.ts` keeps the CSS in sync with the table and fails if a signature reaches a control's fill, border, text or focus ring.

## Smart lens

Every room shows a «لنز هوشمند» after its hero (`src/components/intel/SmartLens.tsx`, `src/lib/sectionIntel.ts`): up to three on-device signals (alert, suggestion, forecast, pattern) computed from local rows with plain statistics. Nothing leaves the device and no model is downloaded. Each signal states its confidence and shows its evidence behind «چرا؟»; with too little history it says it is still learning instead of guessing.

## Current limits

The repository has a shared visual language but not a complete documented token catalogue for every surface, chart, error, loading and empty state. The recent Civic Power graphic is a local SVG with reduced-motion behavior. It is a component-level design, not proof that every module has flagship-level parity.

## Extension rules

- Use the accent tokens for anything interactive; use the room signature (`--sig*`) only for decoration. Do not introduce another palette.
- Keep Persian content RTL and numeric/code labels explicitly LTR where required.
- Add accessible names and keyboard states to interactive graphics.
- Test narrow phones and large viewports before marking responsive design TESTED.
