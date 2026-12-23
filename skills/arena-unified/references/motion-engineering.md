# Module C — Motion Engineering

Motion is behaviour. This module covers:
- micro-interactions, transitions and choreography;
- physics and springs, morphing and parallax;
- camera, character and timeline motion;
- scroll-, gesture-, multi-layer- and procedurally driven motion.

Motion must feel natural and responsive, stay interruptible, avoid jumps, and never add needless delay.

Core rules applied: R03, R08, R09. Lifecycle stages: L4–L10.

## Responsibilities
- Define a motion language and tokens that fit the brief (Module A).
- Specify every animation (see the motion specification) and implement it with the stack's own animation system.
- Guarantee interruptibility, input responsiveness and a designed reduced-motion alternative.
- Produce motion evidence: playback at real speed, traces, and frame data (Module I).

## Inputs
- Motion character from the brief, plus component states and navigation flows.
- Existing animation libraries, versions and patterns (detected in L3; never assumed).
- Target refresh rates and device classes (Module H).

## Outputs
- Motion tokens: durations, easings, spring parameters, stagger.
- A motion specification table, one row per animation.
- The implementation, plus evidence: traces, recordings or frame strips, and reduced-motion results.

## Workflow
1. Inventory the current animations, triggers, libraries and state transitions.
2. Diagnose: abruptness, robotic timing, inconsistent easing, layout jumps, lag, excessive duration, needless infinite loops, missing reduced-motion paths.
3. Classify each motion by the motion hierarchy. Cut motion that has no job.
4. Define tokens, then specify each animation.
5. Implement with interruptible primitives (see interruptibility engineering).
6. Test repeated, rapid, interrupted and reversed interactions, at real speed and under reduced motion.
7. Profile expensive motion (Module H). Fix discontinuities and regressions.

## Validation rules
- **C-V1** No jumps. When an animation is interrupted or retargeted, it continues from its current presentation value.
  - Across the interruption point, no frame-to-frame change may exceed 2× the largest frame-to-frame change seen in the uninterrupted run.
  - The value never snaps to the start or end state.
  - Verify with a per-frame trace (`scripts/visual_probe.cjs`, `trace` mode) or the platform's equivalent.
- **C-V2** Velocity continuity. Gesture-driven motion tracks the pointer 1:1 and, on release, continues with the release velocity (spring initial velocity or inertia).
- **C-V3** Input is never blocked. Controls stay operable during motion, and a new input interrupts the current animation. Interactive content is not disabled for a transition unless that is essential.
- **C-V4** Timing comes from tokens. Feedback starts within one frame of the input.
  - Default ranges follow the Material 3 duration tokens: short 50–200 ms, medium 250–400 ms, long 450–600 ms.
  - Motion longer than 600 ms must be narrative, skippable, and never block a task.
- **C-V5** Reduced motion. Under the OS setting, non-essential motion is removed, reduced or replaced (see reduced-motion substitutions). State changes stay perceivable, and no information is carried by motion alone. Honouring the setting also meets SC 2.3.3 Animation from Interactions (AAA): motion triggered by interaction can be disabled unless it is essential.
- **C-V6** Loops are justified. An infinite animation must have a purpose. It pauses when offscreen, when the page or app is hidden, and under reduced motion. Auto-starting motion longer than 5 s that runs alongside other content has a pause, stop or hide control (SC 2.2.2).
- **C-V7** No dangerous flashing. Nothing flashes more than three times in any one second unless below the general and red flash thresholds (SC 2.3.1).
- **C-V8** Cheap properties by default. On the web, animate transform and opacity. Layout- and paint-triggering properties, filters and blur need profiling evidence (Module H).
- **C-V9** Frame-rate independence. Progress comes from timestamps (the `requestAnimationFrame` timestamp, the platform clock or the engine delta), not from frame counts. Verify at 60 Hz and at a high refresh rate where possible.
- **C-V10** No layout shift. Animation must not shift surrounding layout unexpectedly. Prefer transforms, and reserve space for entering content.

## Motion specification
For each motion define:
- trigger, plus initial and final states;
- the properties animated;
- duration and delay, or spring parameters;
- easing curve;
- stagger and orchestration;
- interruption and reversal behaviour;
- the reduced-motion alternative;
- performance-sensitive properties;
- an acceptance test, such as "interrupt at 50 %: no jump (C-V1)".

## Motion hierarchy
1. **Feedback:** immediate response to input.
2. **Transition:** explains movement between states.
3. **Emphasis:** directs attention briefly.
4. **Ambient:** subtle atmosphere, never essential. First to go in lower tiers and under reduced motion.
5. **Narrative / hero:** expressive sequences for onboarding or focal moments. Skippable.

## Tokens and natural motion
- **Durations:** the Material 3 tokens are a sound default when the project has none. M3 now marks this easing and duration system as no longer maintained (M3 Expressive moved components to springs), but it is still used for transitions:
  - short1–4: 50 / 100 / 150 / 200 ms;
  - medium1–4: 250 / 300 / 350 / 400 ms;
  - long1–4: 450 / 500 / 550 / 600 ms.
  - Scale duration with distance travelled and with the size of the element.
- **Easing:**
  - entering elements decelerate: M3 emphasized decelerate is `cubic-bezier(0.05, 0.7, 0.1, 1)`;
  - exiting elements accelerate: M3 emphasized accelerate is `cubic-bezier(0.3, 0, 0.8, 0.15)`;
  - on-screen moves use a standard ease;
  - linear is only for constant processes such as progress indicators and rotation.
- **Springs:** Material 3 Expressive moved its motion system to spring physics. Specify a spring as stiffness, damping and mass, or as duration plus bounce where the library supports it (for example Motion's `type: "spring"` with `bounce`). Use overshoot only when it fits the character.
- **Natural motion:**
  - use continuity, anticipation, follow-through, overlapping action, arcs, damping, inertia and consistent spatial rules;
  - elements leave the way they came;
  - avoid robotic linear movement, abrupt snapping, accidental overshoot and inconsistent timing.
- **Choreography:**
  - lead with the focal element;
  - use small, consistent staggers;
  - keep the whole sequence within its token budget;
  - limit the number of simultaneous movers.

## Interruptibility engineering
- **Web:**
  - CSS transitions retarget from the current value when interrupted, so use them for state-driven UI.
  - CSS keyframe animations restart instead of retargeting, so do not use them for interruptible interaction.
  - With the Web Animations API, start the new animation from the current computed value, or call `commitStyles()` and then `cancel()`. `reverse()` and `updatePlaybackRate()` are available.
- **Motion (motion.dev), React:**
  - Animating to a new target retargets from the current value and velocity.
  - Use `layout` animations for layout changes (FLIP).
  - Use `MotionConfig reducedMotion="user"` or `useReducedMotion` for reduced motion. Check the installed version's API.
- **GSAP:**
  - `overwrite: "auto"` handles conflicting tweens;
  - timelines support `reverse()`;
  - `gsap.quickTo()` suits values that are retargeted often;
  - `gsap.matchMedia()` handles reduced-motion and breakpoint variants;
  - `gsap.context()` and `revert()` handle clean-up.
  - GSAP is free under its standard licence, including commercial use. The licence prohibits using it in no-code visual animation builders that compete with Webflow (checked 2026-12-20; verify the current terms).
- **iOS:**
  - SwiftUI spring animations retarget smoothly.
  - In UIKit, use `UIViewPropertyAnimator` for interruptible, reversible and scrubbable animations.
- **Android:**
  - In Compose, `Animatable.animateTo` continues from the current value and velocity, and `animate*AsState` retargets.
  - In Views, use `SpringAnimation` (androidx.dynamicanimation) for physics-based retargeting.
- **Engines:** blend between animation states (blend trees, crossfades). Never hard-cut poses except at intentional cuts.

## Scroll, gesture, parallax and camera
- **Scroll-driven animation:**
  - CSS `animation-timeline: scroll()` / `view()` is Baseline 2026 (newly available).
  - Gate it with `@supports (animation-timeline: scroll())`.
  - Declare it after the `animation` shorthand, because the shorthand resets it.
- **Scroll behaviour:** never hijack native scrolling by default. Use passive listeners, and do no layout reads inside scroll handlers.
- **Gesture:**
  - track 1:1 during the drag;
  - on release, project the end point from velocity and settle with a spring;
  - define flick thresholds.
- **View changes:** use View Transitions (`document.startViewTransition`, with feature detection) or FLIP for shared-element and layout changes.
- **Parallax:** speed is proportional to depth, with bounded amplitude. Disable it under reduced motion, and keep it off frequently used screens.
- **Camera:**
  - use one virtual lens per sequence;
  - ease into and out of holds;
  - avoid roll unless it is intentional;
  - keep sustained oscillation and peripheral motion out of reading areas (Apple HIG motion guidance).

## Morphing, multi-layer and procedural motion
- **Morphing:** shapes need compatible point structures. Use a morph library such as GSAP MorphSVG, or design-matched shapes.
- **Multi-layer:** give each layer its own clear role (foreground action, midground context, background atmosphere). Keep the timing offsets intentional.
- **Procedural:**
  - noise- or physics-driven, with a seed, bounded amplitude and time-based progress;
  - it must still respect reduced motion and the tier settings.

## Character and 3D motion
- Plan rig hierarchy, constraints, root motion, weight, silhouette readability, timing, camera relation and loop seams.
- Check for foot sliding, joint deformation, clipping, jitter and discontinuities.
- Loops must match in pose and velocity at the seam.

## Reduced motion signals
| Platform | Read | Notes |
|---|---|---|
| Web | `matchMedia('(prefers-reduced-motion: reduce)')` and its `change` event | Baseline widely available. Android 9+ exposes it as "Remove animations". |
| iOS / iPadOS | SwiftUI `@Environment(\.accessibilityReduceMotion)`; UIKit `UIAccessibility.isReduceMotionEnabled` and its change notification | Also respect Reduce Transparency |
| Android | `ValueAnimator.areAnimatorsEnabled()` (API 26+) | False when the animator duration scale is 0 or Battery Saver is on |
| Flutter | `MediaQueryData.disableAnimations` and `AccessibilityFeatures.reduceMotion` | iOS Reduce Motion maps to `reduceMotion`, so check both |
| React Native | `AccessibilityInfo.isReduceMotionEnabled()` and the `reduceMotionChanged` event | Subscribe to changes; don't read the setting only at start-up |
| GSAP / Motion | `gsap.matchMedia()`; `MotionConfig reducedMotion="user"`, `useReducedMotion` | — |

## Reduced-motion substitutions
These follow the Apple HIG accessibility guidance:
- replace slides and zooms with fades or instant changes;
- remove z-depth animation and parallax;
- do not animate into or out of blur;
- tighten springs (no overshoot), or track gestures 1:1;
- stop auto-play loops and show a static frame.

## Performance
- Prefer transform and opacity. Use `will-change` sparingly, because every layer costs memory.
- Avoid animating large filters or blur continuously without profiling.
- Pause offscreen work (`IntersectionObserver`) and hidden-page work (`visibilitychange`). Note that `requestAnimationFrame` already pauses in background tabs.
- Batch DOM reads before writes, and never read layout inside an animation loop.
- Avoid unnecessary infinite loops and animation-caused layout shifts.
- Respect frame budgets and device refresh rates (Module H).

## QA
- Inspect at actual speed, frame by frame around transitions, on target device classes, and under reduced-motion settings.
- Interruption protocol:
  1. Start the animation.
  2. Interrupt it at about 50 %.
  3. Reverse it.
  4. Toggle rapidly 10 times.
  5. Confirm the final state is correct, no animation is left running, and C-V1 holds.
