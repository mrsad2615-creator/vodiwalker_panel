# The Stage — spatial presentation, v14.0

This document describes the 3-D/motion layer added in v14.0: what it computes, why each rule exists,
and what it deliberately refuses to do. It is written for the next person who wants to "make it more
dynamic", so that the answer is a table rather than an opinion.

Files:

| File | What it owns |
| --- | --- |
| `domain/psychometrics/.../math/SpatialStage3D.kt` | projection, arc layout, focus weight, snapping, springs, settle time, stagger ladder, comfort limits, transition families |
| `domain/psychometrics/src/test/.../SpatialStage3DTest.kt` | 15 tests over that maths |
| `core/designsystem/.../components/SpatialDeck3D.kt` | the deck composable, the drag/snap gesture, the tilt card, the dot rail |
| `core/designsystem/.../components/HoloOrbDeck.kt` | the holographic globe, its value arc, the limb, the demonstration caption |
| `feature/home/.../SpatialShowcaseScreen.kt` | the stage screen: orb + deck + transition table + boundary box |
| `tools/design-preview-gen/render_spatial.py` | renders the deck and orb to `design-previews/v14.0/` |

## 1. The five governing rules

1. **Depth has three cues that survive a flat screen** — size, position, occlusion. Everything else
   (glow, blur, shadow) is decoration and may never be the *only* thing saying "nearer". In
   `arcPoses`, size, alpha and painter order all come from one `depth` value, so they cannot disagree.
2. **A spring that may overshoot must never drive opacity.** The expressive fast-spatial token has
   ζ = 0.6; an alpha channel driven by it goes above 1.0 and the surface shimmers at the settle. There
   is a test that asserts the overshoot happens, precisely so that nobody "fixes" it by wiring alpha to
   the spring.
3. **Ambient oscillation stays below ~0.16 Hz.** Apple's HIG names 0.2 Hz as the frequency people are
   most sensitive to. `MIN_AMBIENT_BREATH_MS = 6400` and `isComfortableOscillation` refuse anything in
   the band; the orb turns once per 24 s (≈0.04 Hz).
4. **A flick aims where the finger was going.** `snapTarget` projects the release velocity
   (`v/1000 · 0.998 / 0.002`, the standard deceleration projection), then clamps to the deck.
5. **Motion is a bug during a measurement.** `MotionBudget` gives duration **0** whenever a timed trial
   is on screen or reduced motion is set, and 0.6× on a non-ULTRA rendering tier. The stage passes
   `measurementRunning = false` because it *is* a demonstration — and it says so on the face of it.

## 2. The camera is a long lens, on purpose

`arcPoses` defaults to camera distance **7.6**, not 3.4. At 3.4 the inner cards of a five-card arc are
≈40 % nearer than the outer ones, so they are ≈40 % wider while the pitch is barely wider — and the
outer cards disappear behind them. Measured at 660 dp wide, 30° spread:

| Camera | Card width, centre / inner / outer (card-widths) | Visible part of an outer card |
| --- | --- | --- |
| 3.4, 34° | 1.51 / 1.15 / 0.43 | ≈0.00 — the outer card is completely covered |
| 7.6, 30° | 1.18 / 1.00 / 0.54 | ≈0.20 of a card width |

"There are five of these" has to be legible before the arc is physical.

## 3. The transition table

`focusTravel(from, to)` decides the family from distance alone:

| Distance | Family | Duration token | Why |
| --- | --- | --- | --- |
| 0 | `NONE` | `instant` (0) | nothing moves; re-animating a no-op is a lie about state |
| 1 | `SLIDE` | `small` (160 ms) | both cards stay visible; sliding is honest |
| 2–4 | `DOLLY` | `medium` (260 ms) | the centre changes, so the camera moves |
| > 4 | `FADE` | `large` (420 ms) | nothing travels that far on screen; fade out, fade in |

The stage screen *prints this table from the function*, so the documentation cannot drift from the code.

## 4. The orb

A wireframe globe with one arc of light along the equator.

- **Perspective is normalised** by `√(camera² − 1) / camera`, the exact limb scale of a unit sphere at
  that camera distance. Without it the wireframe balloons ~30 % past the circle it is supposed to fill
  and reads as a bug; with it the widest point of the grid is exactly the requested radius.
- **The globe is tipped back ~22°** (`ORB_TILT_RAD`). An untilted globe projects its equator onto a
  single horizontal line: the value ring collapses into a ruler lying across the number. The tilt turns
  the ring into an ellipse, which is the only way a flat screen can say "ring seen at an angle".
- **The limb is drawn once, faintly.** A globe drawn only from meridians reads as a basket; the eye
  needs the edge of the sphere to resolve it into a solid.
- **Behind the limb the arc dims to 0.34 but never disappears.** The value must stay readable at every
  spin angle — that is the difference between an instrument and a decoration.

## 4b. It runs itself, and yields

The stage advances one card every **3.6 s** while nobody is touching it, and stops the moment a hand
lands on the deck (`onFocusChange` sets `touring = false`). The chip in the header says `PAUSE` /
`PLAY`, and reads `AUTO OFF` when `MotionBudget.ambientAllowed` is false.

An auto-advancing carousel is normally hostile — Apple's HIG is right about that — and the exception is
narrow: this screen's content is not information the reader must act on, the movement *is* the thing
being demonstrated, and the first touch ends it. The same component on a results screen would not get
this permission, and `SpatialDeck3D` itself has no auto-advance at all; the tour lives in the screen.

The deck's entrance also uses the tested ladder (`SpatialStage3D.ladder`): each card fades in 40 ms
after the one before, and the last card starts no later than 420 ms. A 36-card deck and a 5-card deck
therefore finish together — a queue that grew with item count would read as slow, not rich. Entrance is
opacity only, so nothing moves after it has been placed.

## 4c. The deck answers keys, not only thumbs

`SpatialDeck3D` takes focus, moves one card per ← / → or D-pad press, and **stops at both ends** — the
boundary rule is `SpatialStage3D.stepFocus`, tested, because a deck that wraps tells a keyboard user
they are back at the start when they have gone past the end, and one that runs off the end silently
swallows the key. Enter, Numpad Enter and a D-pad centre press activate the focused card through the
optional `onActivate` callback; on the stage screen that opens the laboratory. A key press is not a
pointer event, so the drag gesture and the key path do not fight.

## 5. What the stage refuses to claim

- The orb's value (`0.68`) and session count (`12`) are **named constants with "DEMO" in the name**, and
  the caption under the orb says *illustrative value on placeholder sessions* — including when the
  caption is read on its own, in a cropped screenshot.
- The screen ends with a boxed `§` boundary: *this is a demonstration, not an assessment*.
- Card contents are derived: `ExerciseId.byLaboratory(lab).size` and `LaboratoryId.entries`. No row on
  the stage is invented, and no row can drift from the catalogue.

## 6. Evidence, and its limit

There is no Compose compiler, Android SDK or Gradle on the build box. The composables are therefore
*syntax-checked and brace-checked*, not compiled, and there are no on-device screenshots. The only
visual evidence is `design-previews/v14.0/`:

| Preview | Shows |
| --- | --- |
| `spatial-deck.png` | five cards on the arc at rest, centre focused |
| `spatial-deck-turned.png` | the deck one card to the right |
| `spatial-deck-filmstrip.png` | one card step sampled in five frames |
| `holo-orb.png`, `holo-orb-turned.png` | the globe at 22° and 86° of rotation |

The Python renderer copies the Kotlin maths line for line (same camera, same spread, same tilt, same
normalisation), so the previews are evidence about *geometry*, not about the framework's rendering.

## 7. Sources

- Material 3, *Motion — specs* — spring composites; spatial springs may overshoot, effects springs never.
- Makiola (2026), *What Material 3 Expressive actually changes in Compose* — an underdamped spatial
  spring driving alpha shimmers past 1.0.
- Material 3 Expressive motion foundations — the ζ/k token table used for settle times.
- Apple, *Human Interface Guidelines — Motion* — avoid gratuitous motion, keep it out of the periphery,
  avoid sustained oscillation near 0.2 Hz.
- Apple, *WWDC23 — Principles of spatial design* — relative size, occlusion, blur, gentle motion; keep
  the horizon aligned.
- Carbon Design System, *Motion* — productive vs expressive tracks; duration scales with distance.
- Fluent 2, *Motion tokens* — 50–500 ms band, enter decelerating, exit accelerating.
- Willenskomer (2017), *The UX in Motion Manifesto* — offset & delay, dimensionality, dolly & zoom.
- Nielsen Norman Group, *Animation duration* — 100–500 ms; exits shorter than entrances.
- Kowalski (2026), *Interruptible UI* / *Apple design notes* — animate from the current value, keep the
  gesture's velocity through an interruption, project then snap.
- web.dev, *Stick to compositor-only properties* — transform and opacity only; 16.7 ms budget at 60 fps.
