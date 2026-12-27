# Module G — Asset Pipeline

This module covers creating, sourcing, adapting, validating and integrating:
- icons, logos (including animated logos), app icons and splash screens;
- illustrations and textures;
- 3D assets and characters;
- backgrounds.

Every asset must be consistent, at the right resolution, licensed, and actually integrated.

Core rules applied: R02, R05, R07, R12, R13. Lifecycle stages: L2, L5–L10.

## Responsibilities
- Inventory the existing assets, and treat brand assets and characters as protected (R02).
- Write asset specifications: formats, sizes, densities, colour space, naming, location.
- Source or create assets in priority order, record their provenance, and confirm licences.
- Process, optimise and integrate assets, then verify them in the running product.

## Inputs
- Brand files and guidelines, if present: logo vectors, clear space, colours, typefaces.
- The art-direction brief (Module A) and the design tokens (Module B).
- Platform targets and the existing asset pipeline: folders, naming, build steps, density buckets.

## Outputs
- Assets in the project's formats and locations, referenced from code or config.
- **Asset manifest** (below): one row per new or modified asset.
- **Preview sheet:** the family side by side, at real sizes, on light and dark surfaces.

## Workflow
1. Inventory the existing assets and pipeline. Hash the protected files, so later checks can prove they are unchanged.
2. Specify each asset: purpose, contexts, sizes, densities, formats, colour space, naming.
3. Source in this priority order:
   - user-provided assets;
   - assets created originally in the project's tools (SVG, code, procedural, 3D);
   - licensed assets, with the licence confirmed for the intended use;
   - AI-generated assets, labelled as such, with the user informed.
4. Process: clean up, optimise (SVGO for SVG; modern raster formats; GPU compression for textures), and export every density.
5. Integrate: wire into code or config and the build. Remove superseded assets only with approval if they were user-authored (R10).
6. Validate with the rules below. Capture runtime screenshots showing each asset in context.

## Validation rules
- **G-V1** Provenance:
  - every new asset has a manifest row whose licence permits the intended use;
  - attribution is preserved where required;
  - an asset with an unknown licence is not shipped; flag it instead.
- **G-V2** Protected assets (logos, characters, signature illustrations) are byte-identical to the baseline (hash check) unless a change was approved.
- **G-V3** Resolution:
  - vector, or raster at every required density;
  - no upscaled blur at 100 % zoom on the highest-density target;
  - no unintended aliasing at small sizes.
- **G-V4** Platform specifications are met (see the platform specifications table).
- **G-V5** Family consistency: one grid, stroke weight, corner treatment, perspective and palette per family. Check on the preview sheet.
- **G-V6** Integration: each asset is referenced and visible at runtime (screenshot evidence). No missing or orphaned assets.
- **G-V7** File weight is within budget. Use modern formats with fallbacks where support requires them; KTX2 for GPU textures.
- **G-V8** Accessibility:
  - meaningful images have text alternatives, and decorative images are hidden from assistive technology;
  - no text is baked into images when it should be live UI text.
- **G-V9** Animated logos:
  - the rest frame and the final frame equal the static logo exactly;
  - the duration is short;
  - under reduced motion the static logo is shown;
  - nothing flashes (SC 2.3.1).
- **G-V10** AI-generated assets:
  - are labelled in the manifest;
  - are inspected for artifacts such as malformed text, hands, symmetry errors and edge halos;
  - never imitate protected IP or a real person's likeness without permission.

## Platform specifications
These were checked against official sources on 2026-12-20. Re-verify them before production use (see `references/research-and-resources.md`).

| Target | Specification |
|---|---|
| Android adaptive icon | Foreground and background layers of 108×108 dp each. The logo should be at least 48×48 dp and must stay inside the 66×66 dp safe zone. The outer 18 dp per side is reserved for masks and effects. A monochrome layer is supported for themed icons (Android 13+); from Android 16 QPR 2 the system themes icons that lack one. Use no baked masks or outer shadows. |
| Android 12+ splash screen (SplashScreen API) | An icon with an icon background is 240×240 dp, visible inside a 160 dp circle. Without a background it is 288×288 dp inside a 192 dp circle. A branded image is 200×80 dp. An animated icon must be an AnimatedVectorDrawable with a 432 dp icon area (four times the adaptive icon), of which the inner 288 dp is visible. Keep the animation to 1,000 ms or less (recommended). |
| Apple app icons (iOS, iPadOS, macOS) | A 1024×1024 px square, unmasked layout: the system applies the mask, so do not pre-round corners or add shadows. Keep the primary content centred. Appearance variants are default, dark, clear and tinted; the system generates any you do not provide. watchOS uses 1088×1088 px; tvOS uses 800×480 px. |
| Web app manifest icons | `purpose` can be `any`, `maskable` or `monochrome`. A maskable icon keeps all important content inside a centred circle of radius 40 % of the icon size, and should be opaque. Prefer separate `any` and `maskable` files: a maskable icon carries safe-zone padding that looks undersized where no mask is applied. A combined `"any maskable"` value is allowed. |

## Icons
- Draw on one grid with consistent keylines, stroke weight, corner radius and terminal style.
- Hint or snap small sizes so strokes land on whole pixels. Provide optical size variants if small sizes degrade.
- **SVG:** optimise it, keep a `viewBox`, use `currentColor` for theming, and give it an accessible name when it is meaningful.
- Mirror directional icons for RTL (Module B).

## Logos
- Never redraw, recolour, re-proportion or "improve" a protected logo. Always use the official vector file.
- Respect the clear space and minimum size from the brand guide. If there is no guide, infer conservative values and state them.
- Variants (mono, reversed, compact) need approval unless they already exist.

## Animated logos
- **Formats:**
  - CSS or SVG with the Web Animations API for simple marks;
  - Lottie (lottie-web, MIT; dotLottie) or Rive (`@rive-app/canvas`, MIT) for designed timelines;
  - AnimatedVectorDrawable for Android splash screens;
  - video only for complex, non-interactive pieces.
- Lottie players do not support every After Effects feature. Verify playback in the target player, not only in the authoring tool.
- The story should resolve to the exact static logo. Keep the motion brief and on-brand; no flashing.
- Provide a static fallback for reduced motion and for player failure.

## Splash and launch screens
- **Android 12+:** the system shows the splash on cold and warm starts. Customise it through the SplashScreen API (see platform specifications), not through a custom splash activity.
- **Apple:** iOS, iPadOS and tvOS show a launch screen. Make it nearly identical to the app's first screen, with no text and no logo unless the logo is a fixed part of that screen. It is not a branding or advertising moment; if a branded splash is needed, show it at the start of onboarding (Apple HIG, Launching).
- **PWA:** browsers derive the splash from the manifest's `name`, `background_color` and icons.
- Keep the splash brief. Never add artificial delay.

## Illustrations, characters and backgrounds
- **Illustrations:** keep a style sheet covering palette tokens, line weight, shading model, perspective and level of detail. Prefer vector.
- **Characters:** a model sheet with turnarounds, expressions and colour callouts. The silhouette, proportions, palette and key features are protected (R02). Keep them consistent across 2D, 3D and animation.
- **Backgrounds:**
  - they must not compete with content;
  - they need text contrast at the worst point (B-V2);
  - provide responsive art-directed crops (`<picture>` with media conditions on the web), light and dark variants, and a reduced-motion static version if animated.

## Textures and 3D assets
- Colour textures are sRGB; data textures (normal, roughness, metalness, AO, masks) are linear (Module E).
- Use power-of-two sizes where mipmapping or compression requires them. Check tiling seams by offsetting the texture 50 %.
- **Web 3D delivery:** glTF 2.0 / GLB, validated with the Khronos glTF Validator. Compress with Draco or meshopt geometry and KTX2 textures. Use metres and +Y up.

## Licensing quick reference
Always confirm the exact licence text for the specific asset and version.

| Licence | Practical meaning |
|---|---|
| CC0 / public domain | Free use. Attribution is appreciated but not required. |
| CC BY | Attribution required. |
| CC BY-SA | Attribution required; derivatives must carry the same licence. |
| CC …-NC | Non-commercial use only. Not for commercial products. |
| CC …-ND | No derivatives: the asset cannot be modified. |
| SIL OFL 1.1 (fonts) | Use, embed, bundle and modify. Do not sell the font by itself. Reserved Font Names restrict the naming of modified versions. |
| MIT / ISC / Apache-2.0 / BSD (icon sets, code) | Permissive. Keep the copyright and licence notice; Apache-2.0 also carries NOTICE obligations. |
| Stock or marketplace licences | Read seat, usage, redistribution and attribution terms. Paid licences need approval (R10). |
| Unknown or unclear | Do not ship. Ask the user or replace the asset. |

## Asset manifest
| Path | Type | Source (URL or "original" or "user") | Author | Licence | Version / date | Modifications | Generated (tool) | Used in |
|---|---|---|---|---|---|---|---|---|
