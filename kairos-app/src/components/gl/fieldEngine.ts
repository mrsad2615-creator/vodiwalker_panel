import {
  approach, invert, lookAt, mat4, multiply, perspective, rayFromNdc, transform4,
  type Mat4, type Vec3,
} from './glMath';
import { GL_DPR_CAP, GL_DPR_CAP_REDUCED, anim, boxMesh, bufferNeedsResize, circleLines, FLOOR_FS, FLOOR_VS, GLOW_FS, GLOW_VS, LINE_FS, LINE_VS, lineMesh, layoutSize, LIT_FS, LIT_VS, presizeCanvas, quadMesh, setBufferSize, sphereMesh, torusMesh, trimBuffer, type Anim, type Mesh, type Program, compileAll } from './glKit';

/**
 * The small engine behind the in-room fields (R23: the task map and the habit
 * field). It owns what every such scene needs and nothing scene-specific:
 *
 * - one WebGL context with the shared kit (glKit), rebuilt after a context loss;
 * - a camera that eases to the pose the scene asks for, plus the user's drag;
 * - on-demand frames: a frame is drawn only while something still moves, so an
 *   idle field costs no battery, and nothing ever loops;
 * - reduced motion (OS setting or the light motion level) snaps every change;
 * - frames pause while the field is off screen or the app is in the background.
 *
 * Home's command stage keeps its own loop (stageRenderer.ts); both draw with the
 * same shaders, so the three scenes share one look.
 */

export interface Kit {
  gl: WebGLRenderingContext;
  lit: Program;
  floor: Program;
  line: Program;
  glow: Program;
  box: Mesh;
  ringTrack: Mesh;
  ringArc: Mesh;
  sphere: Mesh;
  quad: Mesh;
  circle: Mesh;
  seg: Mesh;
}

function createKit(gl: WebGLRenderingContext): Kit {
  const [lit, floor, line, glow] = compileAll(gl, [
    { vs: LIT_VS, fs: LIT_FS, attribs: ['aPos', 'aNormal', 'aAngle'], uniforms: ['uViewProj', 'uScale', 'uOffset', 'uColor', 'uEmissive', 'uAlpha', 'uClip', 'uCamPos', 'uLight', 'uTopGlow', 'uBaseShade', 'uFogNear', 'uFogFar'] },
    { vs: FLOOR_VS, fs: FLOOR_FS, attribs: ['aCorner'], uniforms: ['uViewProj', 'uSize', 'uColor', 'uSpot', 'uSpotStrength', 'uAlpha'] },
    { vs: LINE_VS, fs: LINE_FS, attribs: ['aPos'], uniforms: ['uViewProj', 'uScale', 'uOffset', 'uColor', 'uAlpha'] },
    { vs: GLOW_VS, fs: GLOW_FS, attribs: ['aCorner'], uniforms: ['uViewProj', 'uCenter', 'uSize', 'uRight', 'uUp', 'uColor', 'uIntensity', 'uBeam'] },
  ]);
  return {
    gl,
    lit,
    floor,
    line,
    glow,
    box: boxMesh(gl),
    ringTrack: torusMesh(gl, 0.018),
    ringArc: torusMesh(gl, 0.034),
    sphere: sphereMesh(gl),
    quad: quadMesh(gl),
    circle: circleLines(gl),
    seg: lineMesh(gl),
  };
}

export interface LitOptions {
  emissive?: number;
  alpha?: number;
  /** Angular clip (radians) for progress arcs on ring meshes. */
  clip?: number;
  top?: number;
  base?: number;
}

export interface FrameContext {
  gl: WebGLRenderingContext;
  kit: Kit;
  view: Mat4;
  viewProj: Mat4;
  eye: Vec3;
  dist: number;
  /** The soft floor light pool (no depth). `spot` is in pool units (-1..1). */
  floor(size: number, color: Vec3, alpha: number, spot?: [number, number], spotStrength?: number): void;
  beginLines(depthTest: boolean): void;
  line(mesh: Mesh, scale: Vec3, offset: Vec3, color: Vec3, alpha: number): void;
  /** Opaque pass writes depth; the translucent pass tests against it without writing. */
  beginLit(translucent: boolean): void;
  lit(mesh: Mesh, scale: Vec3, offset: Vec3, color: Vec3, options?: LitOptions): void;
  /** Additive light, tested against solids, never written to depth. */
  beginGlow(): void;
  glow(center: Vec3, size: [number, number], color: Vec3, intensity: number, beam?: number): void;
}

export interface CameraPose {
  az: number;
  el: number;
  dist: number;
  target: Vec3;
}

export interface FieldHooks {
  /** Builds the scene's own GPU resources (again after a lost context is restored). */
  init?(gl: WebGLRenderingContext): void;
  /** The pose the scene wants now, before the user's drag offset. */
  pose(): CameraPose;
  /** Advances the scene's own animations; returns true while anything still moves. */
  step(dt: number, snap: boolean): boolean;
  draw(frame: FrameContext): void;
}

export interface FieldCallbacks {
  onLost?: () => void;
  onFrame?: () => void;
}

export interface FieldEngineOptions extends FieldCallbacks {
  fov?: number;
  /** The motion setting at creation (it caps the pixel ratio): the buffer is allocated once, at that size. */
  reducedMotion?: boolean;
}

export interface FieldEngine {
  readonly webgl2: boolean;
  /** Schedules one frame (more follow while something moves). */
  request(): void;
  /** Re-reads the scene's pose and eases the camera there. */
  retarget(): void;
  /** Jumps the camera to its pose, optionally starting a little lifted so the first frame settles in. */
  settle(lifted: boolean): void;
  /** Camera distance that fits a box of these half extents (world units) in the viewport. */
  fitDistance(halfW: number, halfH: number, halfD: number): number;
  setReducedMotion(reduced: boolean): void;
  readonly reduced: boolean;
  resize(size?: { width: number; height: number }): void;
  /** Frees the drawing buffer while the canvas is hidden and parked (see glKeeper). */
  trim(): void;
  ray(clientX: number, clientY: number): { origin: Vec3; dir: Vec3 } | null;
  /** CSS pixels relative to the canvas; null when behind the camera or well off screen. */
  project(point: Vec3): { x: number; y: number } | null;
  orbit(dxPx: number, dyPx: number): void;
  resetOrbit(): void;
  setVisible(visible: boolean): void;
  /** R26: points the callbacks at a new owner (a renderer handed to the next mount of its scene). */
  rebind(callbacks: FieldCallbacks): void;
  /** R26: forgets the user's orbit, clears the canvas and stops drawing until the scene asks again (see glKeeper spares). */
  reset(): void;
  readonly lost: boolean;
  dispose(): void;
}

/** Eases one animated value; snaps (and reports idle) under reduced motion. */
export function stepAnim(a: Anim, rate: number, dt: number, snap: boolean, epsilon = 0.002): boolean {
  if (snap) { a.v = a.t; return false; }
  a.v = approach(a.v, a.t, rate, dt);
  if (Math.abs(a.v - a.t) < epsilon) { a.v = a.t; return false; }
  return true;
}

const DEFAULT_FOV = (36 * Math.PI) / 180;

export function createFieldEngine(canvas: HTMLCanvasElement, hooks: FieldHooks, options: FieldEngineOptions = {}): FieldEngine | null {
  const callbacks: FieldCallbacks = { onLost: options.onLost, onFrame: options.onFrame };
  const fov = options.fov ?? DEFAULT_FOV;
  if (typeof window === 'undefined' || /jsdom/i.test(navigator.userAgent)) return null;
  const attrs: WebGLContextAttributes = { antialias: true, alpha: true, premultipliedAlpha: true, depth: true, powerPreference: 'low-power' };
  let reduced = options.reducedMotion === true;
  // Sized before the context exists: the drawing buffer is allocated once, not at
  // 300×150 and again (twice, width then height) on the first resize.
  presizeCanvas(canvas, reduced ? GL_DPR_CAP_REDUCED : GL_DPR_CAP);
  let gl = (canvas.getContext('webgl2', attrs) ?? canvas.getContext('webgl', attrs)) as WebGLRenderingContext | null;
  if (!gl) return null;
  const webgl2 = typeof WebGL2RenderingContext !== 'undefined' && gl instanceof WebGL2RenderingContext;

  let kit: Kit;
  const init = () => {
    kit = createKit(gl!);
    hooks.init?.(gl!);
  };
  try { init(); } catch { return null; }

  let visible = true;
  let lost = false;
  let raf = 0;
  let drawn = false;
  let last = 0;
  let width = 1;
  let height = 1;
  const view = mat4(), proj = mat4(), viewProj = mat4(), inv = mat4();
  let eye: Vec3 = [0, 2, 5];
  const cam = { az: anim(0), el: anim(0.8), dist: anim(5), tx: anim(0), ty: anim(0), tz: anim(0) };
  const orbitOffset = { az: 0, el: 0 };

  const fitDistance = (halfW: number, halfH: number, halfD: number) => {
    const aspect = width / Math.max(1, height);
    const hfov = 2 * Math.atan(Math.tan(fov / 2) * aspect);
    return Math.max((halfW + 0.3) / Math.tan(hfov / 2), (halfH + 0.25) / Math.tan(fov / 2)) + halfD;
  };

  const retarget = () => {
    const pose = hooks.pose();
    cam.az.t = pose.az + orbitOffset.az;
    cam.el.t = Math.max(0.22, Math.min(1.3, pose.el + orbitOffset.el));
    cam.dist.t = pose.dist;
    [cam.tx.t, cam.ty.t, cam.tz.t] = pose.target;
  };

  // ── Draw helpers (state is tracked so meshes are bound once per run). ──
  let bound: Mesh | null = null;
  let boundNormals = false;
  const setMesh = (mesh: Mesh, withNormals: boolean) => {
    if (bound === mesh && boundNormals === withNormals) return;
    const g = gl!;
    g.bindBuffer(g.ARRAY_BUFFER, mesh.pos);
    g.enableVertexAttribArray(0);
    g.vertexAttribPointer(0, mesh.mode === g.LINES || withNormals ? 3 : 2, g.FLOAT, false, 0, 0);
    if (withNormals && mesh.normal && mesh.angle) {
      g.bindBuffer(g.ARRAY_BUFFER, mesh.normal);
      g.enableVertexAttribArray(1);
      g.vertexAttribPointer(1, 3, g.FLOAT, false, 0, 0);
      g.bindBuffer(g.ARRAY_BUFFER, mesh.angle);
      g.enableVertexAttribArray(2);
      g.vertexAttribPointer(2, 1, g.FLOAT, false, 0, 0);
    } else {
      g.disableVertexAttribArray(1);
      g.disableVertexAttribArray(2);
    }
    if (mesh.index) g.bindBuffer(g.ELEMENT_ARRAY_BUFFER, mesh.index);
    bound = mesh;
    boundNormals = withNormals;
  };
  const drawMesh = (mesh: Mesh) => {
    const g = gl!;
    if (mesh.index) g.drawElements(mesh.mode, mesh.count, g.UNSIGNED_SHORT, 0);
    else g.drawArrays(mesh.mode, 0, mesh.count);
  };

  const ctx: FrameContext = {
    get gl() { return gl!; },
    get kit() { return kit; },
    view,
    viewProj,
    get eye() { return eye; },
    get dist() { return cam.dist.v; },
    floor(size, color, alpha, spot = [0, 0], spotStrength = 0) {
      const g = gl!;
      g.disable(g.DEPTH_TEST);
      g.useProgram(kit.floor.program);
      g.uniformMatrix4fv(kit.floor.u.uViewProj, false, viewProj);
      g.uniform1f(kit.floor.u.uSize, size);
      g.uniform3fv(kit.floor.u.uColor, color);
      g.uniform1f(kit.floor.u.uAlpha, alpha);
      g.uniform2f(kit.floor.u.uSpot, spot[0], spot[1]);
      g.uniform1f(kit.floor.u.uSpotStrength, spotStrength);
      setMesh(kit.quad, false);
      drawMesh(kit.quad);
    },
    beginLines(depthTest) {
      const g = gl!;
      if (depthTest) g.enable(g.DEPTH_TEST); else g.disable(g.DEPTH_TEST);
      g.depthMask(false);
      g.useProgram(kit.line.program);
      g.uniformMatrix4fv(kit.line.u.uViewProj, false, viewProj);
    },
    line(mesh, scale, offset, color, alpha) {
      const g = gl!;
      setMesh(mesh, false);
      g.uniform3fv(kit.line.u.uScale, scale);
      g.uniform3fv(kit.line.u.uOffset, offset);
      g.uniform3fv(kit.line.u.uColor, color);
      g.uniform1f(kit.line.u.uAlpha, alpha);
      drawMesh(mesh);
    },
    beginLit(translucent) {
      const g = gl!;
      g.enable(g.DEPTH_TEST);
      g.depthMask(!translucent);
      g.blendFunc(g.ONE, g.ONE_MINUS_SRC_ALPHA);
      g.useProgram(kit.lit.program);
      g.uniformMatrix4fv(kit.lit.u.uViewProj, false, viewProj);
      g.uniform3fv(kit.lit.u.uCamPos, eye);
      g.uniform3fv(kit.lit.u.uLight, [-0.45, 0.9, 0.55]);
      g.uniform1f(kit.lit.u.uFogNear, cam.dist.v * 0.7);
      g.uniform1f(kit.lit.u.uFogFar, cam.dist.v * 1.6);
    },
    lit(mesh, scale, offset, color, o = {}) {
      const g = gl!;
      setMesh(mesh, true);
      g.uniform3fv(kit.lit.u.uScale, scale);
      g.uniform3fv(kit.lit.u.uOffset, offset);
      g.uniform3fv(kit.lit.u.uColor, color);
      g.uniform1f(kit.lit.u.uEmissive, o.emissive ?? 0.04);
      g.uniform1f(kit.lit.u.uAlpha, o.alpha ?? 1);
      g.uniform1f(kit.lit.u.uClip, o.clip ?? 10);
      g.uniform1f(kit.lit.u.uTopGlow, o.top ?? 0);
      g.uniform1f(kit.lit.u.uBaseShade, o.base ?? 1);
      drawMesh(mesh);
    },
    beginGlow() {
      const g = gl!;
      g.enable(g.DEPTH_TEST);
      g.depthMask(false);
      g.blendFunc(g.ONE, g.ONE);
      g.useProgram(kit.glow.program);
      g.uniformMatrix4fv(kit.glow.u.uViewProj, false, viewProj);
      g.uniform3fv(kit.glow.u.uRight, [view[0], view[4], view[8]]);
      g.uniform3fv(kit.glow.u.uUp, [view[1], view[5], view[9]]);
      setMesh(kit.quad, false);
    },
    glow(center, size, color, intensity, beam = 0) {
      const g = gl!;
      setMesh(kit.quad, false);
      g.uniform3fv(kit.glow.u.uCenter, center);
      g.uniform2f(kit.glow.u.uSize, size[0], size[1]);
      g.uniform3fv(kit.glow.u.uColor, color);
      g.uniform1f(kit.glow.u.uIntensity, intensity);
      g.uniform1f(kit.glow.u.uBeam, beam);
      drawMesh(kit.quad);
    },
  };

  const request = () => {
    if (raf || !visible || lost) return;
    last = performance.now();
    raf = requestAnimationFrame(frame);
  };

  function draw() {
    const g = gl;
    if (!g || lost) return;
    drawn = true;
    g.viewport(0, 0, canvas.width, canvas.height);
    g.clearColor(0, 0, 0, 0);
    g.depthMask(true);
    g.clear(g.COLOR_BUFFER_BIT | g.DEPTH_BUFFER_BIT);
    const target: Vec3 = [cam.tx.v, cam.ty.v, cam.tz.v];
    const az = cam.az.v, el = cam.el.v, dist = cam.dist.v;
    eye = [target[0] + dist * Math.sin(az) * Math.cos(el), target[1] + dist * Math.sin(el), target[2] + dist * Math.cos(az) * Math.cos(el)];
    perspective(proj, fov, width / Math.max(1, height), 0.1, 60);
    lookAt(view, eye, target, [0, 1, 0]);
    multiply(viewProj, proj, view);
    invert(inv, viewProj);
    g.enable(g.BLEND);
    g.blendFunc(g.ONE, g.ONE_MINUS_SRC_ALPHA);
    g.disable(g.CULL_FACE);
    bound = null;
    hooks.draw(ctx);
    g.depthMask(true);
    g.blendFunc(g.ONE, g.ONE_MINUS_SRC_ALPHA);
  }

  function frame(now: number) {
    raf = 0;
    const dt = Math.min(0.05, Math.max(0, (now - last) / 1000));
    last = now;
    let busy = false;
    busy = stepAnim(cam.az, 7, dt, reduced) || busy;
    busy = stepAnim(cam.el, 7, dt, reduced) || busy;
    busy = stepAnim(cam.dist, 6, dt, reduced) || busy;
    busy = stepAnim(cam.tx, 7, dt, reduced) || busy;
    busy = stepAnim(cam.ty, 7, dt, reduced) || busy;
    busy = stepAnim(cam.tz, 7, dt, reduced) || busy;
    busy = hooks.step(dt, reduced) || busy;
    draw();
    callbacks.onFrame?.();
    if (busy) request();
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
    const w = Math.max(1, Math.round(width * dpr));
    const h = Math.max(1, Math.round(height * dpr));
    retarget();
    if (bufferNeedsResize(canvas, w, h)) {
      setBufferSize(canvas, w, h);
      if (visible && drawn) draw();
    }
    request();
  };
  /** Gives back the drawing buffer while parked (one reallocation); the next resize() restores it. */
  const trim = () => {
    if (raf) { cancelAnimationFrame(raf); raf = 0; }
    trimBuffer(canvas);
  };

  const onLostEvent = (event: Event) => {
    event.preventDefault();
    lost = true;
    if (raf) cancelAnimationFrame(raf);
    raf = 0;
    callbacks.onLost?.();
  };
  const onRestored = () => {
    try { init(); lost = false; request(); } catch { /* the fallback stays */ }
  };
  canvas.addEventListener('webglcontextlost', onLostEvent);
  canvas.addEventListener('webglcontextrestored', onRestored);

  return {
    webgl2,
    request,
    retarget,
    settle(lifted) {
      resize();
      cam.az.v = cam.az.t;
      cam.el.v = cam.el.t + (lifted ? 0.14 : 0);
      cam.dist.v = cam.dist.t * (lifted ? 1.1 : 1);
      cam.tx.v = cam.tx.t;
      cam.ty.v = cam.ty.t;
      cam.tz.v = cam.tz.t;
      request();
    },
    fitDistance,
    setReducedMotion(value) {
      reduced = value;
      request();
    },
    get reduced() { return reduced; },
    resize,
    trim,
    ray(clientX, clientY) {
      const rect = canvas.getBoundingClientRect();
      if (rect.width <= 0 || rect.height <= 0) return null;
      const ndcX = ((clientX - rect.left) / rect.width) * 2 - 1;
      const ndcY = -(((clientY - rect.top) / rect.height) * 2 - 1);
      return rayFromNdc(inv, ndcX, ndcY);
    },
    project(point) {
      const clip = transform4(viewProj, point);
      if (clip[3] <= 0) return null;
      const x = ((clip[0] / clip[3]) * 0.5 + 0.5) * width;
      const y = (1 - ((clip[1] / clip[3]) * 0.5 + 0.5)) * height;
      if (x < -40 || x > width + 40 || y < -40 || y > height + 40) return null;
      return { x, y };
    },
    orbit(dx, dy) {
      orbitOffset.az = Math.max(-0.75, Math.min(0.75, orbitOffset.az - dx * 0.006));
      orbitOffset.el = Math.max(-0.35, Math.min(0.4, orbitOffset.el + dy * 0.004));
      retarget();
      if (reduced) { cam.az.v = cam.az.t; cam.el.v = cam.el.t; }
      request();
    },
    resetOrbit() {
      orbitOffset.az = 0;
      orbitOffset.el = 0;
      retarget();
      request();
    },
    setVisible(value) {
      visible = value;
      if (value) request();
      else if (raf) { cancelAnimationFrame(raf); raf = 0; }
    },
    rebind(next) {
      callbacks.onLost = next.onLost;
      callbacks.onFrame = next.onFrame;
    },
    reset() {
      if (raf) { cancelAnimationFrame(raf); raf = 0; }
      orbitOffset.az = 0;
      orbitOffset.el = 0;
      // Nothing is drawn again until the scene is fed. The canvas would still show the last frame of the mount
      // it came from (a moved canvas keeps its picture), so it is cleared: the scene opens on an empty field,
      // exactly as on a new canvas. A clear is queued GPU work, not a synchronous round trip.
      drawn = false;
      const g = gl;
      if (g && !lost) {
        g.clearColor(0, 0, 0, 0);
        g.clear(g.COLOR_BUFFER_BIT | g.DEPTH_BUFFER_BIT);
      }
    },
    get lost() { return lost; },
    dispose() {
      if (raf) cancelAnimationFrame(raf);
      raf = 0;
      canvas.removeEventListener('webglcontextlost', onLostEvent);
      canvas.removeEventListener('webglcontextrestored', onRestored);
      const ext = gl?.getExtension('WEBGL_lose_context');
      ext?.loseContext();
      gl = null;
    },
  };
}

/** A line list in world space whose vertices change between frames (tethers, guides). */
export function dynamicLines(gl: WebGLRenderingContext): { mesh: Mesh; set(points: number[]): void } {
  const pos = gl.createBuffer()!;
  const mesh: Mesh = { pos, normal: null, angle: null, index: null, count: 0, mode: gl.LINES };
  return {
    mesh,
    set(points) {
      gl.bindBuffer(gl.ARRAY_BUFFER, pos);
      gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(points), gl.DYNAMIC_DRAW);
      mesh.count = points.length / 3;
    },
  };
}
