# Design system

## Identity

**NEXUS CORE** is an aperture: four interrupted concentric rings closing on a four-point champagne
star with an ivory core. It reads as an instrument, not a brain icon, and it survives at 24 dp because
the silhouette carries the recognition, not the detail.

## Palette

| Token | Hex | Role |
| --- | --- | --- |
| `background` | `#090911` | Premium Dark canvas |
| `surface` | `#171326` | cards, bars, sheets |
| `accent` | `#7546F5` | primary action, selected state, focus ring |
| `accentSoft` | `#B99AFF` | accent text on dark, secondary data series |
| `gold` | `#D8B66E` | achievement, baseline marker, the mark's star |
| `ivory` | `#F1E8D6` | primary text on dark, the mark's core |

Premium Light is a derived set: paper canvas, a deepened accent for contrast on light, the same gold
and the same structure. The light theme never reuses a dark value for text.

## Typography

| Family | Use | Licence |
| --- | --- | --- |
| Vazirmatn | all Persian text | OFL 1.1 |
| Space Grotesk | Latin prose and **every numeral** | OFL 1.1 |
| Fraunces | editorial headings and the science panel | OFL 1.1 |

Numerals always use Space Grotesk through `NumeralStyle`, including inside Persian text. Persian type
inherits Latin tabular figures for measurements, which keeps a column of numbers aligned in both
languages. This is a deliberate, documented deviation from the Persian text font, taken because column
alignment matters more than script purity in a measurement table.

## Spacing

A 4 dp base scale: `xs 4`, `sm 8`, `md 12`, `lg 20`, `xl 32`, `xxl 48`. Screens use the named tokens
(`Spacing.*`) rather than raw numbers.

## Radii and elevation

Cards use 20 dp, controls 12–16 dp, chips a full pill. Elevation is replaced by a one-step surface
lightening plus a hairline `border` colour, because shadows on a near-black canvas read as smudges.

## Components

| Component | Contract |
| --- | --- |
| `PrimaryButton` | 52 dp height, full width, one per screen |
| `SecondaryButton` | same height, outline, safe to place twice |
| `HadafCard` | surface, 20 dp radius, optional click role |
| `SectionHeader` | uppercase label, letter-spaced, tertiary colour |
| `MetricTile` | value, unit, label, sample count — the sample count is never omitted |
| `NexusCoreMark` | drawn, not inflated; accepts a progress value between 0 and 1 |
| `Sparkline` | refuses to draw below the minimum point count |
| `ConfirmDialog` | destructive confirmation, never the default action |

## Motion

| Token | Value | Use |
| --- | --- | --- |
| `quick` | 120 ms | state colour, ripple replacement |
| `standard` | 220 ms | screen enter, sheet |
| `reduced` | 0 ms | everything, when reduced motion is on |

Rule: **no motion inside the stimulus area**. An animation under a target changes the time at which a
target is visible, which changes the measurement. The stimulus frame appears in one commit.

## Layout rules

- The stimulus area is a fixed 1:1 box. Rotation cannot change its geometry, so a session started in
  portrait and continued in landscape keeps the same visual angle relationship.
- Every answer is also a labelled button of at least 48 dp. Nothing is canvas-tap-only.
- The session header shows progress, the current level, and a pause control that is always reachable
  with one thumb.
