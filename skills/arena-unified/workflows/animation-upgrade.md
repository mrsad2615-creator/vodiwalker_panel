# Workflow: Animation Upgrade

**Purpose:** turn ad-hoc or weak motion into a coherent, interruptible, accessible, performant motion system.

**Use when:** the request concerns transitions, micro-interactions, choreography, scroll or gesture motion, character or camera animation, or motion that "feels off".

**Mode:** build.

## Inputs
- The project.
- Current animations.
- Motion character (Module A).
- Target refresh rates and devices.

## Steps
| # | Step | Stage | Modules |
|---|---|---|---|
| 1 | Inventory current animations, triggers, libraries (with versions) and state transitions. Count running loops at rest. | L2–L3 | C, H |
| 2 | Identify motion problems: abruptness, robotic timing, inconsistent easing, layout jumps, lag, excessive duration, needless loops, missing reduced-motion paths. | L4 | C, I |
| 3 | Define a shared motion language and token set (durations, easings, springs, stagger). | L5 | A, C |
| 4 | Specify each animation's trigger, properties, timing, easing, interruption, reduced-motion behaviour and acceptance test. | L6 | C |
| 5 | Implement using supported APIs in the existing stack, with interruptible primitives. | L7 | C |
| 6 | Test repeated, rapid, interrupted and reversed interactions using the interruption protocol (C-V1 to C-V3). | L8 | C, I |
| 7 | Inspect actual playback at real speed. Profile expensive effects where possible (C-V8, Module H). | L9 | H, I |
| 8 | Verify accessibility and fallback behaviour: reduced motion, pause controls, flashing (C-V5 to C-V7). | L8–L9 | C, I |
| 9 | Fix motion discontinuities and regressions. | L10 | C |
| 10 | Document measured and unmeasured performance. Run `workflows/final-validation.md`. | L11–L12 | H, I |

## Exit gates
- QG4 Motion: every C-V rule has evidence.
- QG6 Performance, at a stated level.
- QG7 Accessibility.
- QG8 Regression.

## Outputs
- Motion tokens and the specification table.
- The implementation.
- Traces or recordings.
- `templates/final-report-template.md`.

## Failure handling
- **The motion cannot be executed or observed here** (for example native-only or engine-only): implement it, label it Implemented, and provide a device test script with the exact interruption protocol.
