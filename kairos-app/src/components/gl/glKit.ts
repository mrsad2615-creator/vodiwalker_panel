import type { Vec3 } from './glMath';

/**
 * The shared WebGL kit: the shaders, the meshes and the small helpers that the
 * command stage (Home), the task field and the habit field all draw with.
 * Moved verbatim out of stageRenderer.ts (R23), so Home renders exactly as before.
 *
 * - LIT: lambert + hemisphere + rim + a soft specular, a floor-shade ramp, an
 *   angular clip for progress arcs and distance fog; premultiplied output.
 * - FLOOR: a soft light pool with an optional spot.
 * - LINE: fading guide lines on the floor.
 * - GLOW: camera-facing additive light (round or a beam).
 */

export const LIT_VS = `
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

export const LIT_FS = `
precision mediump float;
varying vec3 vNormal; varying vec3 vWorld; varying float vLocalY; varying float vAngle;
uniform vec3 uColor; uniform float uEmissive; uniform float uAlpha; uniform float uClip;
uniform vec3 uCamPos; uniform vec3 uLight; uniform float uTopGlow; uniform float uBaseShade;
uniform float uFogNear; uniform float uFogFar;
void main() {
  if (vAngle > uClip) discard;
  // A partial arc starts as a soft tail instead of a cut tube (at most half its
  // length); a full ring or a track (clip >= 2pi) stays whole.
  float tail = mix(smoothstep(0.0, min(0.16, uClip * 0.5), vAngle), 1.0, step(6.28, uClip));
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
  float a = uAlpha * tail;
  gl_FragColor = vec4(col * a, a);
}`;

export const FLOOR_VS = `
attribute vec2 aCorner;
uniform mat4 uViewProj; uniform float uSize;
varying vec2 vUv;
void main() { vUv = aCorner; gl_Position = uViewProj * vec4(aCorner.x * uSize, 0.0, aCorner.y * uSize, 1.0); }`;

export const FLOOR_FS = `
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

export const LINE_VS = `
attribute vec3 aPos;
uniform mat4 uViewProj; uniform vec3 uScale; uniform vec3 uOffset;
varying float vFade;
void main() { vec3 w = aPos * uScale + uOffset; vFade = 1.0 - clamp(length(w.xz) / 3.6, 0.0, 1.0); gl_Position = uViewProj * vec4(w, 1.0); }`;

export const LINE_FS = `
precision mediump float;
varying float vFade; uniform vec3 uColor; uniform float uAlpha;
void main() { float a = uAlpha * vFade; gl_FragColor = vec4(pow(uColor, vec3(1.0 / 2.2)) * a, a); }`;

export const GLOW_VS = `
attribute vec2 aCorner;
uniform mat4 uViewProj; uniform vec3 uCenter; uniform vec2 uSize; uniform vec3 uRight; uniform vec3 uUp;
varying vec2 vUv;
void main() { vUv = aCorner; vec3 w = uCenter + uRight * aCorner.x * uSize.x + uUp * aCorner.y * uSize.y; gl_Position = uViewProj * vec4(w, 1.0); }`;

export const GLOW_FS = `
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

/**
 * Pixel-ratio cap for the WebGL scenes (R32). A 6.7-inch 1080p phone reports
 * DPR 2.75; at 2 the stage drew 2× the pixels of 1.75 for no visible gain once
 * antialiasing smooths the edges (~23 % fewer fragments per frame).
 */
export const GL_DPR_CAP = 1.75;
export const GL_DPR_CAP_REDUCED = 1.5;

export interface Mesh {
  pos: WebGLBuffer;
  normal: WebGLBuffer | null;
  angle: WebGLBuffer | null;
  index: WebGLBuffer | null;
  count: number;
  mode: number;
}

export interface Program {
  program: WebGLProgram;
  u: Record<string, WebGLUniformLocation | null>;
}

export interface ProgramSpec {
  vs: string;
  fs: string;
  attribs: string[];
  uniforms: string[];
}

/**
 * Sizes a canvas's drawing buffer from its laid-out box (CSS pixels × the capped
 * pixel ratio) before its context is created (R26). A context made on an unsized
 * canvas allocates 300×150 and reallocates on the first resize — width, then
 * height — and every allocation costs synchronous GPU round trips
 * (CheckFramebufferStatus, GetError). A canvas with no box yet keeps the default.
 */
export function presizeCanvas(canvas: HTMLCanvasElement, dprCap: number): void {
  const w = canvas.clientWidth;
  const h = canvas.clientHeight;
  if (!(w > 0) || !(h > 0)) return;
  const dpr = Math.min((typeof window !== 'undefined' && window.devicePixelRatio) || 1, dprCap);
  canvas.width = Math.max(1, Math.round(w * dpr));
  canvas.height = Math.max(1, Math.round(h * dpr));
}

/**
 * The canvas's laid-out size in CSS pixels, unaffected by transforms (R26). The
 * drawing buffer follows the layout box: getBoundingClientRect() also scales with
 * any transform on the way up — a room's entrance (Habits scale(0.97), Home
 * scale(0.985)) — so a renderer that measured itself mid-entrance reallocated its
 * buffer to the scaled size, and the ResizeObserver (layout size) reallocated it
 * back: two reallocations, 8 synchronous GPU round trips each (measured 4.8–9.5 s
 * of main-thread wait on the Habits revisit, software GL at 2× CPU). Whole pixels:
 * under one device pixel from the observer's fractional size, which
 * bufferNeedsResize treats as the same size.
 */
export function layoutSize(canvas: { clientWidth: number; clientHeight: number }): { width: number; height: number } {
  return { width: canvas.clientWidth, height: canvas.clientHeight };
}

/**
 * Whether the buffer must be reallocated for a wanted size. Two device pixels
 * either way is rounding (a box measured in whole CSS pixels before the context
 * existed, in fractional ones by the ResizeObserver), not a new size: the
 * picture is stretched by under 0.3 % instead of paying a reallocation.
 */
export function bufferNeedsResize(canvas: { width: number; height: number }, w: number, h: number): boolean {
  return Math.abs(canvas.width - w) > 2 || Math.abs(canvas.height - h) > 2;
}

/**
 * Resizes a WebGL canvas's drawing buffer, writing only the dimension that
 * changed: each write reallocates the buffer, with its synchronous GPU round
 * trips (writing both, as before, reallocated twice even when one had changed).
 */
export function setBufferSize(canvas: { width: number; height: number }, w: number, h: number): void {
  if (canvas.width !== w) canvas.width = w;
  if (canvas.height !== h) canvas.height = h;
}

/**
 * Gives a parked WebGL canvas's drawing buffer back with one reallocation:
 * 1 × height keeps almost nothing, and restoring it later writes the width only.
 */
export function trimBuffer(canvas: { width: number; height: number }): void {
  if (canvas.width !== 1) canvas.width = 1;
}

/**
 * Compiles and links every program first, and only then asks for the results.
 *
 * Every status query is a synchronous round trip to the GPU process, and asking
 * right after each link makes the driver finish that program before the next one
 * is even submitted. Submitting all of them first lets the GPU process (and, with
 * KHR_parallel_shader_compile, its worker threads) compile them side by side, so
 * the wait is about the slowest program instead of the sum (R24). Only the link
 * status is read, and the shader logs only when linking failed; the programs are
 * identical to compiling them one by one.
 */
export function compileAll(gl: WebGLRenderingContext, specs: readonly ProgramSpec[]): Program[] {
  // Asking for the extension is what turns parallel compilation on.
  gl.getExtension('KHR_parallel_shader_compile');
  const make = (type: number, source: string) => {
    const shader = gl.createShader(type)!;
    gl.shaderSource(shader, source);
    gl.compileShader(shader);
    return shader;
  };
  const pending = specs.map((spec) => {
    const vertex = make(gl.VERTEX_SHADER, spec.vs);
    const fragment = make(gl.FRAGMENT_SHADER, spec.fs);
    const program = gl.createProgram()!;
    gl.attachShader(program, vertex);
    gl.attachShader(program, fragment);
    spec.attribs.forEach((name, index) => gl.bindAttribLocation(program, index, name));
    gl.linkProgram(program);
    return { spec, program, vertex, fragment };
  });
  return pending.map(({ spec, program, vertex, fragment }) => {
    if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
      const log = gl.getShaderInfoLog(vertex) || gl.getShaderInfoLog(fragment) || gl.getProgramInfoLog(program);
      throw new Error(`link: ${log}`);
    }
    // A linked program keeps its binary: the shader objects are no longer needed.
    gl.detachShader(program, vertex);
    gl.detachShader(program, fragment);
    gl.deleteShader(vertex);
    gl.deleteShader(fragment);
    const u: Record<string, WebGLUniformLocation | null> = {};
    for (const name of spec.uniforms) u[name] = gl.getUniformLocation(program, name);
    return { program, u };
  });
}

export function buffer(gl: WebGLRenderingContext, data: Float32Array | Uint16Array, target: number = gl.ARRAY_BUFFER): WebGLBuffer {
  const b = gl.createBuffer()!;
  gl.bindBuffer(target, b);
  gl.bufferData(target, data, gl.STATIC_DRAW);
  return b;
}

export function boxMesh(gl: WebGLRenderingContext): Mesh {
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

export function torusMesh(gl: WebGLRenderingContext, minor: number, segments = 180, sides = 14): Mesh {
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

export function sphereMesh(gl: WebGLRenderingContext, lat = 14, lon = 22): Mesh {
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

export function quadMesh(gl: WebGLRenderingContext): Mesh {
  return { pos: buffer(gl, new Float32Array([-1, -1, 1, -1, 1, 1, -1, 1])), normal: null, angle: null, index: buffer(gl, new Uint16Array([0, 1, 2, 0, 2, 3]), gl.ELEMENT_ARRAY_BUFFER), count: 6, mode: gl.TRIANGLES };
}

export function circleLines(gl: WebGLRenderingContext, segments = 120): Mesh {
  const pos: number[] = [];
  for (let i = 0; i < segments; i++) {
    const a = (i / segments) * Math.PI * 2, b = ((i + 1) / segments) * Math.PI * 2;
    pos.push(Math.cos(a), 0, Math.sin(a), Math.cos(b), 0, Math.sin(b));
  }
  return { pos: buffer(gl, new Float32Array(pos)), normal: null, angle: null, index: null, count: pos.length / 3, mode: gl.LINES };
}

export function lineMesh(gl: WebGLRenderingContext): Mesh {
  return { pos: buffer(gl, new Float32Array([-0.5, 0, 0, 0.5, 0, 0])), normal: null, angle: null, index: null, count: 2, mode: gl.LINES };
}

export interface Anim { v: number; t: number }
export const anim = (v: number): Anim => ({ v, t: v });
