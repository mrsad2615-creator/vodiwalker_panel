# Module B — Visual Design Engineering

Implement the art direction as a system that is consistent across the whole product: composition, typography, colour, spacing, grids, responsive layout, icons in UI, illustration placement, materials, glass, depth, lighting cues, tokens and components.

Core rules applied: R02, R06, R07, R09. Lifecycle stages: L4–L10.

## Responsibilities
- Audit and extend the existing token layer rather than replacing it.
- Implement composition, hierarchy, type, colour, spacing and materials from the brief (Module A).
- Make every changed component complete: states, responsive rules, semantics and motion hooks.
- Keep untouched screens consistent with changed ones.

## Inputs
- The art-direction brief and identity inventory (Module A).
- Existing tokens, theme files, component library and platform conventions.
- Real content: longest strings, empty and error data, the scripts in use (Latin, Persian/Arabic and others).

## Outputs
- A token diff (added, changed and unchanged roles) or a new token set if none exists.
- Implemented components and screens.
- An evidence set: screenshots per state and size, plus contrast and target measurements (Module I).

## Workflow
1. Inventory the tokens and hard-coded values in the files to be changed.
2. Map values to roles and identify drift: near-duplicate colours, off-scale spacing, stray radii.
3. Define or adjust the scales: spacing, type, radius, elevation, motion. Keep protected brand values exactly.
4. Apply them to components, then to screens. Fix hierarchy before adding decoration.
5. Verify across states, sizes, themes and scripts. Run the validation rules below and record the evidence.

## Validation rules
- **B-V1** Changed code uses the token layer: no new raw colour, spacing or radius values outside it where the project has tokens. Check with a grep over the diff.
- **B-V2** Text contrast ≥ 4.5:1, or ≥ 3:1 for large text: at least 18 pt (24 CSS px) regular, or 14 pt (about 18.67 CSS px) bold. UI component boundaries, states, focus indicators and meaningful graphics ≥ 3:1 (WCAG 2.2 SC 1.4.3, 1.4.11). Measure against the worst-case rendered background.
- **B-V3** Pointer targets ≥ 24×24 CSS px (SC 2.5.8, or one of its exceptions). Touch targets are designed to 44×44 pt on Apple platforms and 48×48 dp on Android.
- **B-V4** At 320 CSS px width there is no two-dimensional scrolling, except for content that needs it, such as maps and wide data tables (SC 1.4.10).
- **B-V5** Text can be resized to 200% without loss of content or function (SC 1.4.4). Do not use type sizes made only of viewport units.
- **B-V6** Every changed component has all applicable states defined and reachable: default, hover, focus-visible, pressed, disabled, loading, error, success, empty and overflow.
- **B-V7** Fonts cover every script and glyph used. No fallback glyph boxes ("tofu"). Check by rendering real strings; see the script coverage check below.
- **B-V8** RTL uses logical properties. Directional icons are mirrored; culturally or semantically fixed symbols are not. Mixed-direction text is isolated.
- **B-V9** Consistency: the same component looks and behaves the same on every screen where it appears. Check this against an inventory sheet.
- **B-V10** Information is never conveyed by colour alone (SC 1.4.1). Check states with a colour-vision-deficiency simulation.

## System foundations (tokens)
Create or audit reusable tokens for:
- colour roles: canvas, surface, elevated surface, text, muted text, border, accent, focus, semantic states;
- typography: families, weights, sizes, line heights, letter spacing, language scripts, numeral style;
- spacing scale and layout grid (a 4- or 8-unit base is common; follow the project's existing base);
- radius, border, elevation, shadow, blur and material;
- icon sizes, stroke weights, alignment and optical corrections;
- breakpoints and responsive behaviour;
- component states and interaction feedback;
- motion durations and easings, defined in Module C and stored as tokens.

## Composition and hierarchy
- Use size, weight, contrast, placement, whitespace, grouping and repetition to guide attention.
- Each region has one primary emphasis. Keep content readable over imagery and effects.
- Align to a grid. Use optical alignment where geometry misleads the eye: icons in circles, play triangles, numerals.
- At rest, snap transforms to whole device pixels. Fractional translation blurs text and hairlines.

## Typography
- Select fonts with correct language and glyph coverage. Avoid excessive families and arbitrary weights.
- Use a type scale with a consistent ratio and as few steps as the hierarchy needs.
- Latin body text reads comfortably at about 45–75 characters per line (a typographic convention). Check real text lengths, truncation, wrapping and accessibility scaling.
- Use tabular numerals for changing or aligned numbers (`font-variant-numeric: tabular-nums` on the web).
- **Persian, Arabic and other RTL scripts:**
  - Verify shaping, baseline, numerals (localised digits where appropriate), punctuation and mixed-direction text.
  - Preserve the zero-width non-joiner (U+200C, نیم‌فاصله) through the whole text pipeline.
  - Do not apply letter-spacing to cursive scripts; it can break joining.
  - Arabic-script text usually needs more line height than Latin. Tune it with real strings rather than copying Latin values.
- **Script coverage check:** render the real strings in the target font and confirm that no fallback is used. In a browser, compare `measureText` widths of the string in `"Target", monospace` and `"Target", serif`; if the widths differ, a fallback font was used. Then confirm visually in a screenshot.

## Colour and contrast
- Define semantic roles rather than scattered hex values. Brand values are protected (R02).
- Validate every text/background and component/background pair with the WCAG formula (Module I).
- Check colour-blind-safe differentiation (for example with Chrome DevTools > Rendering > Emulate vision deficiencies).
- Avoid uncontrolled neon, gradients and glow.
- Dark themes are designed, not inverted:
  - express elevation through surface lightness;
  - avoid maximum-contrast pure white on pure black for long text;
  - re-check every pair.
- Keep states distinguishable in light, dark and high-contrast modes (`prefers-contrast` on the web, the platform's increase-contrast settings on native).

## Components
For each reusable component define:
- purpose and anatomy;
- variants and sizes;
- states (B-V6);
- responsive rules;
- accessibility semantics: role, name, value and focus order;
- motion behaviour (Module C);
- empty and overflow behaviour.

Controls must work. Decorative controls that do nothing are defects.

## Glass, blur, glow and depth
Use these as materials within the hierarchy, not as universal decoration.
- **Blur cost** grows with the blurred area and the radius. Use `backdrop-filter` on small surfaces, never full-screen by default (Module H).
- **Contrast:** measure text contrast against the worst-case content behind the glass.
- **Opaque fallback:** provide one with `@supports not (backdrop-filter: blur(1px))`, for `prefers-reduced-transparency: reduce` where supported, and for Reduce Transparency on Apple platforms. With Reduce Transparency, surfaces become mostly opaque.
- **Depth cues:** shadows, elevation, light direction. Keep them consistent: one light direction per product.

## Icons in UI
- Use one family per product, on a consistent grid, stroke weight, corner treatment and perspective.
- Take sizes from tokens. On the web, use `currentColor` for theming.
- Give each icon-only control an accessible name.
- Mirror directional icons in RTL.
- Asset production and licensing are covered in Module G.

## Responsive and RTL
- Test actual content at narrow and wide sizes: at least 320 px, a common phone width, and tablet and desktop if they are supported.
- Respect safe areas (`env(safe-area-inset-*)` on the web).
- Use dynamic viewport units (`dvh`, `svh`) where mobile browser chrome changes the height.
- Use container queries for components that live in variable-width containers.
- For RTL:
  - use logical start/end properties;
  - verify icon direction and navigation semantics;
  - do not mirror culturally or semantically fixed symbols blindly, such as clocks, media playback or logos.

## Avoid
- Random spacing and inconsistent radii.
- Unexplained gradients and excessive shadows.
- Generic dashboard card overload.
- Decorative controls that do nothing.
- Inconsistent icon families.
- Text embedded in images when it should be accessible UI text.
- Layout changes that erase the established product identity.
