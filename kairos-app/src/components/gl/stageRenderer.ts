import type { StageMetric, StageRange } from '@/lib/stageModel';
import { currentMotionBudget } from '@/lib/deviceTier';
import { getLiveState, subscribeLive, type LiveState } from '@/lib/liveMotion';
import {
  approach, invert, lookAt, mat4, multiply, perspective, rayAabb, rayFromNdc, rayPlaneY, transform4,
  type Vec3,
} from './glMath';
import {
  GL_DPR_CAP, GL_DPR_CAP_REDUCED, anim, boxMesh, bufferNeedsResize, circleLines, FLOOR_FS, FLOOR_VS, GLOW_FS, GLOW_VS, LINE_FS, LINE_VS,
  lineMesh, layoutSize, LIT_FS, LIT_VS, presizeCanvas, quadMesh, setBufferSize, sphereMesh, torusMesh, trimBuffer,
  type Anim, type Mesh, type Program, compileAll,
} from './glKit';
import { MOTE_FS, MOTE_VS, ORB_FS, ORB_VS, seedMesh, SKY_FS, SKY_VS, skyAt, TOWER_FS, TOWER_VS, type SkyColors } from './orbitKit';

/**
 * The command stage renderer — Home's living orbit (R32), real WebGL geometry
 * lit in the shader.
 *
 * - Today: three orbits (tasks, habits, focus) around a glowing light core.
 *   Each orbit's lit arc is the day's real progress and ends in a glass planet;
 *   every completed item is a mote of light drifting inside its arc. Behind it
 *   all, a sky that follows the clock (dawn, day, dusk, night).
 * - 7 / 30 days: glass towers, one row per metric and one column per day, today
 *   at the reading end (left in RTL); a translucent slab marks the goal, the
 *   best day wears a crown of light.
 * - Alive, within a budget (lib/liveMotion): the core breathes, the motes drift
 *   and the camera sways a little while the user reads — up to 60 fps on a rich
 *   budget, 30 on a lean one, 24 when drowsy. It yields entirely while the page
 *   scrolls, rests after two minutes without interaction, and never draws off
 *   screen, in the background, at the light motion level or for reduced motion
 *   (one composed still frame). Transitions (range, selection, drag) run at the
 *   display rate as before. No allocation per frame: scratch vectors only.
 */

export interface StageColumnInput {
  ratio: Record<StageMetric, number>;
  isToday: boolean;
  isBest: boolean;
}

export interface StagePalette {
  tasks: Vec3;
  habits: Vec3;
  focus: Vec3;
  core: Vec3;
  floor: Vec3;
}

export interface StageSceneInput {
  range: StageRange;
  /** Oldest first. */
  columns: StageColumnInput[];
  today: Record<StageMetric, number>;
  /** Completed items today per orbit (one mote each, capped). */
  counts?: Record<StageMetric, number>;
  selected: number | null;
  selectedMetric: StageMetric | null;
  palette: StagePalette;
}

export interface StagePick {
  index?: number;
  metric?: StageMetric;
}

export interface StageRenderer {
  readonly webgl2: boolean;
  update(scene: StageSceneInput): void;
  setReducedMotion(reduced: boolean): void;
  resize(size?: { width: number; height: number }): void;
  /** Frees the drawing buffer while the canvas is hidden and parked (see glKeeper). */
  trim(): void;
  pick(clientX: number, clientY: number): StagePick | null;
  /** CSS-pixel position (relative to the canvas) of a column top or a ring planet; null when off screen. */
  project(target: StagePick): { x: number; y: number } | null;
  orbit(dxPx: number, dyPx: number): void;
  resetOrbit(): void;
  setVisible(visible: boolean): void;
  dispose(): void;
}

const METRICS: StageMetric[] = ['tasks', 'habits', 'focus'];
const ROW_Z: Record<StageMetric, number> = { tasks: 0.78, habits: 0, focus: -0.78 };
const RING_R: Record<StageMetric, number> = { tasks: 1.0, habits: 1.42, focus: 1.84 };
const PHASE: Record<StageMetric, number> = { tasks: 0, habits: 2.1, focus: 4.2 };
const RING_Y = 0.62;
const COLUMN_H = 1.6;
const FOV = (36 * Math.PI) / 180;
const MAX_MOTES = 24;
const TAU = Math.PI * 2;
const UP: Vec3 = [0, 1, 0];

export interface StageRendererOptions {
  /** Called after the WebGL context is lost (the caller swaps in the fallback). */
  onLost?: () => void;
  /** Called after every drawn frame (overlays follow the camera). */
  onFrame?: () => void;
  /** The motion setting at creation (it caps the pixel ratio): the buffer is allocated once, at that size. */
  reducedMotion?: boolean;
}

/** Ambient frame rate for a live phase; 0 = no ambient frames (exported for tests). */
export function ambientFps(live: LiveState, lean: boolean): number {
  if (live.phase === 'rest' || live.scrolling) return 0;
  const cap = lean ? 30 : 60;
  if (live.phase === 'hold') return Math.min(cap, 30);
  if (live.phase === 'drowsy') return Math.min(cap, 24);
  return cap;
}

export function createStageRenderer(canvas: HTMLCanvasElement, options: StageRendererOptions = {}): StageRenderer | null {
  const { onLost, onFrame } = options;
  if (typeof window === 'undefined' || /jsdom/i.test(navigator.userAgent)) return null;
  const attrs: WebGLContextAttributes = { antialias: true, alpha: true, premultipliedAlpha: true, depth: true, powerPreference: 'low-power' };
  let reduced = options.reducedMotion === true;
  // R26: sized before the context exists, so the buffer is allocated once (see glKit.presizeCanvas).
  presizeCanvas(canvas, reduced ? GL_DPR_CAP_REDUCED : GL_DPR_CAP);
  let gl = (canvas.getContext('webgl2', attrs) ?? canvas.getContext('webgl', attrs)) as WebGLRenderingContext | null;
  if (!gl) return null;
  const webgl2 = typeof WebGL2RenderingContext !== 'undefined' && gl instanceof WebGL2RenderingContext;

  let lit: Program, floor: Program, line: Program, glow: Program, sky: Program, orb: Program, tower: Program, mote: Program;
  let box: Mesh, ringTrack: Mesh, ringArc: Mesh, ringHalo: Mesh, sphere: Mesh, quad: Mesh, circle: Mesh, seg: Mesh, seeds: Mesh;

  const init = () => {
    const g = gl!;
    [lit, floor, line, glow, sky, orb, tower, mote] = compileAll(g, [
      { vs: LIT_VS, fs: LIT_FS, attribs: ['aPos', 'aNormal', 'aAngle'], uniforms: ['uViewProj', 'uScale', 'uOffset', 'uColor', 'uEmissive', 'uAlpha', 'uClip', 'uCamPos', 'uLight', 'uTopGlow', 'uBaseShade', 'uFogNear', 'uFogFar'] },
      { vs: FLOOR_VS, fs: FLOOR_FS, attribs: ['aCorner'], uniforms: ['uViewProj', 'uSize', 'uColor', 'uSpot', 'uSpotStrength', 'uAlpha'] },
      { vs: LINE_VS, fs: LINE_FS, attribs: ['aPos'], uniforms: ['uViewProj', 'uScale', 'uOffset', 'uColor', 'uAlpha'] },
      { vs: GLOW_VS, fs: GLOW_FS, attribs: ['aCorner'], uniforms: ['uViewProj', 'uCenter', 'uSize', 'uRight', 'uUp', 'uColor', 'uIntensity', 'uBeam'] },
      { vs: SKY_VS, fs: SKY_FS, attribs: ['aCorner'], uniforms: ['uTop', 'uHorizon', 'uGlow', 'uGlowX', 'uHorizonY', 'uAspect', 'uTime', 'uAlpha'] },
      { vs: ORB_VS, fs: ORB_FS, attribs: ['aPos'], uniforms: ['uViewProj', 'uScale', 'uOffset', 'uColor', 'uCamPos', 'uLight', 'uAlpha', 'uGlass', 'uEmissive', 'uTime'] },
      { vs: TOWER_VS, fs: TOWER_FS, attribs: ['aPos', 'aNormal'], uniforms: ['uViewProj', 'uScale', 'uOffset', 'uColor', 'uCamPos', 'uAlpha', 'uEmissive', 'uTopGlow'] },
      { vs: MOTE_VS, fs: MOTE_FS, attribs: ['aSeed'], uniforms: ['uViewProj', 'uRadius', 'uArc', 'uY', 'uTime', 'uCount', 'uPixel', 'uSize', 'uColor', 'uAlpha'] },
    ]);
    box = boxMesh(g);
    ringTrack = torusMesh(g, 0.018);
    ringArc = torusMesh(g, 0.034);
    ringHalo = torusMesh(g, 0.09, 120, 8);
    sphere = sphereMesh(g, 22, 34);
    quad = quadMesh(g);
    circle = circleLines(g);
    seg = lineMesh(g);
    seeds = seedMesh(g, MAX_MOTES);
  };
  try {
    init();
  } catch (error) {
    // The SVG fallback hides a broken shader from users; say so where it can be fixed.
    if (import.meta.env.DEV) console.warn('[stage] WebGL init failed, using the SVG fallback', error);
    return null;
  }

  // ── State ───────────────────────────────────────────────────────────────
  let scene: StageSceneInput | null = null;
  let visible = true;
  let lost = false;
  let raf = 0;
  let timer: ReturnType<typeof setTimeout> | null = null;
  let last = 0;
  let width = 1;
  let height = 1;
  /** CSS px at the top of the canvas under the stage's floating bar (`--stage-lift`, set by the page's CSS):
   *  the picture is framed in the sky below it — a lens shift, so taps and labels use the same matrices. */
  let lift = 0;
  const view = mat4(), proj = mat4(), viewProj = mat4(), inv = mat4();
  const eye: Vec3 = [0, 2, 5];
  const target: Vec3 = [0, 0, 0];
  const cam = { az: anim(0), el: anim(0.6), dist: anim(5.2), tx: anim(0), ty: anim(0.55) };
  const orbitOffset = { az: 0, el: 0 };
  const mix = anim(0); // 0 = orbits, 1 = terrain
  const rings: Record<StageMetric, Anim> = { tasks: anim(0), habits: anim(0), focus: anim(0) };
  let heights: Anim[] = [];
  let delays: number[] = [];
  let clock = 0;
  /** Seconds of ambient life actually played: frozen while held, so nothing ever jumps. */
  let ambientTime = 0;
  let live: LiveState = getLiveState();
  let layout = { n: 0, spacing: 0.6, width: 0.36 };
  /** The last terrain's columns: kept while the terrain sinks back into the floor. */
  let terrainColumns: StageColumnInput[] = [];
  const skyColors: SkyColors = skyAt(12);
  let skyStamp = -Infinity;

  const columnX = (i: number) => ((layout.n - 1) / 2 - i) * layout.spacing;

  const fitDistance = (halfW: number, halfH: number, halfD: number) => {
    const aspect = width / Math.max(1, height);
    const hfov = 2 * Math.atan(Math.tan(FOV / 2) * aspect);
    const free = 1 - lift / Math.max(1, height);
    return Math.max((halfW + 0.3) / Math.tan(hfov / 2), (halfH + 0.25) / (Math.tan(FOV / 2) * free)) + halfD;
  };

  const retargetCamera = () => {
    if (!scene) return;
    const terrain = scene.range !== 'today';
    const baseAz = terrain ? -0.32 : 0;
    const baseEl = terrain ? (scene.range === 'month' ? 0.7 : 0.58) : 0.66;
    cam.az.t = baseAz + orbitOffset.az;
    cam.el.t = Math.max(0.22, Math.min(1.15, baseEl + orbitOffset.el));
    if (terrain) {
      const halfW = (layout.n * layout.spacing) / 2;
      const sel = scene.selected;
      cam.dist.t = fitDistance(halfW * 0.92, COLUMN_H * 0.55, 1.0) * (sel !== null ? 0.95 : 1);
      cam.tx.t = sel !== null && sel >= 0 && sel < layout.n ? columnX(sel) * 0.18 : 0;
      cam.ty.t = COLUMN_H * 0.42;
    } else {
      cam.dist.t = fitDistance(2.05, 1.1, 0.6) * (scene.selectedMetric ? 0.96 : 1);
      if (scene.selectedMetric) cam.el.t = Math.min(1.15, cam.el.t + 0.06);
      cam.tx.t = 0;
      cam.ty.t = RING_Y * 0.7;
    }
  };

  const currentAmbientFps = () => (reduced || !visible || lost || !scene ? 0 : ambientFps(live, currentMotionBudget() === 'lean'));

  const request = () => {
    if (raf || !visible || lost) return;
    if (timer !== null) { clearTimeout(timer); timer = null; }
    const now = performance.now();
    if (now - last > 120) last = now;
    raf = requestAnimationFrame(frame);
  };

  /** The next ambient frame, spaced for the phase's rate (the display sets the exact moment). */
  const scheduleAmbient = () => {
    if (raf || timer !== null) return;
    const fps = currentAmbientFps();
    if (!fps) return;
    const wait = Math.max(0, 1000 / fps - (performance.now() - last) - 6);
    timer = setTimeout(() => { timer = null; request(); }, wait);
  };

  const step = (a: Anim, rate: number, dt: number): boolean => {
    if (reduced) { a.v = a.t; return false; }
    a.v = approach(a.v, a.t, rate, dt);
    if (Math.abs(a.v - a.t) < 0.002) { a.v = a.t; return false; }
    return true;
  };

  function frame(now: number) {
    raf = 0;
    const dt = Math.min(0.05, Math.max(0, (now - last) / 1000));
    last = now;
    clock += dt;
    if (currentAmbientFps() > 0) ambientTime += dt;
    let busy = false;
    busy = step(cam.az, 7, dt) || busy;
    busy = step(cam.el, 7, dt) || busy;
    busy = step(cam.dist, 6, dt) || busy;
    busy = step(cam.tx, 7, dt) || busy;
    busy = step(cam.ty, 7, dt) || busy;
    busy = step(mix, 6.5, dt) || busy;
    for (const m of METRICS) busy = step(rings[m], 5, dt) || busy;
    for (let i = 0; i < heights.length; i++) {
      if (!reduced && clock < delays[i]) { busy = true; continue; }
      busy = step(heights[i], 9, dt) || busy;
    }
    draw();
    onFrame?.();
    if (busy) request();
    else scheduleAmbient();
  }

  const bind = (mesh: Mesh, size: number, normals: 'none' | 'normal' | 'lit') => {
    const g = gl!;
    g.bindBuffer(g.ARRAY_BUFFER, mesh.pos);
    g.enableVertexAttribArray(0);
    g.vertexAttribPointer(0, size, g.FLOAT, false, 0, 0);
    if (normals !== 'none' && mesh.normal) {
      g.bindBuffer(g.ARRAY_BUFFER, mesh.normal);
      g.enableVertexAttribArray(1);
      g.vertexAttribPointer(1, 3, g.FLOAT, false, 0, 0);
    } else g.disableVertexAttribArray(1);
    if (normals === 'lit' && mesh.angle) {
      g.bindBuffer(g.ARRAY_BUFFER, mesh.angle);
      g.enableVertexAttribArray(2);
      g.vertexAttribPointer(2, 1, g.FLOAT, false, 0, 0);
    } else g.disableVertexAttribArray(2);
    if (mesh.index) g.bindBuffer(g.ELEMENT_ARRAY_BUFFER, mesh.index);
  };

  const drawMesh = (mesh: Mesh, count = mesh.count) => {
    const g = gl!;
    if (mesh.index) g.drawElements(mesh.mode, count, g.UNSIGNED_SHORT, 0);
    else g.drawArrays(mesh.mode, 0, count);
  };

  const litDraw = (mesh: Mesh, sx: number, sy: number, sz: number, ox: number, oy: number, oz: number, color: Vec3, emissive: number, alpha: number, clip: number) => {
    const g = gl!;
    g.uniform3f(lit.u.uScale, sx, sy, sz);
    g.uniform3f(lit.u.uOffset, ox, oy, oz);
    g.uniform3fv(lit.u.uColor, color);
    g.uniform1f(lit.u.uEmissive, emissive);
    g.uniform1f(lit.u.uAlpha, alpha);
    g.uniform1f(lit.u.uClip, clip);
    g.uniform1f(lit.u.uTopGlow, 0);
    g.uniform1f(lit.u.uBaseShade, 1);
    drawMesh(mesh);
  };

  const orbDraw = (s: number, x: number, y: number, z: number, color: Vec3, glass: number, emissive: number, alpha: number) => {
    const g = gl!;
    g.uniform3f(orb.u.uScale, s, s, s);
    g.uniform3f(orb.u.uOffset, x, y, z);
    g.uniform3fv(orb.u.uColor, color);
    g.uniform1f(orb.u.uGlass, glass);
    g.uniform1f(orb.u.uEmissive, emissive);
    g.uniform1f(orb.u.uAlpha, alpha);
    drawMesh(sphere);
  };

  const glowDraw = (x: number, y: number, z: number, sx: number, sy: number, color: Vec3, intensity: number, beam = 0) => {
    const g = gl!;
    g.uniform3f(glow.u.uCenter, x, y, z);
    g.uniform2f(glow.u.uSize, sx, sy);
    g.uniform3fv(glow.u.uColor, color);
    g.uniform1f(glow.u.uIntensity, intensity);
    g.uniform1f(glow.u.uBeam, beam);
    drawMesh(quad);
  };

  /** Binds the lit program with this frame's camera, light and fog (every pass that uses it). */
  const applyLit = (dist: number) => {
    const g = gl!;
    g.useProgram(lit.program);
    g.uniformMatrix4fv(lit.u.uViewProj, false, viewProj);
    g.uniform3fv(lit.u.uCamPos, eye);
    g.uniform3f(lit.u.uLight, -0.45, 0.9, 0.55);
    g.uniform1f(lit.u.uFogNear, dist * 0.7);
    g.uniform1f(lit.u.uFogFar, dist * 1.6);
  };

  /** A metric's planet position (ring end), with the ambient bob. */
  const planetAt = (m: StageMetric, o: number, out: Vec3): Vec3 => {
    const progress = Math.min(1, rings[m].v);
    const r = RING_R[m] * (0.7 + 0.3 * o);
    const a = -Math.PI / 2 + progress * TAU;
    out[0] = Math.cos(a) * r;
    out[1] = RING_Y + Math.sin(ambientTime * 1.1 + PHASE[m]) * 0.014;
    out[2] = Math.sin(a) * r;
    return out;
  };
  const planet: Vec3 = [0, 0, 0];

  function draw() {
    const g = gl;
    if (!g || !scene || lost) return;
    g.viewport(0, 0, canvas.width, canvas.height);
    g.clearColor(0, 0, 0, 0);
    g.clear(g.COLOR_BUFFER_BIT | g.DEPTH_BUFFER_BIT);

    const t = mix.v; // terrain amount
    const o = 1 - t; // orbit amount
    // Ambient sway: a few degrees, slow enough to read as breathing, not motion.
    const az = cam.az.v + Math.sin((ambientTime * TAU) / 46) * 0.07;
    const el = cam.el.v + Math.sin((ambientTime * TAU) / 31) * 0.022;
    const dist = cam.dist.v;
    target[0] = cam.tx.v; target[1] = cam.ty.v; target[2] = 0;
    eye[0] = target[0] + dist * Math.sin(az) * Math.cos(el);
    eye[1] = target[1] + dist * Math.sin(el);
    eye[2] = target[2] + dist * Math.cos(az) * Math.cos(el);
    perspective(proj, FOV, width / Math.max(1, height), 0.1, 60);
    proj[9] = lift / Math.max(1, height); // moves the picture down by lift / 2 px: centred in the free sky
    lookAt(view, eye, target, UP);
    multiply(viewProj, proj, view);
    invert(inv, viewProj);

    const p = scene.palette;
    const selected = scene.selected;
    const selectedMetric = scene.selectedMetric;

    g.enable(g.BLEND);
    g.blendFunc(g.ONE, g.ONE_MINUS_SRC_ALPHA);
    g.disable(g.CULL_FACE);
    g.disable(g.DEPTH_TEST);

    // Sky: the window onto the time of day (refreshed twice a minute).
    const nowMs = Date.now();
    if (nowMs - skyStamp > 30_000) {
      skyStamp = nowMs;
      const d = new Date(nowMs);
      skyAt(d.getHours() + d.getMinutes() / 60, skyColors);
    }
    g.useProgram(sky.program);
    g.uniform3fv(sky.u.uTop, skyColors.top);
    g.uniform3fv(sky.u.uHorizon, skyColors.horizon);
    g.uniform3fv(sky.u.uGlow, skyColors.glow);
    g.uniform1f(sky.u.uGlowX, skyColors.glowX);
    g.uniform1f(sky.u.uHorizonY, 0.34);
    g.uniform1f(sky.u.uAspect, width / Math.max(1, height));
    g.uniform1f(sky.u.uTime, ambientTime);
    g.uniform1f(sky.u.uAlpha, 0.85);
    bind(quad, 2, 'none');
    drawMesh(quad);

    // Floor light pool (no depth write: it never hides anything).
    g.useProgram(floor.program);
    g.uniformMatrix4fv(floor.u.uViewProj, false, viewProj);
    g.uniform1f(floor.u.uSize, 4.2);
    g.uniform3fv(floor.u.uColor, p.floor);
    // A faint light pool under the orbit (the sky carries the atmosphere); the towers get a full floor.
    g.uniform1f(floor.u.uAlpha, 0.38 + 0.52 * t);
    let spotX = 0;
    let spotStrength = 0;
    if (t > 0.5 && selected !== null && selected >= 0 && selected < layout.n) { spotX = columnX(selected) / 4.2; spotStrength = 0.7 * t; }
    g.uniform2f(floor.u.uSpot, spotX, 0);
    g.uniform1f(floor.u.uSpotStrength, spotStrength);
    drawMesh(quad);

    // Orbit guide circles on the floor and the terrain row baselines.
    g.useProgram(line.program);
    g.uniformMatrix4fv(line.u.uViewProj, false, viewProj);
    if (o > 0.01) {
      bind(circle, 3, 'none');
      for (const m of METRICS) {
        const r = RING_R[m] * (0.7 + 0.3 * o);
        g.uniform3f(line.u.uScale, r, 1, r);
        g.uniform3f(line.u.uOffset, 0, 0.002, 0);
        g.uniform3fv(line.u.uColor, p[m]);
        g.uniform1f(line.u.uAlpha, 0.22 * o);
        drawMesh(circle);
      }
    }
    if (t > 0.01 && layout.n > 0) {
      bind(seg, 3, 'none');
      const rowW = layout.n * layout.spacing + 0.2;
      for (const m of METRICS) {
        g.uniform3f(line.u.uScale, rowW, 1, 1);
        g.uniform3f(line.u.uOffset, 0, 0.002, ROW_Z[m] + 0.3);
        g.uniform3fv(line.u.uColor, p[m]);
        g.uniform1f(line.u.uAlpha, 0.28 * t);
        drawMesh(seg);
      }
    }

    g.enable(g.DEPTH_TEST);
    g.depthMask(true);

    // Glass towers: far row first, front faces only (translucent, so order matters).
    if (t > 0.01 && layout.n > 0) {
      g.enable(g.CULL_FACE);
      g.useProgram(tower.program);
      g.uniformMatrix4fv(tower.u.uViewProj, false, viewProj);
      g.uniform3fv(tower.u.uCamPos, eye);
      bind(box, 3, 'normal');
      const w = layout.width;
      const pulse = 0.06 * (0.5 + 0.5 * Math.sin(ambientTime * 1.6));
      for (let row = 2; row >= 0; row--) {
        const m = METRICS[row];
        for (let i = 0; i < layout.n; i++) {
          const h = heights[i * 3 + row];
          const col = terrainColumns[i];
          if (!h || !col) continue;
          const isSel = selected === i;
          const dim = (selected !== null && !isSel) || (selectedMetric !== null && selectedMetric !== m) ? 0.5 : 1;
          const hv = Math.max(0.025, h.v * COLUMN_H) * t;
          g.uniform3f(tower.u.uScale, w, hv, 0.42);
          g.uniform3f(tower.u.uOffset, columnX(i), 0, ROW_Z[m]);
          g.uniform3f(tower.u.uColor, p[m][0] * dim, p[m][1] * dim, p[m][2] * dim);
          g.uniform1f(tower.u.uEmissive, isSel ? 0.36 : col.isToday ? 0.16 + pulse : 0.03);
          g.uniform1f(tower.u.uTopGlow, h.t > 1 ? 0.4 : 0);
          g.uniform1f(tower.u.uAlpha, 0.94);
          drawMesh(box);
        }
      }
      g.disable(g.CULL_FACE);
    }

    if (o > 0.01) {
      // Ring tracks first: translucent and never written to depth, so each lit arc
      // blends over its own track and the arc's soft start fades into it (drawn
      // after the arcs, the track failed the depth test under that start: a notch).
      applyLit(dist);
      g.depthMask(false);
      bind(ringTrack, 3, 'lit');
      for (const m of METRICS) {
        const r = RING_R[m] * (0.7 + 0.3 * o);
        litDraw(ringTrack, r, 1, r, 0, RING_Y, 0, p[m], 0.1, 0.28 * o, 10);
      }
      g.depthMask(true);

      // Lit progress arcs.
      bind(ringArc, 3, 'lit');
      for (const m of METRICS) {
        const r = RING_R[m] * (0.7 + 0.3 * o);
        const progress = Math.min(1, rings[m].v);
        if (progress <= 0.001) continue;
        const emph = selectedMetric === m ? 0.6 : selectedMetric ? 0.08 : 0.26;
        litDraw(ringArc, r, 1, r, 0, RING_Y, 0, p[m], emph, o, progress * TAU);
      }

      // The light core (emissive) and the glass planets.
      g.useProgram(orb.program);
      g.uniformMatrix4fv(orb.u.uViewProj, false, viewProj);
      g.uniform3fv(orb.u.uCamPos, eye);
      g.uniform3f(orb.u.uLight, -0.45, 0.9, 0.55);
      g.uniform1f(orb.u.uTime, ambientTime);
      bind(sphere, 3, 'none');
      const breath = 0.5 + 0.5 * Math.sin((ambientTime * TAU) / 4.6);
      orbDraw(0.3 * o * (1 + breath * 0.025), 0, RING_Y, 0, p.core, 0, 0.72 + breath * 0.14, o);
      g.depthMask(false);
      for (const m of METRICS) {
        const progress = Math.min(1, rings[m].v);
        if (progress <= 0.001) continue;
        planetAt(m, o, planet);
        const size = (selectedMetric === m ? 0.125 : 0.1) * o;
        orbDraw(size, planet[0], planet[1], planet[2], p[m], 1, selectedMetric === m ? 0.22 : 0.08, o);
      }
    }

    // Translucent layers: goal slabs.
    g.depthMask(false);
    if (t > 0.01 && layout.n > 0) {
      applyLit(dist);
      bind(box, 3, 'lit');
      const rowW = layout.n * layout.spacing + 0.1;
      for (const m of METRICS) litDraw(box, rowW, 0.012, 0.5, 0, COLUMN_H * t, ROW_Z[m], p[m], 0.5, 0.16 * t, 10);
    }

    // Light: additive, never written to depth.
    g.blendFunc(g.ONE, g.ONE);
    if (o > 0.01) {
      // A soft halo around each lit arc.
      applyLit(dist);
      bind(ringHalo, 3, 'lit');
      for (const m of METRICS) {
        const progress = Math.min(1, rings[m].v);
        if (progress <= 0.001) continue;
        const r = RING_R[m] * (0.7 + 0.3 * o);
        litDraw(ringHalo, r, 1, r, 0, RING_Y, 0, p[m], 0.5, (selectedMetric === m ? 0.2 : 0.11) * o, progress * TAU);
      }
    }
    g.useProgram(glow.program);
    g.uniformMatrix4fv(glow.u.uViewProj, false, viewProj);
    g.uniform3f(glow.u.uRight, view[0], view[4], view[8]);
    g.uniform3f(glow.u.uUp, view[1], view[5], view[9]);
    bind(quad, 2, 'none');
    if (o > 0.01) {
      const breath = 0.5 + 0.5 * Math.sin((ambientTime * TAU) / 4.6);
      glowDraw(0, RING_Y, 0, 2.1 * o, 2.1 * o, p.core, (0.14 + breath * 0.04) * o);
      glowDraw(0, RING_Y, 0, 0.95 * o, 0.95 * o, p.core, (0.5 + breath * 0.1) * o);
      for (const m of METRICS) {
        const progress = Math.min(1, rings[m].v);
        if (progress <= 0.001) continue;
        planetAt(m, o, planet);
        glowDraw(planet[0], planet[1], planet[2], 0.34 * o, 0.34 * o, p[m], (selectedMetric === m ? 0.8 : 0.42) * o);
      }
    }
    if (t > 0.01 && layout.n > 0) {
      for (let i = 0; i < terrainColumns.length; i++) {
        const col = terrainColumns[i];
        const x = columnX(i);
        if (col.isToday) glowDraw(x, COLUMN_H * 0.95 * t, 0, layout.width * 0.9 + 0.05, COLUMN_H * 0.95 * t, p.core, 0.22 * t, 1);
        if (col.isBest) glowDraw(x, (COLUMN_H + 0.22) * t, ROW_Z.focus, 0.18, 0.18, p.core, (0.75 + 0.15 * Math.sin(ambientTime * 2)) * t);
        if (selected === i) {
          for (let k = 0; k < 3; k++) {
            const h = heights[i * 3 + k];
            if (!h) continue;
            glowDraw(x, Math.max(0.03, h.v * COLUMN_H) * t + 0.02, ROW_Z[METRICS[k]], layout.width * 1.6 + 0.06, 0.16, p[METRICS[k]], 0.6 * t);
          }
        }
      }
    }

    // Motes: one light per completed item, drifting inside its arc.
    const counts = scene.counts;
    if (o > 0.05 && counts) {
      g.useProgram(mote.program);
      g.uniformMatrix4fv(mote.u.uViewProj, false, viewProj);
      g.uniform1f(mote.u.uTime, ambientTime);
      g.uniform1f(mote.u.uY, RING_Y);
      g.uniform1f(mote.u.uPixel, canvas.height / (2 * Math.tan(FOV / 2)));
      g.uniform1f(mote.u.uSize, 0.085);
      bind(seeds, 1, 'none');
      for (const m of METRICS) {
        const n = Math.min(MAX_MOTES, Math.max(0, Math.round(counts[m] ?? 0)));
        const progress = Math.min(1, rings[m].v);
        if (n === 0 || progress <= 0.02) continue;
        g.uniform1f(mote.u.uRadius, RING_R[m] * (0.7 + 0.3 * o));
        g.uniform1f(mote.u.uArc, progress * TAU);
        g.uniform1f(mote.u.uCount, n);
        g.uniform3fv(mote.u.uColor, p[m]);
        g.uniform1f(mote.u.uAlpha, (selectedMetric && selectedMetric !== m ? 0.35 : 0.9) * o);
        drawMesh(seeds, n);
      }
    }
    g.depthMask(true);
  }

  // `size` comes from the ResizeObserver entry (no forced layout); without it the
  // canvas's layout box is read — never its transformed box (glKit.layoutSize). A box of zero size is not laid out (its room is hidden):
  // the current buffer is kept. When the buffer is reallocated it is cleared, so
  // the frame is drawn at once rather than leaving one blank frame.
  const resize = (size?: { width: number; height: number }) => {
    const box = size ?? layoutSize(canvas);
    if (!(box.width > 0) || !(box.height > 0)) return;
    const dpr = Math.min(window.devicePixelRatio || 1, reduced ? GL_DPR_CAP_REDUCED : GL_DPR_CAP);
    width = box.width;
    height = box.height;
    const reserved = parseFloat(getComputedStyle(canvas).getPropertyValue('--stage-lift'));
    lift = Number.isFinite(reserved) && reserved > 0 ? Math.min(reserved, height * 0.35) : 0;
    const w = Math.max(1, Math.round(width * dpr));
    const h = Math.max(1, Math.round(height * dpr));
    retargetCamera();
    if (bufferNeedsResize(canvas, w, h)) {
      setBufferSize(canvas, w, h);
      if (visible && scene) draw();
    }
    request();
  };
  const stopFrames = () => {
    if (raf) { cancelAnimationFrame(raf); raf = 0; }
    if (timer !== null) { clearTimeout(timer); timer = null; }
  };
  /** Gives back the drawing buffer while parked (one reallocation); the next resize() restores it. */
  const trim = () => {
    stopFrames();
    trimBuffer(canvas);
  };

  const unsubscribeLive = subscribeLive((next) => {
    live = next;
    if (currentAmbientFps() > 0) scheduleAmbient();
    else if (timer !== null) { clearTimeout(timer); timer = null; }
  });

  const onLostEvent = (event: Event) => {
    event.preventDefault();
    lost = true;
    stopFrames();
    onLost?.();
  };
  const onRestored = () => {
    try { init(); lost = false; request(); } catch { /* the fallback stays */ }
  };
  canvas.addEventListener('webglcontextlost', onLostEvent);
  canvas.addEventListener('webglcontextrestored', onRestored);

  let firstUpdate = true;
  const renderer: StageRenderer = {
    webgl2,
    update(next) {
      const prevRange = scene?.range;
      scene = next;
      if (next.range === 'today') {
        // Keep the old terrain and let it sink while the rings rise.
        for (const h of heights) h.t = 0;
      } else {
        const n = next.columns.length;
        if (n !== layout.n || next.range !== prevRange) {
          const spacing = Math.min(0.62, 5.4 / Math.max(1, n));
          layout = { n, spacing, width: spacing * (n > 14 ? 0.7 : 0.62) };
          heights = [];
          delays = [];
          for (let i = 0; i < n; i++) for (let k = 0; k < 3; k++) {
            heights.push(anim(0));
            // Today grows first; the wave runs back in time.
            delays.push(clock + (n - 1 - i) * (n > 14 ? 0.012 : 0.035) + k * 0.02);
          }
        }
        terrainColumns = next.columns;
        next.columns.forEach((col, i) => {
          METRICS.forEach((m, k) => { heights[i * 3 + k].t = Math.max(0, Math.min(1.5, col.ratio[m])); });
        });
      }
      if (next.range !== prevRange) { orbitOffset.az = 0; orbitOffset.el = 0; }
      mix.t = next.range === 'today' ? 0 : 1;
      for (const m of METRICS) rings[m].t = Math.max(0, Math.min(1, next.today[m]));
      if (firstUpdate) {
        firstUpdate = false;
        resize();
        // Start from the final camera so the first frame is composed, then let the content grow in.
        cam.az.v = cam.az.t; cam.el.v = cam.el.t + 0.12; cam.dist.v = cam.dist.t * 1.08; cam.tx.v = cam.tx.t; cam.ty.v = cam.ty.t;
        mix.v = mix.t;
      }
      retargetCamera();
      request();
    },
    setReducedMotion(value) {
      reduced = value;
      if (reduced && timer !== null) { clearTimeout(timer); timer = null; }
      request();
    },
    resize,
    trim,
    pick(clientX, clientY) {
      if (!scene) return null;
      const rect = canvas.getBoundingClientRect();
      const ndcX = ((clientX - rect.left) / rect.width) * 2 - 1;
      const ndcY = -(((clientY - rect.top) / rect.height) * 2 - 1);
      const { origin, dir } = rayFromNdc(inv, ndcX, ndcY);
      if (mix.t > 0.5) {
        let best: StagePick | null = null;
        let bestT = Infinity;
        for (let k = 0; k < heights.length; k++) {
          const i = Math.floor(k / 3);
          const m = METRICS[k % 3];
          const x = columnX(i);
          const half = Math.max(layout.width, layout.spacing * 0.9) / 2;
          const top = Math.max(0.3, heights[k].t * COLUMN_H);
          const hit = rayAabb(origin, dir, [x - half, 0, ROW_Z[m] - 0.3], [x + half, top, ROW_Z[m] + 0.3]);
          if (hit !== null && hit < bestT) { bestT = hit; best = { index: i, metric: m }; }
        }
        if (best) return best;
        const floorHit = rayPlaneY(origin, dir, 0);
        if (floorHit && layout.n > 0) {
          const i = Math.round((layout.n - 1) / 2 - floorHit[0] / layout.spacing);
          if (i >= 0 && i < layout.n && Math.abs(floorHit[2]) < 1.3) return { index: i };
        }
        return null;
      }
      const hit = rayPlaneY(origin, dir, RING_Y);
      if (!hit) return null;
      const r = Math.hypot(hit[0], hit[2]);
      let found: StageMetric | null = null;
      let gap = 0.24;
      for (const m of METRICS) {
        const d = Math.abs(r - RING_R[m]);
        if (d < gap) { gap = d; found = m; }
      }
      return found ? { metric: found } : null;
    },
    project(targetPick) {
      if (!scene) return null;
      let point: Vec3 | null = null;
      if (mix.t > 0.5 && targetPick.index !== undefined && targetPick.index >= 0 && targetPick.index < layout.n) {
        const base = targetPick.index * 3;
        if (!heights[base]) return null;
        if (targetPick.metric) {
          const h = heights[base + METRICS.indexOf(targetPick.metric)];
          point = [columnX(targetPick.index), Math.max(0.03, h.v * COLUMN_H) * mix.v, ROW_Z[targetPick.metric]];
        } else {
          const top = Math.max(heights[base].v, heights[base + 1].v, heights[base + 2].v);
          point = [columnX(targetPick.index), Math.max(0.03, top * COLUMN_H) * mix.v + 0.12, 0];
        }
      } else if (mix.t <= 0.5 && targetPick.metric) {
        point = planetAt(targetPick.metric, 1 - mix.v, [0, 0, 0]);
      }
      if (!point) return null;
      const clip = transform4(viewProj, point);
      if (clip[3] <= 0) return null;
      const x = ((clip[0] / clip[3]) * 0.5 + 0.5) * width;
      const y = (1 - ((clip[1] / clip[3]) * 0.5 + 0.5)) * height;
      if (x < -20 || x > width + 20 || y < -20 || y > height + 20) return null;
      return { x, y };
    },
    orbit(dx, dy) {
      orbitOffset.az = Math.max(-0.75, Math.min(0.75, orbitOffset.az - dx * 0.006));
      orbitOffset.el = Math.max(-0.3, Math.min(0.4, orbitOffset.el + dy * 0.004));
      retargetCamera();
      if (reduced) { cam.az.v = cam.az.t; cam.el.v = cam.el.t; }
      request();
    },
    resetOrbit() {
      orbitOffset.az = 0;
      orbitOffset.el = 0;
      retargetCamera();
      request();
    },
    setVisible(value) {
      visible = value;
      if (value) request();
      else stopFrames();
    },
    dispose() {
      stopFrames();
      unsubscribeLive();
      canvas.removeEventListener('webglcontextlost', onLostEvent);
      canvas.removeEventListener('webglcontextrestored', onRestored);
      const ext = gl?.getExtension('WEBGL_lose_context');
      ext?.loseContext();
      gl = null;
    },
  };
  return renderer;
}
