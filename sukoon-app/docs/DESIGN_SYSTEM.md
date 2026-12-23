# SUKOON Design System — "Bespoke Cinematic Spiritual Luxury"

## Foundations

| Token | Value | Use |
|---|---|---|
| Obsidian | `#070A0D` | App floor, deepest layer |
| Obsidian Soft | `#0B1116` | Base surfaces |
| Surface Raised | `#151D25` | Cards |
| Surface Elevated | `#1B2530` | Card gradient top |
| Midnight Blue | `#101B2D` | Sky gradient top |
| Petrol Teal | `#0E3B43` | Atmosphere pools |
| Warm Amber | `#E8A33D` | Primary light, active states |
| Amber Bright | `#F6C268` | Highlights, numerals |
| Refined Copper | `#C97B4A` | Secondary accent, rims |
| Pearl | `#F3EFE7` | Primary text |
| Pearl Dim | `#D9D3C7` | Secondary text |
| Text Muted | `#9AA7B0` | Tertiary text |
| Sage | `#7FBF9E` | Success / goal complete |
| Danger | `#D9695C` | Destructive actions |

Rule: light is *earned* — amber appears only where attention or life exists
(active bead, progress head, primary action). Everything else recedes.

## Typography

| Role | Family | Source |
|---|---|---|
| Display / numerals | Cormorant Garamond (variable) | OFL, bundled |
| Wordmark | Cinzel (variable) | OFL, bundled |
| UI / body (fa + en) | Vazirmatn (variable) | OFL, bundled |
| Arabic dhikr text | Amiri (regular + bold) | OFL, bundled |

Persian is the primary language (RTL), English secondary; Arabic text renders
in Amiri at display sizes with generous line height for diacritics.

## Spacing & shape

4 dp grid: 2 / 4 / 8 / 12 / 16 / 24 / 32 / 48. Radii: 12 / 20 / 28 / 36 / pill.
Cards use a two-stop vertical gradient (Elevated → Raised) with a 1 dp hairline
in `Divider` at 55% — no drop shadows; depth comes from gradient and glow.

## Motion tokens

120 ms instant · 180 fast · 320 base · 560 slow · 900 cinematic.
Easing: emphasized cubic (0.2, 0, 0, 1). Springs only where physicality helps
(the bead strand). All motion respects the three Motion levels:
**Full**, **Subtle** (shorter durations), **Reduced** (static presentation,
interaction fully preserved).

## The 3D bead material

Each pearl is drawn as: contact shadow → deep body (radial gradient) →
upper-left bounce light → lower-right copper rim arc → specular highlight →
secondary micro-reflection. The active bead adds a layered amber halo and a
glow ring. Three material presets: Pearl, Amber, Teal.

## Atmosphere

Layered: midnight-blue → obsidian sky, teal pool, warm core behind the counter,
deterministic star dust, edge vignette, and a drifting particle field that
responds to counting with a gentle impulse.

## Iconography

Hand-drawn Compose/vector glyphs (house, bead strand, book, clock, sliders) and
an original adaptive launcher icon: a luminous three-pearl crescent over a warm
core, with a monochrome layer for themed icons.
