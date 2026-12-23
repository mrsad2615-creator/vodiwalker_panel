# Module A — Creative and Art Direction

Translate user intent into a distinctive, coherent visual direction without imposing a generic aesthetic. There is no universal aesthetic: the right direction is the one that fits this product, audience, content and identity.

Core rules applied: R01, R02, R05, R07, R11, R13 (SKILL.md §2). Lifecycle stages: L1, L5, L9.

## Responsibilities
- Decode the request into the intent record (SKILL.md §5), including vague quality words.
- Inventory and lock the protected identity (R02).
- Classify every reference by role and extract only those attributes.
- Choose a visual language deliberately and establish hierarchy before decoration.
- Write the art-direction brief that Modules B–G implement, and judge the result against it at L9.

## Inputs
- Intent record and task mode.
- Project inspection: screens, tokens, brand files, existing motion, asset folders.
- References supplied by the user, with any notes on what they like.
- Stack, device and budget constraints from L2–L3 (Modules H and F decide feasibility).

## Outputs
- **Identity inventory:** each protected element with an observable check.
- **Reference attribute map:** reference → role → attributes → preserve / adapt / ignore.
- **Direction decision:** candidates scored with the matrix below, and the reason for the choice.
- **Art-direction brief** (the v1 required output, kept):
  - Design thesis (one or two sentences).
  - Preserve / refine / introduce, with removals only if authorised.
  - Composition and hierarchy.
  - Palette and typography intent.
  - Material and lighting language.
  - Motion character.
  - Signature visual moment.
  - Technical risks and fallbacks.
  - Acceptance criteria, measurable where possible.

## Workflow
1. **Brief.** Establish:
   - product purpose and audience;
   - context of use and emotional tone;
   - existing identity and protected elements;
   - references and the exact attributes to extract;
   - content hierarchy and the primary user action;
   - platform, device, framework and technical constraints;
   - the required deliverable and its acceptance criteria.
2. **Identity inventory.** For each signature element, define the evidence that will prove it unchanged:
   - logo: geometry, clear space, colours, file hash;
   - named characters: silhouette, proportions, palette, key features;
   - illustration style; typefaces; brand palette roles; iconography family;
   - layout skeleton and navigation model;
   - established motion signatures.
3. **Decode** vague quality words with the request decoder. Turn each into concrete levers and acceptance criteria.
4. **Analyse references** by role, using the reference role table.
5. **Generate directions.** Draft two or three candidate directions and score them with the matrix. Show them to the user only if they asked for options. Select the best balanced direction, not the loudest one.
6. **Write the brief** and its acceptance criteria. Check feasibility with Module H, and with Module F when shaders are involved.
7. **Review at L9.** Compare screenshots, motion traces or renders against the brief. Record every mismatch as a defect (Module I).

## Validation rules
- **A-V1** Every protected element has an observable check, and the check passes after implementation (QG2). Examples: hash unchanged, token value unchanged, text content unchanged, layout order unchanged.
- **A-V2** Every reference has a role and an attribute list. No reference-owned asset appears in the output unless the user owns it and asked for it: logo, character, copy, photo, distinctive illustration.
- **A-V3** The design thesis is one or two sentences and names the objective it serves.
- **A-V4** The primary action or focal point is identifiable in a squint test (a blurred or downscaled screenshot). Record the observation.
- **A-V5** Every signature or hero effect names the focal point or story it supports.
- **A-V6** The chosen direction is feasible in the detected stack within the budget. If it is not, downgrade it or flag it before L7.

## Art-direction principles
1. Define a visual thesis in one or two sentences.
2. Choose a coherent visual language; do not combine styles merely because each looks impressive.
3. Establish hierarchy before decoration.
4. Use contrast, scale, rhythm, negative space, color, material and light intentionally.
5. Preserve recognizable brand signatures unless a redesign is explicitly requested.
6. Avoid trend imitation without a product-specific reason.
7. Distinguish reference analysis from copying. Analyse composition, palette, typography, lighting, material, camera, motion and density separately.
8. Make every hero effect support a focal point or story.

## Request decoder
Apply levers in order of impact, then stop when the acceptance criteria are met. Prefer fewer, better changes.

| Request | Usually means | Levers, highest impact first | Watch-outs |
|---|---|---|---|
| "More professional" | Consistency, restraint, trust | One spacing scale and alignment grid · a clear type scale with fewer sizes and weights · palette reduced to roles with one accent · one icon family · complete states and feedback · real-content handling (truncation, empty states) · remove decorative noise | Professional does not mean grey or generic; keep the personality signatures |
| "More premium" / "luxury" | Precision, calm, material quality | Generous negative space · refined typography (leading, tracking, fewer weights) · restrained palette with considered material depth · fewer, slower, softer motion moments · optical alignment and hairline precision | "Elegant" low contrast that fails §9 · heavy blur cost · gold clichés |
| "More cinematic" | Composition, light, depth, camera, atmosphere, motion | **Composition:** one strong focal point, deliberate framing, foreground/midground/background layers · **Light:** motivated key, fill and rim; contrast; colour-temperature contrast · **Depth:** atmospheric perspective, depth of field, parallax, scale cues · **Camera:** deliberate push-in, dolly or orbit with eased holds, one consistent virtual lens · **Atmosphere:** haze, restrained particles or grain, colour grade · **Motion:** choreographed sequences with anticipation and holds, few simultaneous movers | Motion sickness (designed reduced-motion alternative required) · post-processing cost · legibility over imagery · never on frequent utility interactions |
| "More modern" | Current platform idioms | Verify current platform guidelines (see `references/research-and-resources.md`) · less chrome, more spacing · purposeful motion · variable or contemporary type | Trend-chasing without a product reason (principle 6) |
| "Cleaner" / "minimal" | Less competition for attention | Remove before adding · strengthen the grid · one emphasis per region | Losing affordances: controls must still look operable |
| "More playful" / "friendly" | Warmth, softness, delight | Rounder shapes · warmer palette · springs with modest overshoot · illustration | Readability and seriousness of the content |
| "Make it pop" / "wow" | One memorable moment | One signature moment tied to the focal point, within budget | Global effects everywhere; flashing (§9) |
| "Keep the identity" / "same but better" | Execution quality only | Identity inventory locked (A-V1) · improve alignment, spacing rhythm, type rendering, contrast, motion polish, asset resolution | Any change to a protected element requires approval (R10) |
| "Like `<reference>`" | Specific attributes of the reference | Run the reference analysis · `workflows/reference-reconstruction.md` | Cloning brand expression, layouts or assets |

If the decoded meaning has several plausible readings that materially change the result, ask one question (R11) with a recommended default. Otherwise state the reading and proceed.

## Reference roles
A reference can have several roles. Default to the role the user's words imply. Ask only if the role is ambiguous and the answer changes the result.

| Role | Extract | Never take |
|---|---|---|
| Style | Palette relationships, shape language, texture, rendering style, density | The artwork itself, brand marks |
| Layout | Grid, hierarchy order, spacing rhythm, density, alignment | Exact content and copy |
| Lighting | Key direction, contrast ratio, colour temperature, shadow softness, time of day | — |
| Animation | Timing, easing character, choreography, stagger logic, physics feel | Proprietary character animation |
| Character | Proportion approach, silhouette clarity, expression range, rendering style | The character (protected IP) |
| Material | Surface response: roughness, metalness, translucency, subsurface, wear | Textures from copyrighted sources |
| Component | Anatomy, states, interaction pattern | Brand-specific styling details |
| Quality benchmark | Polish level, detail density, smoothness; these become acceptance criteria | Nothing visual is copied |

## Visual direction matrix
Score each candidate direction from 1 to 5 on these criteria (from v1):
- identity fit;
- clarity and usability;
- distinctiveness;
- emotional fit;
- feasibility in the actual stack;
- performance cost (5 = cheapest);
- accessibility;
- maintainability.

A 1 in identity fit, accessibility or feasibility disqualifies the direction unless the user accepts the trade-off explicitly.

| Direction | Signals | Typical techniques | Main risks | Avoid when |
|---|---|---|---|---|
| Minimal premium | Whitespace, restraint, precise type | Strict grid, one accent, subtle elevation, micro-interactions | Low contrast, emptiness | Dense expert tools that need data density |
| Cinematic | Dramatic light, depth, choreography | Layered parallax, light gradients, camera moves, grading | Cost, motion sickness, legibility | Frequent utility interactions |
| Futuristic | Luminous accents, technical type, grids | Emissive lines, restrained glow, tabular numerals | Neon overload, contrast failures | Trust-critical flows, if the effect is gimmicky |
| Experimental | Unconventional layout or type, generative visuals | Procedural graphics, kinetic type | Usability | Core task flows |
| Realistic | PBR materials, photographic light | IBL, physically plausible values, tone mapping | Uncanny or cheap when under-executed; cost | When the stack cannot hold the frame budget |
| Stylized 3D | Simplified forms, toon or soft shading | Ramp shading, outlines, bold palette | Mismatch with 2D UI | No shared palette or token bridge |
| Editorial | Typographic hierarchy, imagery-led | Strong grid, art-directed crops | Long text on mobile | Reflow is not designed |
| Luxury | Neutral or dark canvas, high-contrast serif type, metallic accents | Slow motion, fine rules, rich imagery | Legibility, clichés | Contrast cannot be met |
| Hybrid | One dominant language plus one supporting | Explicit rules for where each applies | Incoherence | No written rule for the mix |
