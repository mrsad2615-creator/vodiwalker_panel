# Module E — 3D Graphics and Scene Engineering

Scope:
- modeling, including procedural geometry;
- topology, UVs, materials and texturing;
- rigging and character animation;
- lighting, cameras and scene composition;
- real-time and offline rendering;
- simulation, LOD and runtime optimisation.

Core rules applied: R03, R05, R06, R08. Lifecycle stages: L2–L10.

## Responsibilities
- Plan the scene before building it: renderer, units, camera, light, materials, budgets.
- Build or integrate assets with correct scale, colour management and topology.
- Light and frame the scene for the brief (Module A). Animate and simulate within the budgets.
- Optimise and validate through measurement and renders, never through claims.

## Inputs
- The brief: composition, material and lighting language, signature moment.
- The detected engine or renderer and its version (L3), plus target hardware and frame budget (Module H).
- Existing assets: models, textures, rigs, scenes, and their source files.

## Outputs
- A scene plan, plus the implemented scene or assets.
- Renders or screenshots from defined cameras.
- A budget report: draw calls, triangles, texture memory, frame time, with the evidence level.
- Asset manifest entries for any new assets (Module G).

## Workflow
1. Write the scene plan (see below).
2. Block out with primitives at the correct scale. Lock the camera framing early.
3. Set up materials and lighting with colour management, then the exposure and tone mapping.
4. Add the animation, rig or simulation.
5. Optimise: instancing, merging, LOD, compression, baking.
6. Render or run, then measure and inspect from the defined cameras. Iterate.

## Validation rules
- **E-V1** The scene plan is complete before modeling starts.
- **E-V2** Colour management is correct:
  - lighting is computed in linear space;
  - colour textures are sRGB, and data textures (normal, roughness, metalness, AO) are linear;
  - the output transform and tone mapping are chosen deliberately and applied exactly once.
- **E-V3** Units and scale are consistent. glTF uses metres in a right-handed, +Y-up coordinate system. Imported assets match the scene scale.
- **E-V4** Assets pass their checks: normals, UVs (no unintended overlaps where baking is planned), consistent texel density, naming, pivots. glTF files validate with zero errors (Khronos glTF Validator).
- **E-V5** Draw calls, triangles and texture memory are within the budget for each tier. They are measured with engine statistics (three.js `renderer.info`, the engine profiler) at a stated evidence level.
- **E-V6** Camera:
  - the lens or FOV and the framing are defined;
  - the framing holds at every supported aspect ratio: fit the hero's bounding sphere to the narrower of the two FOVs, refit on resize, and check the projected silhouette in portrait and landscape;
  - no content is sliced by a frame edge the viewer cannot see (a canvas on a page of the same colour): keep it inside the frame, or fade that edge;
  - the near/far ratio is no wider than needed, to avoid z-fighting;
  - moves are eased;
  - the camera never clips through geometry.
- **E-V7** Lighting and exposure are verified on reference frames:
  - no unintended clipped highlights or crushed shadows;
  - shadow resolution and bias are tuned, with no acne and no peter-panning.
- **E-V8** Resources are released on teardown, and repeated mount/unmount cycles do not grow memory (H-V8). In three.js, dispose geometries, materials, textures and render targets. `renderer.info.memory` does not count instance attributes, so also call `InstancedMesh.dispose()`. The counters also miss renderer-owned objects. Measured on r187 with WebGL2: after a full scene disposal the renderer still holds 4 textures and 3 framebuffers from construction, the shared `DFG_LUT` texture once a standard or physical material has rendered, its cached shadow-map depth programs (four in the Test 5 scene: two for each kind of shadow caster), and one buffer after `PMREMGenerator` was used. `renderer.dispose()` frees only `DFG_LUT`; the rest is freed with the context. A component that owns its renderer therefore calls `renderer.dispose()` and then `renderer.forceContextLoss()` on unmount. Judge leaks by growth across cycles, not by absolute zero.
- **E-V9** Static scenes render on demand. A continuous loop runs only while something animates.
- **E-V10** Claims of realism are backed by renders compared with the reference. Complex effects do not equal photorealism.

## Scene planning
Define:
- engine or renderer and its version;
- coordinate convention and scale;
- camera type, lens or FOV, framing and movement;
- lighting design and colour management;
- material model and texture resolution;
- geometry and level-of-detail strategy;
- animation and rig requirements;
- target hardware, frame budget and quality tiers.

## Modeling and procedural geometry
- Shape the silhouette first. Topology must support deformation where characters or soft objects bend.
- On hard surfaces, use bevels to catch light.
- **Procedural workflows** (for example Blender Geometry Nodes or code):
  - make the parameters explicit and reproducible;
  - control randomness with a seed;
  - keep a saved source or a non-destructive graph before applying destructive operations.

## Materials, texturing and UVs
- Use PBR metal/roughness for realism. Stylised shading (ramps, toon, soft) is equally valid when it better serves the direction.
- Keep texel density consistent. Leave UV padding to prevent mip bleeding.
- Pack data channels where the format expects it: the glTF metallicRoughness texture stores roughness in G and metalness in B.
- Compress GPU textures (KTX2 / Basis Universal) and choose the compression mode per texture type. Verify the visual quality after compression.

## Lighting
- Key, fill and rim for readable form. Motivated light sources for cinematic looks.
- Use image-based lighting (HDR environment maps; prefiltered with `PMREMGenerator` in three.js) for believable reflections. Dispose the generator once its map exists; keep only the render target it returns.
- Bake lightmaps or AO for static scenes. Budget the dynamic lights and shadow casters.

## Cameras and composition
- **Lens:**
  - wide lenses add drama and perspective distortion;
  - long lenses compress depth and flatter forms.
- Frame for the focal point, and use depth layering: foreground, subject, background.
- Depth of field has a cost: use it purposefully.
- Camera paths ease in and out, with holds on story beats.
- Respect reduced motion: offer static or cut-based alternatives to sweeping camera moves (Module C).

## Rigging and character animation
- Check:
  - rig hierarchy, joint limits, deformation and weight painting;
  - retargeting and root motion;
  - foot contact, timing and secondary motion;
  - loop continuity (pose and velocity match at the seam).
- Preserve a protected character's silhouette, proportions, palette and key features (R02).

## Rendering
- Choose real-time or offline rendering from the deliverable and its constraints.
- Validate exposure, tone mapping, shadows, reflections, transparency sorting, aliasing and colour management.
- **three.js:**
  - `outputColorSpace` defaults to sRGB, and colour management is on by default;
  - `toneMapping` defaults to `NoToneMapping`; ACES Filmic, AgX and Neutral are available;
  - set `texture.colorSpace = SRGBColorSpace` on colour maps only;
  - `Color.setHex()` and `setStyle()` read sRGB input, but `setRGB()` and `setHSL()` read the working (linear) space unless `SRGBColorSpace` is passed (checked in the r187 source); mixing them washes colours out;
  - `WebGPURenderer` falls back to WebGL 2 automatically (Module F).
- **Offline (Blender):**
  - render from the command line with `blender -b scene.blend -o //out_ -f 1`;
  - options are processed in order, so set `-o` before `-f` or `-a`;
  - record the engine, samples and colour management in the delivery report.
- **Antialiasing:** MSAA for geometry edges; FXAA, SMAA or TAA as post-processing. Check that TAA does not ghost moving objects.

## Simulation
- Bake cloth, fluid and rigid-body simulations for deterministic playback when they are not interactive.
- Interactive physics uses a fixed timestep, decoupled from the render rate.

## LOD and optimisation
- **Draw calls:** instancing (`InstancedMesh`), batching (`BatchedMesh`), or merging static geometry (`BufferGeometryUtils.mergeGeometries`).
- **LOD:** `THREE.LOD`, or the engine's LOD groups. Mesh simplification for distant tiers.
- **Culling:** frustum culling (on by default in three.js), occlusion culling in engines, and distance limits.
- **Textures:** atlases, compression (KTX2), mipmaps, and resolution per tier.
- **Geometry:** compression with Draco or meshopt. @gltf-transform/cli offers optimisation commands; check its `--help` for the installed version.
- Bake lighting and shadows where the scene is static. Simplify shaders for the lower tiers.
- Measure before and after under the same conditions (R08):
  - `renderer.info.render.calls` and `.triangles`, and `renderer.info.memory`;
  - with multipass rendering, set `renderer.info.autoReset = false` and reset per frame.
