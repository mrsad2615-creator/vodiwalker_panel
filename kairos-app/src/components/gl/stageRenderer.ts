import type { StageMetric, StageRange } from '@/lib/stageModel';
import {
  approach, invert, lookAt, mat4, multiply, perspective, rayAabb, rayFromNdc, rayPlaneY, transform4,
  type Vec3,
} from './glMath';

/**
 * The command stage renderer: real WebGL geometry, lit in the shader.
 *
 * - Today: three orbit rings (tasks, habits, focus) around a light core; each
 *   ring's lit arc is the day's real progress and ends in a small planet.
 * - 7 / 30 days: a terrain of columns, one row per metric, one column per day,
 *   today at the reading end (left in RTL). A translucent slab marks the goal.
 * - Transitions animate camera, heights and arcs; nothing loops. Frames are
 *   drawn only while something moves, so an idle stage costs no battery.
 * - Reduced motion (OS setting or the light motion level) snaps every change.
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
  resize(): void;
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
const RING_Y = 0.62;
const COLUMN_H = 1.6;
const FOV = (36 * Math.PI) / 180;

const LIT_VS = `
attribute vec3 aPos; attribute vec3 aNormal; attribute float aAngle;
uniform mat4 uViewProj; uniform vec3 uScale; uniform vec3 uOffset;
varying vec3 vNormal; varying vec3 vWorld; varying float vLocalY; varying float vAngle;
void main() {
  vec3 world = aPos * uScale + uOffset;
  vWorld = world;
  vNormal = normalize(aNormal / uScale);
  vLocalY = aPos.y;
  vAngle = aAngle;
  gl_Position = uViewProj * vec4(world, 1.0);
}`;

const LIT_FS = `
precision mediump float;
varying vec3 vNormal; varying vec3 vWorld; varying float vLocalY; varying float vAngle;
uniform vec3 uColor; uniform float uEmissive; uniform float uAlpha; uniform float uClip;
uniform vec3 uCamPos; uniform vec3 uLight; uniform float uTopGlow; uniform float uBaseShade;
uniform float uFogNear; uniform float uFogFar;
void main() {
  if (vAngle > uClip) discard;
  vec3 n = normalize(vNormal);
  vec3 v = normalize(uCamPos - vWorld);
  vec3 l = normalize(uLight);
  float diff = max(dot(n, l), 0.0);
  float hemi = 0.5 + 0.5 * n.y;
  float rim = pow(1.0 - max(dot(n, v), 0.0), 2.2);
  float spec = pow(max(dot(n, normalize(l + v)), 0.0), 40.0) * 0.32;
  float foot = mix(uBaseShade, 1.0, clamp(vLocalY, 0.0, 1.0));
  vec3 col = uColor * (0.16 + 0.30 * hemi + 0.66 * diff) * foot;
  col += uColor * rim * 0.6 + vec3(spec);
  col += uColor * (uEmissive + step(0.6, n.y) * uTopGlow);
  float fog = smoothstep(uFogNear, uFogFar, length(uCamPos - vWorld));
  col *= 1.0 - fog * 0.55;
  col = min(pow(max(col, vec3(0.0)), vec3(1.0 / 2.2)), vec3(1.0));
  gl_FragColor = vec4(col * uAlpha, uAlpha);
}`;

const FLOOR_VS = `
attribute vec2 aCorner;
uniform mat4 uViewProj; uniform float uSize;
varying vec2 vUv;
void main() { vUv = aCorner; gl_Position = uViewProj * vec4(aCorner.x * uSize, 0.0, aCorner.y * uSize, 1.0); }`;

const FLOOR_FS = `
precision mediump float;
varying vec2 vUv;
uniform vec3 uColor; uniform vec2 uSpot; uniform float uSpotStrength; uniform float uAlpha;
void main() {
  float r = length(vUv);
  float pool = exp(-r * r * 3.0);
  vec2 d = vUv - uSpot;
  float spot = exp(-dot(d, d) * 60.0) * uSpotStrength;
  float a = clamp(pool * 0.75 + spot * 0.8, 0.0, 1.0) * (1.0 - smoothstep(0.6, 1.0, r)) * uAlpha;
  vec3 col = min(pow(uColor * (0.5 + 1.4 * pool) + uColor * spot * 1.6, vec3(1.0 / 2.2)), vec3(1.0));
  gl_FragColor = vec4(col * a, a);
}`;

const LINE_VS = `
attribute vec3 aPos;
uniform mat4 uViewProj; uniform vec3 uScale; uniform vec3 uOffset;
varying float vFade;
void main() { vec3 w = aPos * uScale + uOffset; vFade = 1.0 - clamp(length(w.xz) / 3.6, 0.0, 1.0); gl_Position = uViewProj * vec4(w, 1.0); }`;

const LINE_FS = `
precision mediump float;
varying float vFade; uniform vec3 uColor; uniform float uAlpha;
void main() { float a = uAlpha * vFade; gl_FragColor = vec4(pow(uColor, vec3(1.0 / 2.2)) * a, a); }`;

const GLOW_VS = `
attribute vec2 aCorner;
uniform mat4 uViewProj; uniform vec3 uCenter; uniform vec2 uSize; uniform vec3 uRight; uniform vec3 uUp;
varying vec2 vUv;
void main() { vUv = aCorner; vec3 w = uCenter + uRight * aCorner.x * uSize.x + uUp * aCorner.y * uSize.y; gl_Position = uViewProj * vec4(w, 1.0); }`;

const GLOW_FS = `
precision mediump float;
varying vec2 vUv; uniform vec3 uColor; uniform float uIntensity; uniform float uBeam;
void main() {
  float round = exp(-dot(vUv, vUv) * 4.0);
  float beam = pow(max(1.0 - abs(vUv.x), 0.0), 3.0) * (1.0 - smoothstep(-0.6, 1.0, vUv.y)) * smoothstep(-1.0, -0.7, vUv.y);
  float a = clamp(mix(round, beam, uBeam) * uIntensity, 0.0, 1.0);
  vec3 col = min(pow(uColor, vec3(1.0 / 2.2)), vec3(1.0));
  // Premultiplied and additive: rgb never exceeds alpha.
  gl_FragColor = vec4(col * a, a * max(col.r, max(col.g, col.b)));
}`;

interface Mesh {
  pos: WebGLBuffer;
  normal: WebGLBuffer | null;
  angle: WebGLBuffer | null;
  index: WebGLBuffer | null;
  count: number;
  mode: number;
}

interface Program {
  program: WebGLProgram;
  u: Record<string, WebGLUniformLocation | null>;
}

function compile(gl: WebGLRenderingContext, vs: string, fs: string, attribs: string[], uniforms: string[]): Program {
  const make = (type: number, source: string) => {
    const shader = gl.createShader(type)!;
    gl.shaderSource(shader, source);
    gl.compileShader(shader);
    if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) throw new Error(`shader: ${gl.getShaderInfoLog(shader)}`);
    return shader;
  };
  const program = gl.createProgram()!;
  gl.attachShader(program, make(gl.VERTEX_SHADER, vs));
  gl.attachShader(program, make(gl.FRAGMENT_SHADER, fs));
  attribs.forEach((name, index) => gl.bindAttribLocation(program, index, name));
  gl.linkProgram(program);
  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) throw new Error(`link: ${gl.getProgramInfoLog(program)}`);
  const u: Record<string, WebGLUniformLocation | null> = {};
  for (const name of uniforms) u[name] = gl.getUniformLocation(program, name);
  return { program, u };
}

function buffer(gl: WebGLRenderingContext, data: Float32Array | Uint16Array, target: number = gl.ARRAY_BUFFER): WebGLBuffer {
  const b = gl.createBuffer()!;
  gl.bindBuffer(target, b);
  gl.bufferData(target, data, gl.STATIC_DRAW);
  return b;
}

function boxMesh(gl: WebGLRenderingContext): Mesh {
  // Unit box: x, z in [-0.5, 0.5], y in [0, 1] so height scales from the floor.
  const faces: Array<{ n: Vec3; v: Vec3[] }> = [
    { n: [0, 1, 0], v: [[-0.5, 1, -0.5], [-0.5, 1, 0.5], [0.5, 1, 0.5], [0.5, 1, -0.5]] },
    { n: [0, -1, 0], v: [[-0.5, 0, -0.5], [0.5, 0, -0.5], [0.5, 0, 0.5], [-0.5, 0, 0.5]] },
    { n: [0, 0, 1], v: [[-0.5, 0, 0.5], [0.5, 0, 0.5], [0.5, 1, 0.5], [-0.5, 1, 0.5]] },
    { n: [0, 0, -1], v: [[0.5, 0, -0.5], [-0.5, 0, -0.5], [-0.5, 1, -0.5], [0.5, 1, -0.5]] },
    { n: [1, 0, 0], v: [[0.5, 0, 0.5], [0.5, 0, -0.5], [0.5, 1, -0.5], [0.5, 1, 0.5]] },
    { n: [-1, 0, 0], v: [[-0.5, 0, -0.5], [-0.5, 0, 0.5], [-0.5, 1, 0.5], [-0.5, 1, -0.5]] },
  ];
  const pos: number[] = [];
  const nor: number[] = [];
  const idx: number[] = [];
  faces.forEach((face, f) => {
    face.v.forEach((v) => { pos.push(...v); nor.push(...face.n); });
    const o = f * 4;
    idx.push(o, o + 1, o + 2, o, o + 2, o + 3);
  });
  return {
    pos: buffer(gl, new Float32Array(pos)),
    normal: buffer(gl, new Float32Array(nor)),
    angle: buffer(gl, new Float32Array(pos.length / 3)),
    index: buffer(gl, new Uint16Array(idx), gl.ELEMENT_ARRAY_BUFFER),
    count: idx.length,
    mode: gl.TRIANGLES,
  };
}

function torusMesh(gl: WebGLRenderingContext, minor: number, segments = 180, sides = 14): Mesh {
  const pos: number[] = [];
  const nor: number[] = [];
  const ang: number[] = [];
  const idx: number[] = [];
  const start = -Math.PI / 2; // arcs start at the far side (12 o'clock) and run clockwise
  for (let i = 0; i <= segments; i++) {
    const t = i / segments;
    const u = start + t * Math.PI * 2;
    for (let j = 0; j <= sides; j++) {
      const v = (j / sides) * Math.PI * 2;
      const cx = Math.cos(u), cz = Math.sin(u);
      pos.push((1 + minor * Math.cos(v)) * cx, minor * Math.sin(v), (1 + minor * Math.cos(v)) * cz);
      nor.push(Math.cos(v) * cx, Math.sin(v), Math.cos(v) * cz);
      ang.push(t * Math.PI * 2);
    }
  }
  const row = sides + 1;
  for (let i = 0; i < segments; i++) {
    for (let j = 0; j < sides; j++) {
      const a = i * row + j, b = (i + 1) * row + j;
      idx.push(a, b, a + 1, b, b + 1, a + 1);
    }
  }
  return {
    pos: buffer(gl, new Float32Array(pos)), normal: buffer(gl, new Float32Array(nor)), angle: buffer(gl, new Float32Array(ang)),
    index: buffer(gl, new Uint16Array(idx), gl.ELEMENT_ARRAY_BUFFER), count: idx.length, mode: gl.TRIANGLES,
  };
}

function sphereMesh(gl: WebGLRenderingContext, lat = 14, lon = 22): Mesh {
  const pos: number[] = [];
  const idx: number[] = [];
  for (let i = 0; i <= lat; i++) {
    const th = (i / lat) * Math.PI;
    for (let j = 0; j <= lon; j++) {
      const ph = (j / lon) * Math.PI * 2;
      pos.push(Math.sin(th) * Math.cos(ph), Math.cos(th), Math.sin(th) * Math.sin(ph));
    }
  }
  for (let i = 0; i < lat; i++) for (let j = 0; j < lon; j++) {
    const a = i * (lon + 1) + j, b = a + lon + 1;
    idx.push(a, b, a + 1, b, b + 1, a + 1);
  }
  const p = new Float32Array(pos);
  return {
    pos: buffer(gl, p), normal: buffer(gl, p), angle: buffer(gl, new Float32Array(pos.length / 3)),
    index: buffer(gl, new Uint16Array(idx), gl.ELEMENT_ARRAY_BUFFER), count: idx.length, mode: gl.TRIANGLES,
  };
}

function quadMesh(gl: WebGLRenderingContext): Mesh {
  return { pos: buffer(gl, new Float32Array([-1, -1, 1, -1, 1, 1, -1, 1])), normal: null, angle: null, index: buffer(gl, new Uint16Array([0, 1, 2, 0, 2, 3]), gl.ELEMENT_ARRAY_BUFFER), count: 6, mode: gl.TRIANGLES };
}

function circleLines(gl: WebGLRenderingContext, segments = 120): Mesh {
  const pos: number[] = [];
  for (let i = 0; i < segments; i++) {
    const a = (i / segments) * Math.PI * 2, b = ((i + 1) / segments) * Math.PI * 2;
    pos.push(Math.cos(a), 0, Math.sin(a), Math.cos(b), 0, Math.sin(b));
  }
  return { pos: buffer(gl, new Float32Array(pos)), normal: null, angle: null, index: null, count: pos.length / 3, mode: gl.LINES };
}

function lineMesh(gl: WebGLRenderingContext): Mesh {
  return { pos: buffer(gl, new Float32Array([-0.5, 0, 0, 0.5, 0, 0])), normal: null, angle: null, index: null, count: 2, mode: gl.LINES };
}

interface Anim { v: number; t: number }
const anim = (v: number): Anim => ({ v, t: v });

export interface StageRendererOptions {
  /** Called after the WebGL context is lost (the caller swaps in the fallback). */
  onLost?: () => void;
  /** Called after every drawn frame (overlays follow the camera). */
  onFrame?: () => void;
}

export function createStageRenderer(canvas: HTMLCanvasElement, options: StageRendererOptions = {}): StageRenderer | null {
  const { onLost, onFrame } = options;
  if (typeof window === 'undefined' || /jsdom/i.test(navigator.userAgent)) return null;
  const attrs: WebGLContextAttributes = { antialias: true, alpha: true, premultipliedAlpha: true, depth: true, powerPreference: 'low-power' };
  let gl = (canvas.getContext('webgl2', attrs) ?? canvas.getContext('webgl', attrs)) as WebGLRenderingContext | null;
  if (!gl) return null;
  const webgl2 = typeof WebGL2RenderingContext !== 'undefined' && gl instanceof WebGL2RenderingContext;

  let lit: Program, floor: Program, line: Program, glow: Program;
  let box: Mesh, ringTrack: Mesh, ringArc: Mesh, sphere: Mesh, quad: Mesh, circle: Mesh, seg: Mesh;

  const init = () => {
    const g = gl!;
    lit = compile(g, LIT_VS, LIT_FS, ['aPos', 'aNormal', 'aAngle'], ['uViewProj', 'uScale', 'uOffset', 'uColor', 'uEmissive', 'uAlpha', 'uClip', 'uCamPos', 'uLight', 'uTopGlow', 'uBaseShade', 'uFogNear', 'uFogFar']);
    floor = compile(g, FLOOR_VS, FLOOR_FS, ['aCorner'], ['uViewProj', 'uSize', 'uColor', 'uSpot', 'uSpotStrength', 'uAlpha']);
    line = compile(g, LINE_VS, LINE_FS, ['aPos'], ['uViewProj', 'uScale', 'uOffset', 'uColor', 'uAlpha']);
    glow = compile(g, GLOW_VS, GLOW_FS, ['aCorner'], ['uViewProj', 'uCenter', 'uSize', 'uRight', 'uUp', 'uColor', 'uIntensity', 'uBeam']);
    box = boxMesh(g);
    ringTrack = torusMesh(g, 0.018);
    ringArc = torusMesh(g, 0.034);
    sphere = sphereMesh(g);
    quad = quadMesh(g);
    circle = circleLines(g);
    seg = lineMesh(g);
  };
  try { init(); } catch { return null; }

  // ── State ───────────────────────────────────────────────────────────────
  let scene: StageSceneInput | null = null;
  let reduced = false;
  let visible = true;
  let lost = false;
  let raf = 0;
  let last = 0;
  let width = 1;
  let height = 1;
  const view = mat4(), proj = mat4(), viewProj = mat4(), inv = mat4();
  let eye: Vec3 = [0, 2, 5];
  const cam = { az: anim(0), el: anim(0.6), dist: anim(5.2), tx: anim(0), ty: anim(0.55) };
  const orbitOffset = { az: 0, el: 0 };
  const mix = anim(0); // 0 = orbits, 1 = terrain
  const rings: Record<StageMetric, Anim> = { tasks: anim(0), habits: anim(0), focus: anim(0) };
  let heights: Anim[] = [];
  let delays: number[] = [];
  let clock = 0;
  let layout = { n: 0, spacing: 0.6, width: 0.36 };
  /** The last terrain's columns: kept while the terrain sinks back into the floor. */
  let terrainColumns: StageColumnInput[] = [];

  const columnX = (i: number) => ((layout.n - 1) / 2 - i) * layout.spacing;

  const fitDistance = (halfW: number, halfH: number, halfD: number) => {
    const aspect = width / Math.max(1, height);
    const hfov = 2 * Math.atan(Math.tan(FOV / 2) * aspect);
    return Math.max((halfW + 0.3) / Math.tan(hfov / 2), (halfH + 0.25) / Math.tan(FOV / 2)) + halfD;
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

  const request = () => {
    if (raf || !visible || lost) return;
    last = performance.now();
    raf = requestAnimationFrame(frame);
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
    let busy = false;
    busy = step(cam.az, 7, dt) || busy;
    busy = step(cam.el, 7, dt) || busy;
    busy = step(cam.dist, 6, dt) || busy;
    busy = step(cam.tx, 7, dt) || busy;
    busy = step(cam.ty, 7, dt) || busy;
    busy = step(mix, 6.5, dt) || busy;
    for (const m of METRICS) busy = step(rings[m], 5, dt) || busy;
    heights.forEach((h, i) => {
      if (!reduced && clock < delays[i]) { busy = true; return; }
      busy = step(h, 9, dt) || busy;
    });
    draw();
    onFrame?.();
    if (busy) request();
  }

  const setMesh = (mesh: Mesh, withNormals: boolean) => {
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
  };

  const drawMesh = (mesh: Mesh) => {
    const g = gl!;
    if (mesh.index) g.drawElements(mesh.mode, mesh.count, g.UNSIGNED_SHORT, 0);
    else g.drawArrays(mesh.mode, 0, mesh.count);
  };

  const litDraw = (mesh: Mesh, scale: Vec3, offset: Vec3, color: Vec3, o: { emissive?: number; alpha?: number; clip?: number; top?: number; base?: number } = {}) => {
    const g = gl!;
    g.uniform3fv(lit.u.uScale, scale);
    g.uniform3fv(lit.u.uOffset, offset);
    g.uniform3fv(lit.u.uColor, color);
    g.uniform1f(lit.u.uEmissive, o.emissive ?? 0.04);
    g.uniform1f(lit.u.uAlpha, o.alpha ?? 1);
    g.uniform1f(lit.u.uClip, o.clip ?? 10);
    g.uniform1f(lit.u.uTopGlow, o.top ?? 0);
    g.uniform1f(lit.u.uBaseShade, o.base ?? 1);
    drawMesh(mesh);
  };

  const glowDraw = (center: Vec3, size: [number, number], color: Vec3, intensity: number, beam = 0) => {
    const g = gl!;
    g.uniform3fv(glow.u.uCenter, center);
    g.uniform2f(glow.u.uSize, size[0], size[1]);
    g.uniform3fv(glow.u.uColor, color);
    g.uniform1f(glow.u.uIntensity, intensity);
    g.uniform1f(glow.u.uBeam, beam);
    drawMesh(quad);
  };

  function draw() {
    const g = gl;
    if (!g || !scene || lost) return;
    g.viewport(0, 0, canvas.width, canvas.height);
    g.clearColor(0, 0, 0, 0);
    g.clear(g.COLOR_BUFFER_BIT | g.DEPTH_BUFFER_BIT);

    const az = cam.az.v, el = cam.el.v, dist = cam.dist.v;
    const target: Vec3 = [cam.tx.v, cam.ty.v, 0];
    eye = [target[0] + dist * Math.sin(az) * Math.cos(el), target[1] + dist * Math.sin(el), target[2] + dist * Math.cos(az) * Math.cos(el)];
    perspective(proj, FOV, width / Math.max(1, height), 0.1, 60);
    lookAt(view, eye, target, [0, 1, 0]);
    multiply(viewProj, proj, view);
    invert(inv, viewProj);

    const p = scene.palette;
    const t = mix.v; // terrain amount
    const o = 1 - t; // orbit amount
    const selected = scene.selected;
    const selectedMetric = scene.selectedMetric;

    g.enable(g.BLEND);
    g.blendFunc(g.ONE, g.ONE_MINUS_SRC_ALPHA);
    g.disable(g.CULL_FACE);

    // Floor light pool (no depth write: it never hides anything).
    g.disable(g.DEPTH_TEST);
    g.useProgram(floor.program);
    g.uniformMatrix4fv(floor.u.uViewProj, false, viewProj);
    g.uniform1f(floor.u.uSize, 4.2);
    g.uniform3fv(floor.u.uColor, p.floor);
    g.uniform1f(floor.u.uAlpha, 0.9);
    let spot: [number, number] = [0, 0];
    let spotStrength = 0;
    if (t > 0.5 && selected !== null && selected >= 0 && selected < layout.n) { spot = [columnX(selected) / 4.2, 0]; spotStrength = 0.7 * t; }
    g.uniform2f(floor.u.uSpot, spot[0], spot[1]);
    g.uniform1f(floor.u.uSpotStrength, spotStrength);
    setMesh(quad, false);
    drawMesh(quad);

    // Orbit guide circles on the floor and the terrain row baselines.
    g.useProgram(line.program);
    g.uniformMatrix4fv(line.u.uViewProj, false, viewProj);
    setMesh(circle, false);
    if (o > 0.01) {
      for (const m of METRICS) {
        const r = RING_R[m] * (0.7 + 0.3 * o);
        g.uniform3fv(line.u.uScale, [r, 1, r]);
        g.uniform3fv(line.u.uOffset, [0, 0.002, 0]);
        g.uniform3fv(line.u.uColor, p[m]);
        g.uniform1f(line.u.uAlpha, 0.22 * o);
        drawMesh(circle);
      }
    }
    if (t > 0.01 && layout.n > 0) {
      setMesh(seg, false);
      const rowW = layout.n * layout.spacing + 0.2;
      for (const m of METRICS) {
        g.uniform3fv(line.u.uScale, [rowW, 1, 1]);
        g.uniform3fv(line.u.uOffset, [0, 0.002, ROW_Z[m] + 0.3]);
        g.uniform3fv(line.u.uColor, p[m]);
        g.uniform1f(line.u.uAlpha, 0.28 * t);
        drawMesh(seg);
      }
    }

    // Solid geometry.
    g.enable(g.DEPTH_TEST);
    g.depthMask(true);
    g.useProgram(lit.program);
    g.uniformMatrix4fv(lit.u.uViewProj, false, viewProj);
    g.uniform3fv(lit.u.uCamPos, eye);
    g.uniform3fv(lit.u.uLight, [-0.45, 0.9, 0.55]);
    g.uniform1f(lit.u.uFogNear, dist * 0.7);
    g.uniform1f(lit.u.uFogFar, dist * 1.6);

    if (t > 0.01 && layout.n > 0) {
      setMesh(box, true);
      const w = layout.width;
      heights.forEach((h, k) => {
        const i = Math.floor(k / 3);
        const m = METRICS[k % 3];
        const col = terrainColumns[i];
        if (!col) return;
        const isSel = selected === i;
        const dim = (selected !== null && !isSel) || (selectedMetric !== null && selectedMetric !== m) ? 0.55 : 1;
        const color: Vec3 = [p[m][0] * dim, p[m][1] * dim, p[m][2] * dim];
        const hv = Math.max(0.025, h.v * COLUMN_H) * t;
        const over = h.t > 1 ? 0.35 : 0;
        litDraw(box, [w, hv, 0.42], [columnX(i), 0, ROW_Z[m]], color, {
          emissive: isSel ? 0.42 : col.isToday ? 0.2 : 0.05,
          top: 0.35 + over,
          base: 0.35,
        });
      });
    }

    if (o > 0.01) {
      setMesh(ringArc, true);
      for (const m of METRICS) {
        const r = RING_R[m] * (0.7 + 0.3 * o);
        const progress = Math.min(1, rings[m].v);
        if (progress <= 0.001) continue;
        const emph = selectedMetric === m ? 0.55 : selectedMetric ? 0.08 : 0.22;
        litDraw(ringArc, [r, 1, r], [0, RING_Y, 0], p[m], { emissive: emph, clip: progress * Math.PI * 2, alpha: o });
      }
      // Core and planets.
      setMesh(sphere, true);
      litDraw(sphere, [0.3 * o, 0.3 * o, 0.3 * o], [0, RING_Y, 0], p.core, { emissive: 0.75, alpha: o });
      for (const m of METRICS) {
        const progress = Math.min(1, rings[m].v);
        if (progress <= 0.001) continue;
        const r = RING_R[m] * (0.7 + 0.3 * o);
        const a = -Math.PI / 2 + progress * Math.PI * 2;
        const size = (selectedMetric === m ? 0.11 : 0.085) * o;
        litDraw(sphere, [size, size, size], [Math.cos(a) * r, RING_Y, Math.sin(a) * r], p[m], { emissive: 0.6, alpha: o });
      }
    }

    // Translucent layers: ring tracks and goal slabs.
    g.depthMask(false);
    if (o > 0.01) {
      setMesh(ringTrack, true);
      for (const m of METRICS) {
        const r = RING_R[m] * (0.7 + 0.3 * o);
        litDraw(ringTrack, [r, 1, r], [0, RING_Y, 0], p[m], { emissive: 0.1, alpha: 0.28 * o });
      }
    }
    if (t > 0.01 && layout.n > 0) {
      setMesh(box, true);
      const rowW = layout.n * layout.spacing + 0.1;
      for (const m of METRICS) {
        litDraw(box, [rowW, 0.012, 0.5], [0, COLUMN_H * t, ROW_Z[m]], p[m], { emissive: 0.5, alpha: 0.16 * t });
      }
    }

    // Light: additive glows, never written to depth.
    g.blendFunc(g.ONE, g.ONE);
    g.useProgram(glow.program);
    g.uniformMatrix4fv(glow.u.uViewProj, false, viewProj);
    g.uniform3fv(glow.u.uRight, [view[0], view[4], view[8]]);
    g.uniform3fv(glow.u.uUp, [view[1], view[5], view[9]]);
    setMesh(quad, false);
    if (o > 0.01) {
      glowDraw([0, RING_Y, 0], [0.95 * o, 0.95 * o], p.core, 0.55 * o);
      for (const m of METRICS) {
        const progress = Math.min(1, rings[m].v);
        if (progress <= 0.001) continue;
        const r = RING_R[m] * (0.7 + 0.3 * o);
        const a = -Math.PI / 2 + progress * Math.PI * 2;
        glowDraw([Math.cos(a) * r, RING_Y, Math.sin(a) * r], [0.3 * o, 0.3 * o], p[m], (selectedMetric === m ? 0.75 : 0.4) * o);
      }
    }
    if (t > 0.01 && layout.n > 0) {
      terrainColumns.forEach((col, i) => {
        const x = columnX(i);
        if (col.isToday) glowDraw([x, COLUMN_H * 0.95 * t, 0], [layout.width * 0.9 + 0.05, COLUMN_H * 0.95 * t], p.core, 0.22 * t, 1);
        if (col.isBest) glowDraw([x, (COLUMN_H + 0.22) * t, ROW_Z.focus], [0.16, 0.16], p.core, 0.8 * t);
        if (selected === i) {
          for (const m of METRICS) {
            const h = heights[i * 3 + METRICS.indexOf(m)];
            glowDraw([x, Math.max(0.03, h.v * COLUMN_H) * t + 0.02, ROW_Z[m]], [layout.width * 1.6 + 0.06, 0.16], p[m], 0.6 * t);
          }
        }
      });
    }
    g.depthMask(true);
  }

  const resize = () => {
    const rect = canvas.getBoundingClientRect();
    const dpr = Math.min(window.devicePixelRatio || 1, reduced ? 1.5 : 2);
    width = Math.max(1, rect.width);
    height = Math.max(1, rect.height);
    const w = Math.max(1, Math.round(width * dpr));
    const h = Math.max(1, Math.round(height * dpr));
    if (canvas.width !== w || canvas.height !== h) { canvas.width = w; canvas.height = h; }
    retargetCamera();
    request();
  };

  const onLostEvent = (event: Event) => {
    event.preventDefault();
    lost = true;
    if (raf) cancelAnimationFrame(raf);
    raf = 0;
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
      request();
    },
    resize,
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
    project(target) {
      if (!scene) return null;
      let point: Vec3 | null = null;
      if (mix.t > 0.5 && target.index !== undefined && target.index >= 0 && target.index < layout.n) {
        const base = target.index * 3;
        if (!heights[base]) return null;
        if (target.metric) {
          const h = heights[base + METRICS.indexOf(target.metric)];
          point = [columnX(target.index), Math.max(0.03, h.v * COLUMN_H) * mix.v, ROW_Z[target.metric]];
        } else {
          const top = Math.max(heights[base].v, heights[base + 1].v, heights[base + 2].v);
          point = [columnX(target.index), Math.max(0.03, top * COLUMN_H) * mix.v + 0.12, 0];
        }
      } else if (mix.t <= 0.5 && target.metric) {
        const progress = Math.min(1, rings[target.metric].v);
        const r = RING_R[target.metric] * (0.7 + 0.3 * (1 - mix.v));
        const a = -Math.PI / 2 + progress * Math.PI * 2;
        point = [Math.cos(a) * r, RING_Y, Math.sin(a) * r];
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
      else if (raf) { cancelAnimationFrame(raf); raf = 0; }
    },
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
  return renderer;
}
