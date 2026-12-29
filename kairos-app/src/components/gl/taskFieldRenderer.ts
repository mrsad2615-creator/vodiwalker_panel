import type { EisenhowerQuadrant } from '@/types/domain';
import { rayAabb, rayPlaneY, type Vec3 } from './glMath';
import { anim, buffer, torusMesh, type Anim, type Mesh } from './glKit';
import { createFieldEngine, dynamicLines, stepAnim, type FieldEngine, type FieldHooks, type FrameContext } from './fieldEngine';

/**
 * The task map renderer (R23): the Eisenhower field as lit 3D geometry.
 *
 * - Four floor tiles, one per quadrant: quadrant 1 at the far right (where a
 *   Persian reader starts), quadrant 4 at the near left.
 * - One pillar per open task, standing where the model (lib/taskField) put it;
 *   its height is the priority score. With subtasks the pillar is glass filled
 *   to the share already done.
 * - A red ring at the foot marks a task past its deadline, a pale ring one due
 *   today; a task waiting for another is drawn as glass and tied to it by a
 *   thread; a task in progress carries a light on top.
 * - Selecting a quadrant flies the camera there; selecting a task lights it.
 * - Pillars rise once when the map opens, slide when a task moves and sink when
 *   it is done. Nothing loops; frames stop when the motion ends.
 */

export interface TaskPillarInput {
  id: string;
  quadrant: EisenhowerQuadrant;
  /** Field units, -1..1. */
  x: number;
  z: number;
  /** 0..1 (score / 100). */
  height: number;
  /** Share of subtasks done; null without subtasks. */
  fill: number | null;
  overdue: boolean;
  dueToday: boolean;
  blocked: boolean;
  inProgress: boolean;
  /** Drawn tasks this one waits for. */
  blockers: string[];
}

export interface TaskFieldPalette {
  q1: Vec3;
  q2: Vec3;
  q3: Vec3;
  q4: Vec3;
  danger: Vec3;
  today: Vec3;
  core: Vec3;
  floor: Vec3;
  line: Vec3;
}

export interface TaskFieldInput {
  pillars: TaskPillarInput[];
  /** Pillar width in field units. */
  footprint: number;
  selectedQuadrant: EisenhowerQuadrant | null;
  selectedId: string | null;
  palette: TaskFieldPalette;
}

export interface TaskFieldPick {
  id?: string;
  quadrant?: EisenhowerQuadrant;
}

export type TaskFieldTarget = { id: string } | { quadrant: EisenhowerQuadrant };

export interface TaskFieldRenderer {
  readonly webgl2: boolean;
  update(input: TaskFieldInput): void;
  setReducedMotion(reduced: boolean): void;
  resize(size?: { width: number; height: number }): void;
  /** Frees the drawing buffer while the canvas is hidden and parked (see glKeeper). */
  trim(): void;
  pick(clientX: number, clientY: number): TaskFieldPick | null;
  /** CSS-pixel point of a pillar top or a quadrant's label corner; null when off screen. */
  project(target: TaskFieldTarget): { x: number; y: number } | null;
  orbit(dxPx: number, dyPx: number): void;
  resetOrbit(): void;
  setVisible(visible: boolean): void;
  /** R26: callbacks of the component that now owns the canvas (see glKeeper spares). */
  rebind(options: TaskFieldOptions): void;
  /** R26: forgets the drawn field, so the next update() opens the map as a new renderer would. */
  reset(): void;
  readonly lost: boolean;
  dispose(): void;
}

const QUADS: EisenhowerQuadrant[] = ['q1', 'q2', 'q3', 'q4'];
/** Half the field's width in world units. */
export const FIELD = 1.7;
const H_MAX = 1.25;
const MIN_H = 0.05;
const TILE_GAP = 0.06;
const SIDE: Record<EisenhowerQuadrant, { sx: number; sz: number }> = {
  q1: { sx: 1, sz: -1 },
  q2: { sx: -1, sz: -1 },
  q3: { sx: 1, sz: 1 },
  q4: { sx: -1, sz: 1 },
};

export function quadrantAt(x: number, z: number): EisenhowerQuadrant {
  if (z <= 0) return x >= 0 ? 'q1' : 'q2';
  return x >= 0 ? 'q3' : 'q4';
}

interface Pillar {
  id: string;
  q: EisenhowerQuadrant;
  x: Anim;
  z: Anim;
  h: Anim;
  fill: Anim;
  life: Anim;
  hasFill: boolean;
  overdue: boolean;
  dueToday: boolean;
  blocked: boolean;
  inProgress: boolean;
  blockers: string[];
  delay: number;
  dying: boolean;
}

export interface TaskFieldOptions {
  onLost?: () => void;
  onFrame?: () => void;
  /** The motion setting at creation (see FieldEngineOptions.reducedMotion). */
  reducedMotion?: boolean;
}

export function createTaskFieldRenderer(canvas: HTMLCanvasElement, options: TaskFieldOptions = {}): TaskFieldRenderer | null {
  let input: TaskFieldInput | null = null;
  const pillars = new Map<string, Pillar>();
  const emph: Record<EisenhowerQuadrant, Anim> = { q1: anim(1), q2: anim(1), q3: anim(1), q4: anim(1) };
  let clock = 0;
  let first = true;
  let segZ: Mesh;
  let footRing: Mesh;
  let tethers: ReturnType<typeof dynamicLines>;
  let engine: FieldEngine | null = null;

  const tileCenter = (q: EisenhowerQuadrant): Vec3 => {
    const c = (FIELD + TILE_GAP / 2) / 2;
    return [SIDE[q].sx * c, 0, SIDE[q].sz * c];
  };
  const tileSize = FIELD - TILE_GAP / 2;
  const width = () => Math.max(0.05, (input?.footprint ?? 0.12) * FIELD);
  const heightOf = (p: Pillar) => Math.max(MIN_H, p.h.v * H_MAX) * p.life.v;

  const hooks: FieldHooks = {
    init(gl: WebGLRenderingContext) {
      segZ = { pos: buffer(gl, new Float32Array([0, 0, -0.5, 0, 0, 0.5])), normal: null, angle: null, index: null, count: 2, mode: gl.LINES };
      footRing = torusMesh(gl, 0.16, 56, 8);
      tethers = dynamicLines(gl);
    },
    pose() {
      const e = engine!;
      const q = input?.selectedQuadrant ?? null;
      if (q) {
        const c = tileCenter(q);
        const sel = input?.selectedId ? pillars.get(input.selectedId) : undefined;
        const target: Vec3 = sel && !sel.dying
          ? [c[0] * 0.45 + sel.x.t * FIELD * 0.55, 0.22 + sel.h.t * H_MAX * 0.3, c[2] * 0.45 + sel.z.t * FIELD * 0.55]
          : [c[0], 0.26, c[2] + 0.05];
        return { az: SIDE[q].sx * 0.16, el: 0.98, dist: e.fitDistance(FIELD * 0.6, 0.6, 0.35) * (sel ? 0.94 : 1), target };
      }
      return { az: 0, el: 0.88, dist: e.fitDistance(FIELD * 1.04, 0.75, 0.75), target: [0, 0.26, 0.16] };
    },
    step(dt: number, snap: boolean) {
      clock += dt;
      let busy = false;
      for (const q of QUADS) busy = stepAnim(emph[q], 6, dt, snap) || busy;
      for (const p of pillars.values()) {
        if (!snap && clock < p.delay) { busy = true; continue; }
        busy = stepAnim(p.life, 7, dt, snap) || busy;
        busy = stepAnim(p.h, 8, dt, snap) || busy;
        busy = stepAnim(p.x, 8, dt, snap, 0.001) || busy;
        busy = stepAnim(p.z, 8, dt, snap, 0.001) || busy;
        busy = stepAnim(p.fill, 8, dt, snap) || busy;
        if (p.dying && p.life.v <= 0.001) pillars.delete(p.id);
      }
      return busy;
    },
    draw(f: FrameContext) {
      if (!input) return;
      const pal = input.palette;
      const sel = input.selectedId ? pillars.get(input.selectedId) : undefined;
      const w = width();
      const pool = FIELD * 1.5;

      // Floor light, with a spot under the selected task.
      f.floor(pool, pal.floor, 0.8, sel ? [(sel.x.v * FIELD) / pool, (sel.z.v * FIELD) / pool] : [0, 0], sel ? 0.75 : 0);

      // The two axes between the quadrants.
      f.beginLines(false);
      f.line(f.kit.seg, [FIELD * 2 + 0.2, 1, 1], [0, 0.004, 0], pal.line, 0.55);
      f.line(segZ, [1, 1, FIELD * 2 + 0.2], [0, 0.004, 0], pal.line, 0.55);

      // Quadrant tiles: glass slabs, brighter for the selected quadrant.
      f.beginLit(true);
      for (const q of QUADS) {
        const c = tileCenter(q);
        const e = emph[q].v;
        const chosen = input.selectedQuadrant === q;
        f.lit(f.kit.box, [tileSize, 0.016, tileSize], c, pal[q], { emissive: chosen ? 0.55 : 0.3, alpha: 0.07 + 0.1 * e + (chosen ? 0.06 : 0) });
      }

      // Solid pillars (glass ones are drawn in the translucent pass).
      f.beginLit(false);
      const shade = (p: Pillar): Vec3 => {
        const k = (0.42 + 0.58 * emph[p.q].v) * (sel && sel.id !== p.id ? 0.82 : 1);
        const c = pal[p.q];
        return [c[0] * k, c[1] * k, c[2] * k];
      };
      for (const p of pillars.values()) {
        if (p.blocked || p.life.v <= 0.001) continue;
        const h = heightOf(p);
        const solid = p.hasFill ? Math.max(0.025, h * p.fill.v) : h;
        const isSel = sel?.id === p.id;
        f.lit(f.kit.box, [w, solid, w], [p.x.v * FIELD, 0, p.z.v * FIELD], shade(p), {
          emissive: isSel ? 0.45 : p.overdue ? 0.16 : 0.07,
          top: p.inProgress ? 0.7 : 0.3,
          base: 0.42,
        });
      }
      // Rings at the foot: past the deadline (red) or due today (pale).
      for (const p of pillars.values()) {
        if (!p.overdue && !p.dueToday) continue;
        const r = w * 0.7;
        f.lit(footRing, [r, r, r], [p.x.v * FIELD, 0.02, p.z.v * FIELD], p.overdue ? pal.danger : pal.today, { emissive: p.overdue ? 0.75 : 0.45, alpha: p.life.v });
      }

      // Glass: the unfinished share of pillars with subtasks, and tasks that wait.
      f.beginLit(true);
      for (const p of pillars.values()) {
        if (p.life.v <= 0.001) continue;
        const h = heightOf(p);
        const x = p.x.v * FIELD;
        const z = p.z.v * FIELD;
        if (p.blocked) {
          const c = shade(p);
          const grey: Vec3 = [c[0] * 0.55 + 0.12, c[1] * 0.55 + 0.12, c[2] * 0.55 + 0.12];
          f.lit(f.kit.box, [w, h, w], [x, 0, z], grey, { emissive: sel?.id === p.id ? 0.35 : 0.06, alpha: 0.34 * p.life.v, top: 0.2 });
        } else if (p.hasFill && p.fill.v < 0.999) {
          const solid = Math.max(0.025, h * p.fill.v);
          f.lit(f.kit.box, [w * 0.98, Math.max(0.001, h - solid), w * 0.98], [x, solid, z], shade(p), { emissive: 0.14, alpha: 0.3 * p.life.v, top: p.inProgress ? 0.5 : 0.2 });
        }
      }

      // Threads from a waiting task to what it waits for.
      const points: number[] = [];
      for (const p of pillars.values()) {
        if (!p.blocked || p.life.v <= 0.05) continue;
        for (const id of p.blockers) {
          const b = pillars.get(id);
          if (!b || b.life.v <= 0.05) continue;
          points.push(p.x.v * FIELD, heightOf(p) + 0.015, p.z.v * FIELD, b.x.v * FIELD, heightOf(b) + 0.015, b.z.v * FIELD);
        }
      }
      if (points.length) {
        tethers.set(points);
        f.beginLines(true);
        f.line(tethers.mesh, [1, 1, 1], [0, 0, 0], pal.today, 0.95);
      }

      // Light: the selected task's beam, a lamp on tasks in progress, a halo where a deadline passed.
      f.beginGlow();
      for (const p of pillars.values()) {
        if (p.life.v <= 0.05) continue;
        const h = heightOf(p);
        const x = p.x.v * FIELD;
        const z = p.z.v * FIELD;
        if (p.inProgress && !p.blocked) f.glow([x, h + 0.06, z], [0.13, 0.13], pal.core, 0.75 * p.life.v);
        if (p.overdue) f.glow([x, 0.03, z], [w * 1.25, w * 0.85], pal.danger, 0.24 * p.life.v);
      }
      if (sel && sel.life.v > 0.05) {
        const h = heightOf(sel);
        f.glow([sel.x.v * FIELD, h * 0.95, sel.z.v * FIELD], [w * 1.1 + 0.05, h * 0.95 + 0.05], pal.core, 0.3, 1);
        f.glow([sel.x.v * FIELD, h + 0.04, sel.z.v * FIELD], [0.22, 0.22], pal[sel.q], 0.8);
      }
    },
  };

  engine = createFieldEngine(canvas, hooks, { onLost: options.onLost, onFrame: options.onFrame, reducedMotion: options.reducedMotion });
  if (!engine) return null;
  const e = engine;

  return {
    webgl2: e.webgl2,
    update(next) {
      input = next;
      const seen = new Set<string>();
      next.pillars.forEach((row, order) => {
        seen.add(row.id);
        let p = pillars.get(row.id);
        if (!p) {
          p = {
            id: row.id, q: row.quadrant, x: anim(row.x), z: anim(row.z), h: anim(row.height), fill: anim(row.fill ?? 1), life: anim(0),
            hasFill: row.fill !== null, overdue: false, dueToday: false, blocked: false, inProgress: false, blockers: [],
            // The map opens with the tallest pillars rising first; later arrivals rise at once.
            delay: first ? clock + Math.min(order * 0.022, 0.8) : clock,
            dying: false,
          };
          pillars.set(row.id, p);
        }
        p.q = row.quadrant;
        p.x.t = row.x;
        p.z.t = row.z;
        p.h.t = row.height;
        p.fill.t = row.fill ?? 1;
        p.hasFill = row.fill !== null;
        p.life.t = 1;
        p.dying = false;
        p.overdue = row.overdue;
        p.dueToday = row.dueToday;
        p.blocked = row.blocked;
        p.inProgress = row.inProgress;
        p.blockers = row.blockers;
      });
      for (const p of pillars.values()) {
        if (!seen.has(p.id)) { p.dying = true; p.life.t = 0; }
      }
      for (const q of QUADS) emph[q].t = next.selectedQuadrant === null || next.selectedQuadrant === q ? 1 : 0.3;
      if (first) {
        first = false;
        e.settle(true);
      } else {
        e.retarget();
        e.request();
      }
    },
    setReducedMotion(value) { e.setReducedMotion(value); },
    resize(size) { e.resize(size); },
    trim() { e.trim(); },
    pick(clientX, clientY) {
      const ray = e.ray(clientX, clientY);
      if (!ray) return null;
      const w = width();
      let best: Pillar | null = null;
      let bestT = Infinity;
      for (const p of pillars.values()) {
        if (p.dying) continue;
        const half = Math.max(w * 0.75, 0.08);
        const top = Math.max(0.24, p.h.t * H_MAX);
        const x = p.x.t * FIELD;
        const z = p.z.t * FIELD;
        const t = rayAabb(ray.origin, ray.dir, [x - half, 0, z - half], [x + half, top, z + half]);
        if (t !== null && t < bestT) { bestT = t; best = p; }
      }
      if (best) return { id: best.id, quadrant: best.q };
      const hit = rayPlaneY(ray.origin, ray.dir, 0);
      if (hit && Math.abs(hit[0]) <= FIELD * 1.03 && Math.abs(hit[2]) <= FIELD * 1.03) return { quadrant: quadrantAt(hit[0], hit[2]) };
      return null;
    },
    project(target) {
      if ('id' in target) {
        const p = pillars.get(target.id);
        if (!p) return null;
        return e.project([p.x.v * FIELD, heightOf(p) + 0.05, p.z.v * FIELD]);
      }
      const { sx, sz } = SIDE[target.quadrant];
      // The tile's outer edge, toward the reader's side of the quadrant. On the far side
      // the label floats just above that quadrant's tallest pillar instead of covering it.
      let lift = 0;
      if (sz < 0) {
        for (const p of pillars.values()) if (p.q === target.quadrant && !p.dying) lift = Math.max(lift, heightOf(p) * p.life.v);
      }
      return e.project([sx * FIELD * 0.62, lift > 0 ? lift + 0.1 : 0, sz * (FIELD + 0.1)]);
    },
    orbit(dx, dy) { e.orbit(dx, dy); },
    resetOrbit() { e.resetOrbit(); },
    setVisible(value) { e.setVisible(value); },
    rebind(next) { e.rebind({ onLost: next.onLost, onFrame: next.onFrame }); },
    reset() {
      e.reset();
      input = null;
      pillars.clear();
      for (const q of QUADS) { emph[q].v = 1; emph[q].t = 1; }
      clock = 0;
      first = true;
    },
    get lost() { return e.lost; },
    dispose() { e.dispose(); },
  };
}
