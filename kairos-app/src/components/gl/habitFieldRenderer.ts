import { rayPlaneY, type Vec3 } from './glMath';
import { anim, sphereMesh, torusMesh, type Anim, type Mesh } from './glKit';
import { createFieldEngine, stepAnim, type FieldEngine, type FieldHooks, type FrameContext } from './fieldEngine';
import { beadAngle, beadAt, orbitRadius } from '@/lib/habitField';

/**
 * The habit field renderer (R23): each habit an orbit around a core of light.
 *
 * - «امروز»: an orbit's lit arc is today's progress and ends in a planet; a
 *   habit marked "not today" shows a small red mark at the start instead.
 * - «۱۴ روز» / «۳۰ روز»: one bead per day around the orbit, today at the top
 *   (time runs clockwise). Done is a solid bead, partial a glass bead filled to
 *   its share, missed a small red bead, unlogged a hollow ring, rest a faint dot.
 * - The core's light is today's share of scheduled habits (or the window's
 *   consistency); the selected orbit lifts and the camera leans toward it.
 * - Orbits open once, arcs draw, beads appear in time order, a changed day
 *   settles into its new look. Nothing loops; frames stop when motion ends.
 */

export type BeadKind = 'done' | 'partial' | 'missed' | 'unlogged' | 'open' | 'rest' | 'none';

export interface OrbitInput {
  id: string;
  color: Vec3;
  /** 0..1 — today's lit arc. */
  arc: number;
  /** Today was marked as not done. */
  missedToday: boolean;
  /** Not scheduled today: the orbit rests. */
  resting: boolean;
  /** Oldest first; empty for «امروز». */
  beads: Array<{ kind: BeadKind; ratio: number }>;
}

export interface HabitFieldPalette {
  core: Vec3;
  danger: Vec3;
  idle: Vec3;
  floor: Vec3;
}

export interface HabitFieldInput {
  mode: 'today' | 'beads';
  orbits: OrbitInput[];
  /** 0..1 — the core's light: today's share, or the window's consistency. */
  coreShare: number;
  selectedId: string | null;
  selectedDay: number | null;
  palette: HabitFieldPalette;
}

export interface HabitFieldPick {
  id?: string;
  day?: number;
  core?: boolean;
}

export type HabitFieldTarget = { id: string; day?: number } | { core: true };

export interface HabitFieldRenderer {
  readonly webgl2: boolean;
  update(input: HabitFieldInput): void;
  setReducedMotion(reduced: boolean): void;
  resize(size?: { width: number; height: number }): void;
  /** Frees the drawing buffer while the canvas is hidden and parked (see glKeeper). */
  trim(): void;
  pick(clientX: number, clientY: number): HabitFieldPick | null;
  project(target: HabitFieldTarget): { x: number; y: number } | null;
  /** On-screen width (CSS px) of the innermost orbit at rest, or null before there is one. */
  coreRoom(): number | null;
  orbit(dxPx: number, dyPx: number): void;
  resetOrbit(): void;
  setVisible(visible: boolean): void;
  /** R26: callbacks of the component that now owns the canvas (see glKeeper spares). */
  rebind(options: HabitFieldOptions): void;
  /** R26: forgets the drawn field, so the next update() opens it as a new renderer would. */
  reset(): void;
  readonly lost: boolean;
  dispose(): void;
}

const CORE_Y = 0.16;
const STEP_Y = 0.035;
const LIFT = 0.16;

interface Bead {
  kind: BeadKind;
  ratio: Anim;
  life: Anim;
  pop: Anim;
  delay: number;
}

interface Orbit {
  id: string;
  index: number;
  color: Vec3;
  arc: Anim;
  life: Anim;
  lift: Anim;
  dim: Anim;
  missedToday: boolean;
  resting: boolean;
  beads: Bead[];
  delay: number;
  dying: boolean;
}

export interface HabitFieldOptions {
  onLost?: () => void;
  onFrame?: () => void;
  /** The motion setting at creation (see FieldEngineOptions.reducedMotion). */
  reducedMotion?: boolean;
}

export function createHabitFieldRenderer(canvas: HTMLCanvasElement, options: HabitFieldOptions = {}): HabitFieldRenderer | null {
  let input: HabitFieldInput | null = null;
  const orbits = new Map<string, Orbit>();
  let count = 0;
  let clock = 0;
  let first = true;
  let mode: 'today' | 'beads' = 'today';
  const arcMix = anim(1);
  const beadMix = anim(0);
  const coreLight = anim(0);
  let bead: Mesh;
  let hollow: Mesh;
  let engine: FieldEngine | null = null;

  const yOf = (o: Orbit) => o.index * STEP_Y + o.lift.v * LIFT;
  const rOf = (o: Orbit) => orbitRadius(o.index, Math.max(count, 1)) * (0.72 + 0.28 * o.life.v);
  const outer = () => orbitRadius(Math.max(count - 1, 0), Math.max(count, 1));
  const point = (o: Orbit, angle: number, r = rOf(o)): Vec3 => [Math.cos(angle) * r, yOf(o), Math.sin(angle) * r];

  const hooks: FieldHooks = {
    init(gl) {
      bead = sphereMesh(gl, 8, 12);
      hollow = torusMesh(gl, 0.2, 28, 6);
    },
    pose() {
      const e = engine!;
      const span = Math.max(1.1, outer() + 0.25);
      const sel = input?.selectedId ? orbits.get(input.selectedId) : undefined;
      const beads = mode === 'beads';
      const base = e.fitDistance(span, 0.35, span * 0.55);
      if (sel && !sel.dying) {
        const day = input?.selectedDay;
        const angle = beads && day !== null && day !== undefined ? beadAngle(day, sel.beads.length) : -Math.PI / 2 + Math.max(0.08, sel.arc.t) * Math.PI * 2;
        const r = orbitRadius(sel.index, Math.max(count, 1));
        return {
          az: 0,
          el: beads ? 1.02 : 0.9,
          dist: base * 0.9,
          target: [Math.cos(angle) * r * 0.28, CORE_Y * 0.5 + LIFT * 0.5, Math.sin(angle) * r * 0.28 + 0.05],
        };
      }
      return { az: 0, el: beads ? 1.0 : 0.86, dist: base, target: [0, CORE_Y * 0.4, 0.08] };
    },
    step(dt, snap) {
      clock += dt;
      let busy = false;
      busy = stepAnim(arcMix, 6, dt, snap) || busy;
      busy = stepAnim(beadMix, 6, dt, snap) || busy;
      busy = stepAnim(coreLight, 5, dt, snap) || busy;
      for (const o of orbits.values()) {
        if (!snap && clock < o.delay) { busy = true; continue; }
        busy = stepAnim(o.life, 6, dt, snap) || busy;
        busy = stepAnim(o.arc, 4.5, dt, snap) || busy;
        busy = stepAnim(o.lift, 7, dt, snap) || busy;
        busy = stepAnim(o.dim, 7, dt, snap) || busy;
        for (const b of o.beads) {
          if (!snap && clock < b.delay) { busy = true; continue; }
          busy = stepAnim(b.life, 9, dt, snap) || busy;
          busy = stepAnim(b.ratio, 8, dt, snap) || busy;
          busy = stepAnim(b.pop, 9, dt, snap) || busy;
        }
        if (o.dying && o.life.v <= 0.001) orbits.delete(o.id);
      }
      return busy;
    },
    draw(f: FrameContext) {
      if (!input) return;
      const pal = input.palette;
      const sel = input.selectedId ? orbits.get(input.selectedId) : undefined;
      const span = outer() + 0.3;

      f.floor(span * 1.25, pal.floor, 0.75, [0, 0], 0);

      const tint = (o: Orbit, k = 1): Vec3 => {
        const d = (0.35 + 0.65 * o.dim.v) * k;
        return [o.color[0] * d, o.color[1] * d, o.color[2] * d];
      };

      // Solid: arcs and planets (today), beads (ranges), the core.
      f.beginLit(false);
      const am = arcMix.v;
      const bm = beadMix.v;
      if (am > 0.01) {
        for (const o of orbits.values()) {
          const progress = Math.min(1, o.arc.v) * o.life.v;
          if (progress <= 0.002) continue;
          const r = rOf(o);
          const isSel = sel?.id === o.id;
          f.lit(f.kit.ringArc, [r, 1, r], [0, yOf(o), 0], tint(o), { emissive: isSel ? 0.55 : 0.22, clip: progress * Math.PI * 2 * am, alpha: am });
          const a = -Math.PI / 2 + progress * am * Math.PI * 2;
          const s = (isSel ? 0.085 : 0.065) * am;
          f.lit(f.kit.sphere, [s, s, s], point(o, a, r), tint(o), { emissive: 0.6, alpha: am });
        }
        for (const o of orbits.values()) {
          if (!o.missedToday || o.life.v <= 0.01) continue;
          const s = 0.05 * am * o.life.v;
          f.lit(f.kit.sphere, [s, s, s], point(o, -Math.PI / 2), pal.danger, { emissive: 0.5, alpha: am });
        }
      }
      if (bm > 0.01) {
        for (const o of orbits.values()) {
          const n = o.beads.length;
          const r = rOf(o);
          const isSelOrbit = sel?.id === o.id;
          o.beads.forEach((b, i) => {
            const life = b.life.v * bm * o.life.v;
            if (life <= 0.01 || b.kind === 'none' || b.kind === 'unlogged' || b.kind === 'open') return;
            const p = point(o, beadAngle(i, n), r);
            const daySel = isSelOrbit && input!.selectedDay === i;
            const grow = (0.75 + 0.25 * b.pop.v) * (daySel ? 1.35 : 1);
            const size = (n > 20 ? 0.042 : 0.052) * life * grow;
            if (b.kind === 'done') f.lit(bead, [size, size, size], p, tint(o), { emissive: daySel ? 0.65 : 0.3 });
            else if (b.kind === 'partial') {
              const inner = size * (0.35 + 0.55 * b.ratio.v);
              f.lit(bead, [inner, inner, inner], p, tint(o), { emissive: daySel ? 0.6 : 0.22 });
            } else if (b.kind === 'missed') {
              const s = size * 0.72;
              f.lit(bead, [s, s, s], p, pal.danger, { emissive: daySel ? 0.6 : 0.3 });
            } else if (b.kind === 'rest') {
              const s = size * 0.38;
              f.lit(bead, [s, s, s], p, pal.idle, { emissive: 0.05 });
            }
          });
        }
      }
      const core = 0.17 + 0.05 * coreLight.v;
      f.lit(f.kit.sphere, [core, core, core], [0, CORE_Y, 0], pal.core, { emissive: 0.35 + 0.5 * coreLight.v });

      // Translucent: tracks, partial-bead glass, hollow rings for unlogged and open days.
      f.beginLit(true);
      for (const o of orbits.values()) {
        const r = rOf(o);
        const isSel = sel?.id === o.id;
        const base = o.resting && mode === 'today' ? 0.12 : 0.26;
        f.lit(f.kit.ringTrack, [r, 1, r], [0, yOf(o), 0], tint(o), { emissive: isSel ? 0.3 : 0.1, alpha: (isSel ? 0.5 : base) * o.life.v });
      }
      if (bm > 0.01) {
        for (const o of orbits.values()) {
          const n = o.beads.length;
          const r = rOf(o);
          const isSelOrbit = sel?.id === o.id;
          o.beads.forEach((b, i) => {
            const life = b.life.v * bm * o.life.v;
            if (life <= 0.01) return;
            const daySel = isSelOrbit && input!.selectedDay === i;
            const grow = (0.75 + 0.25 * b.pop.v) * (daySel ? 1.35 : 1);
            const size = (n > 20 ? 0.042 : 0.052) * life * grow;
            const p = point(o, beadAngle(i, n), r);
            if (b.kind === 'partial') f.lit(bead, [size, size, size], p, tint(o), { emissive: 0.2, alpha: 0.34 });
            else if (b.kind === 'unlogged') f.lit(hollow, [size * 0.95, size * 0.95, size * 0.95], [p[0], p[1] + 0.004, p[2]], pal.idle, { emissive: 0.25, alpha: 0.85 });
            else if (b.kind === 'open') f.lit(hollow, [size * 1.05, size * 1.05, size * 1.05], [p[0], p[1] + 0.004, p[2]], tint(o), { emissive: 0.5, alpha: 0.95 });
          });
        }
      }

      // Light.
      f.beginGlow();
      f.glow([0, CORE_Y, 0], [0.75, 0.75], pal.core, 0.18 + 0.5 * coreLight.v);
      if (am > 0.01) {
        for (const o of orbits.values()) {
          const progress = Math.min(1, o.arc.v) * o.life.v;
          if (progress <= 0.002) continue;
          const a = -Math.PI / 2 + progress * am * Math.PI * 2;
          f.glow(point(o, a), [0.24, 0.24], o.color, (sel?.id === o.id ? 0.75 : 0.35) * am * (0.35 + 0.65 * o.dim.v));
        }
      }
      if (bm > 0.01 && sel && input.selectedDay !== null && sel.beads[input.selectedDay]) {
        const p = point(sel, beadAngle(input.selectedDay, sel.beads.length));
        f.glow(p, [0.2, 0.2], pal.core, 0.7 * bm);
      }
    },
  };

  engine = createFieldEngine(canvas, hooks, { onLost: options.onLost, onFrame: options.onFrame, reducedMotion: options.reducedMotion });
  if (!engine) return null;
  const e = engine;

  return {
    webgl2: e.webgl2,
    update(next) {
      const modeChanged = next.mode !== mode;
      input = next;
      mode = next.mode;
      count = next.orbits.length;
      arcMix.t = next.mode === 'today' ? 1 : 0;
      beadMix.t = next.mode === 'beads' ? 1 : 0;
      if (first) { arcMix.v = arcMix.t; beadMix.v = beadMix.t; }
      coreLight.t = Math.max(0, Math.min(1, next.coreShare));
      const seen = new Set<string>();
      next.orbits.forEach((row, index) => {
        seen.add(row.id);
        let o = orbits.get(row.id);
        if (!o) {
          o = {
            id: row.id, index, color: row.color, arc: anim(0), life: anim(0), lift: anim(0), dim: anim(1),
            missedToday: false, resting: false, beads: [], dying: false,
            delay: first ? clock + index * 0.07 : clock,
          };
          orbits.set(row.id, o);
        }
        o.index = index;
        o.color = row.color;
        o.arc.t = row.arc;
        o.life.t = 1;
        o.dying = false;
        o.missedToday = row.missedToday;
        o.resting = row.resting;
        o.lift.t = next.selectedId === row.id ? 1 : 0;
        o.dim.t = next.selectedId === null || next.selectedId === row.id ? 1 : 0.32;
        const n = row.beads.length;
        if (o.beads.length !== n || modeChanged) {
          // A new window: beads appear in time order, oldest first.
          const prev = o.beads;
          o.beads = row.beads.map((b, i) => {
            const old = prev.length === n ? prev[i] : undefined;
            return {
              kind: b.kind,
              ratio: anim(b.ratio),
              life: old && !modeChanged ? old.life : anim(0),
              pop: anim(1),
              delay: clock + (first ? index * 0.07 : 0) + i * (n > 20 ? 0.012 : 0.022) + index * 0.02,
            };
          });
        } else {
          row.beads.forEach((b, i) => {
            const cur = o!.beads[i];
            if (cur.kind !== b.kind) {
              // A changed day settles into its new look once.
              cur.kind = b.kind;
              cur.pop.v = 0.2;
              cur.pop.t = 1;
            }
            cur.ratio.t = b.ratio;
            cur.life.t = 1;
          });
        }
        for (const b of o.beads) b.life.t = 1;
      });
      for (const o of orbits.values()) {
        if (!seen.has(o.id)) { o.dying = true; o.life.t = 0; }
      }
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
      let best: { o: Orbit; err: number; angle: number } | null = null;
      const spacing = count > 1 ? (orbitRadius(1, count) - orbitRadius(0, count)) : 0.5;
      for (const o of orbits.values()) {
        if (o.dying) continue;
        const hit = rayPlaneY(ray.origin, ray.dir, o.index * STEP_Y + o.lift.t * LIFT);
        if (!hit) continue;
        const r = Math.hypot(hit[0], hit[2]);
        const err = Math.abs(r - orbitRadius(o.index, Math.max(count, 1)));
        if (err <= Math.max(0.09, spacing * 0.55) && (!best || err < best.err)) best = { o, err, angle: Math.atan2(hit[2], hit[0]) };
      }
      if (best) {
        if (mode === 'beads' && best.o.beads.length) {
          const day = beadAt(best.angle, best.o.beads.length);
          return { id: best.o.id, day: day ?? undefined };
        }
        return { id: best.o.id };
      }
      const floor = rayPlaneY(ray.origin, ray.dir, CORE_Y);
      if (floor && Math.hypot(floor[0], floor[2]) < 0.34) return { core: true };
      return null;
    },
    project(target) {
      if ('core' in target) return e.project([0, CORE_Y, 0]);
      const o = orbits.get(target.id);
      if (!o) return null;
      if (mode === 'beads' && target.day !== undefined && o.beads[target.day]) {
        const p = point(o, beadAngle(target.day, o.beads.length));
        return e.project([p[0], p[1] + 0.06, p[2]]);
      }
      const progress = Math.max(0, Math.min(1, o.arc.v));
      const p = point(o, -Math.PI / 2 + progress * Math.PI * 2);
      return e.project([p[0], p[1] + 0.06, p[2]]);
    },
    coreRoom() {
      let inner: Orbit | undefined;
      for (const o of orbits.values()) if (o.index === 0 && !o.dying) inner = o;
      if (!inner) return null;
      const r = orbitRadius(0, Math.max(count, 1));
      const y = yOf(inner);
      const a = e.project([r, y, 0]);
      const b = e.project([-r, y, 0]);
      return a && b ? Math.abs(a.x - b.x) : null;
    },
    orbit(dx, dy) { e.orbit(dx, dy); },
    resetOrbit() { e.resetOrbit(); },
    setVisible(value) { e.setVisible(value); },
    rebind(next) { e.rebind({ onLost: next.onLost, onFrame: next.onFrame }); },
    reset() {
      e.reset();
      input = null;
      orbits.clear();
      count = 0;
      clock = 0;
      first = true;
      mode = 'today';
      arcMix.v = 1; arcMix.t = 1;
      beadMix.v = 0; beadMix.t = 0;
      coreLight.v = 0; coreLight.t = 0;
    },
    get lost() { return e.lost; },
    dispose() { e.dispose(); },
  };
}
