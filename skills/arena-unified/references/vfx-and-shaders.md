# Modules D and F — VFX, Compositing and Shader Engineering

- Part D covers visual effects.
- Part F covers shaders and GPU programs.

Effects serve the composition, and the shader language and API are chosen by the real environment, never to impress.

Core rules applied: R03, R05, R06, R08, R09. Lifecycle stages: L4–L10.

# Part D — VFX

## D. Responsibilities
- Choose effects by purpose: focus, depth, feedback, atmosphere, material identity or storytelling.
- Design the layering and budgets; implement with bounded resources and tiers.
- Prove that effects keep content legible, safe for photosensitive users, and within the performance budget.

## D. Inputs
- The brief's signature moment and lighting/material language (Module A).
- The renderer and stack (L3), the performance budget and tiers (Module H), and the text and controls the effect sits behind.

## D. Outputs
- **Effect sheet**, one per effect: purpose, layers and order, parameters with defaults and safe ranges, lifetime, budget, tier behaviour, reduced-motion behaviour, fallback.
- **Implementation**, plus evidence: effect on versus off for frame cost, worst-frame contrast, and flash check.

## D. Workflow
1. State the purpose and the focal point each effect supports. Do not stack glow, particles, blur, bloom, chromatic aberration and distortion without a clear hierarchy.
2. Choose the cheapest technique that achieves the look. A baked or static version often wins.
3. Set budgets: maximum particles, passes, render resolution and layers per tier.
4. Implement with pooled, bounded resources and lifecycle clean-up.
5. Measure with the effect off and on; check legibility, flashing, pausing, tiers and reduced motion.

## D. Validation rules
- **D-V1** Each effect names the focal point or story it serves (A-V5).
- **D-V2** The layer order and the maximum number of simultaneous effects are documented.
- **D-V3** Resources are bounded and released:
  - a hard particle cap per tier;
  - pooled allocations;
  - GPU and heap memory return to baseline after repeated mount and unmount cycles.
- **D-V4** Text and controls over an effect keep the B-V2 contrast thresholds at the worst sampled frame.
- **D-V5** Nothing flashes more than three times in any one second unless below the general and red flash thresholds (SC 2.3.1). Avoid saturated red flashing.
- **D-V6** Under reduced motion, decorative motion effects stop or become static. Lower tiers are defined and tested.
- **D-V7** The effect's frame cost (on minus off) is measured at a stated evidence level.
- **D-V8** Effects pause when offscreen or hidden. Static scenes render on demand.

## Effect families and engineering notes
- **Lighting:** key/fill/rim, emissive accents, bloom, volumetric light, dynamic lights.
  - Budget the number of dynamic lights.
  - Bake static lighting.
  - Use light cookies or gradients instead of real volumetrics when that is enough.
- **Bloom and glow:**
  - threshold, intensity and radius;
  - most correct on HDR (linear) input before tone mapping;
  - run blur chains at reduced resolution;
  - in the DOM, prefer pre-rendered glow images over animated `filter` and stacked shadows.
- **Blur:**
  - cost grows with radius and blurred area;
  - downsample first, and use separable, dual-filter or Kawase-style blurs in GPU pipelines;
  - CSS `backdrop-filter` only on small regions.
- **Particles:**
  - live count ≈ spawn rate × lifetime, so cap both;
  - instance or batch them, and pool them;
  - additive blending avoids sorting but increases overdraw;
  - soft particles need depth;
  - deterministic seeds make them reproducible, but check the generated positions. Correlated coordinates collapse a field onto a line: x = i·0.618 and y = i·0.382 (mod 1) gives y = 1 − x. A 2D low-discrepancy sequence such as R2 covers an area evenly. Inspect a rendered frame, because frame-time and contrast checks do not see distribution defects.
- **Volumetrics and atmosphere:** fog, height fog, haze and god rays.
  - Fake them with gradients, cards or post-processing first.
  - Use raymarching only with a measured budget.
- **Reflections:**
  - environment maps and cubemaps are cheap;
  - screen-space reflections are expensive;
  - planar reflections roughly double the scene cost.
- **Distortion and refraction:** sample the scene texture, which needs an extra pass; keep the area small.
- **Materials:** glass, metal, translucency, emissive, subsurface-inspired looks.
- **Post-processing:**
  - typical order: scene → bloom → tone mapping → colour grade → vignette/grain → output transform;
  - merge passes where the engine allows;
  - half-resolution for soft passes;
  - add dithering or noise to prevent banding in gradients.
- **Procedural and energy:** noise fields (value, gradient, fBm), gradients, masks, displacement, signed-distance shapes. Time-based and seeded.
- **Compositing:** layering, alpha, masks and blend modes.
  - Composite in linear light where the pipeline supports it.
  - Use premultiplied alpha consistently, to avoid dark or bright halos.
  - Keep colour spaces correct.
- **Transparency:** sorting problems and overdraw. Minimise the number of large transparent layers.
- **DOM and canvas:**
  - CSS transform/opacity for a few elements;
  - canvas 2D for hundreds of sprites;
  - WebGL for thousands;
  - SVG filters are costly to animate.

## VFX controls
- Expose tunable parameters with sensible defaults and safe ranges.
- Make behaviour deterministic where practical (seeds), with clear lifecycle management: create, pause, resume, dispose.
- Avoid uncontrolled particle counts, permanent GPU allocations and hidden background work.

## Safety and quality
- Do not introduce flashing patterns likely to trigger photosensitive seizures: rapid, high-contrast or saturated-red flashes.
- Respect reduced motion and user settings.
- Effects must not obscure text, controls or critical information.

# Part F — Shaders

## F. Responsibilities
- Pick the shading language and API that the real environment runs.
- Write, compile and execute shaders in the real renderer, with error capture, context-loss handling and fallbacks.
- Document parameters, ranges and cost.

## F. Inputs
- The detected renderer, API, version and shader pipeline (L3), plus target GPUs and devices.
- The effect sheet (Part D) or material specification (Module E).

## F. Outputs
- Shader source integrated into the renderer's material system, or labelled as a standalone prototype (R07).
- **Shader record:** language and version, uniforms with types, units and ranges, coordinate spaces, precision, colour-space assumptions, fallback, measured cost.
- **Evidence:** compile logs, pixel readback or screenshot checks, context-loss test results.

## F. Workflow
1. Identify the rendering API and shader language actually used. Never switch APIs to impress.
2. Define the uniforms, coordinate spaces, precision needs and expected output, including reference values for known inputs.
3. Start with a minimal shader and a known-good fallback.
4. Compile, and capture the logs. Execute in the target renderer, then verify the output by reading back pixels at known coordinates against the reference values.
5. Validate colour space, alpha mode, texture sampling, precision, context loss and platform compatibility.
6. Profile the GPU cost and overdraw. Cap the resolution or DPR, and add quality tiers or graceful fallbacks.
7. Document the parameters and their safe ranges.

## F. Validation rules
- **F-V1** The language and API match the environment matrix below. A WebGPU path always has a WebGL2 or static fallback, because WebGPU availability still varies by browser and OS.
- **F-V2** It compiles in the target:
  - compile and link status are checked;
  - the info logs are captured and contain no errors;
  - there are no WebGL errors other than handled context loss or out-of-memory.
- **F-V3** It executes in the real renderer: pixels read back at known coordinates match the reference values within a stated tolerance, or a screenshot is inspected against criteria. A readback test only proves that the shader matches the reference maths, so also inspect a frame at a non-square aspect: distances computed from raw UVs stretch with the viewport.
- **F-V4** Precision: the shader is safe at `mediump`, or it declares `highp` and the fallback is tested. Query fragment `highp` support with `getShaderPrecisionFormat`.
- **F-V5** Colour space: the inputs and outputs match the renderer's colour management.
  - Colour textures are sRGB-encoded; data textures are linear.
  - In three.js, the output transform is applied once, by the renderer or the output pass.
- **F-V6** Context loss:
  - WebGL: `webglcontextlost` (call `preventDefault()`) and `webglcontextrestored` (recreate the resources). Test with `WEBGL_lose_context`.
  - WebGPU: handle `device.lost`.
- **F-V7** The fallback path is exercised by forcing the failure: missing API, missing extension or failed compile.
- **F-V8** Parameters are documented with safe ranges. The cost is measured, or estimated as shaded pixels × passes with the DPR cap stated.

## Environment → language matrix
| Environment | Language / mechanism | Notes |
|---|---|---|
| Browser, WebGL 1 / 2 | GLSL ES 1.00 / 3.00 | Universal web baseline. Handle context loss. |
| Browser, WebGPU | WGSL | Check `navigator.gpu` and `requestAdapter()`. Fallback required. |
| three.js `WebGLRenderer` | `ShaderMaterial` / `RawShaderMaterial` (GLSL); `onBeforeCompile` to patch built-ins | Respect `outputColorSpace` and the tone mapping settings. With `glslVersion: GLSL3` (r187), declare your own `out` colour and call `linearToOutputTexel()` |
| three.js `WebGPURenderer` | TSL (node materials), transpiled to WGSL or GLSL | Falls back to a WebGL 2 backend automatically. Initialisation is asynchronous, so use `setAnimationLoop`. |
| Android Views / Compose, API 33+ | AGSL through `RuntimeShader`, applied with `RenderEffect.createRuntimeShaderEffect` or `Paint`/`ShaderBrush` | Below API 33, AGSL is unavailable: provide a fallback |
| iOS / macOS, SwiftUI (iOS 17+) | Metal Shading Language `[[ stitchable ]]` functions via `ShaderLibrary` with `colorEffect`, `distortionEffect`, `layerEffect` | UIKit or custom renderers use Metal directly |
| Flutter | GLSL fragment shaders (`.frag`) declared under `shaders:` in `pubspec.yaml`, loaded with `FragmentProgram.fromAsset` | Fragment shaders only; profile on device |
| Unity | HLSL in ShaderLab, or Shader Graph (URP / HDRP) | Use the render pipeline the project already uses |
| Unreal Engine | Material Editor, Custom HLSL nodes, Niagara for VFX | Check the shader complexity view |
| Godot | Godot shading language (`.gdshader`) | — |
| Blender | Shader nodes (Cycles / EEVEE); OSL scripts for Cycles | Offline or look-dev; bake for real-time export |
| Native desktop | HLSL (Direct3D), GLSL / SPIR-V (Vulkan, OpenGL), MSL (Metal) | Validate with the platform toolchain |

## Debugging and verification
- **WebGL:**
  - after compiling, check `getShaderParameter(shader, COMPILE_STATUS)` and `getShaderInfoLog`;
  - after linking, check `getProgramParameter(program, LINK_STATUS)` and `getProgramInfoLog`;
  - avoid synchronous status queries every frame; use `KHR_parallel_shader_compile` where available.
- **three.js:** `renderer.debug.checkShaderErrors` reports compile errors. Use frame captures from browser GPU debuggers or Spector.js.
- **WebGPU:** `shaderModule.getCompilationInfo()`, `device.pushErrorScope('validation')` / `popErrorScope()`, and the `uncapturederror` event.
- **Engines:** the engine's shader compiler output, frame debuggers (Unity Frame Debugger, Unreal shader complexity view), and platform GPU captures.
- **Reference test:** for known uniforms, compute the expected colour on the CPU with the same formula and compare it with the read-back pixels. This is the strongest proof that a shader works in the real renderer.

## Cost, precision and portability
- **Cost:** fragment cost scales with the number of shaded pixels.
  - Example: a 390×844 CSS px viewport at DPR 3 is 1170×2532 ≈ 2.96 M pixels per full-screen pass.
  - Cap the DPR for heavy passes.
  - Render soft effects at half or quarter resolution and upsample.
- **Branching and loops:** avoid dynamic loops and divergent branches in hot paths. Prefer constant loop bounds.
- **Precision:** mobile GPUs commonly run `mediump`. Guard against NaN/Inf, for example in division and in `pow` with a negative base.
- **Derivatives:** built in from WebGL 2 / GLSL ES 3.00; an extension (`OES_standard_derivatives`) in WebGL 1.
- **Lifecycle:** delete programs, buffers and textures on teardown. For WebGL best practice, avoid churning framebuffer and VAO bindings.
