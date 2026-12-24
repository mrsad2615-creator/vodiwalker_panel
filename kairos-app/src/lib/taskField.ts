import type { EisenhowerQuadrant, Task } from '@/types/domain';
import { addDays, diffDays, formatJalaaliShort } from './date';
import { fa } from './persianDigits';
import type { PriorityAssessment } from './priorityModel';

/**
 * The task map's model (R23): where every open task stands on the Eisenhower
 * field, computed only from what the user decided and what really happened.
 *
 * - The quadrant is the user's own. The model never moves a task between
 *   quadrants; only the user does (and only on request, in the card).
 * - Inside its quadrant a task sits nearer the urgent edge the nearer its
 *   deadline, and nearer the important edge the higher the priority the user
 *   gave it. A small, stable spread keeps equal tasks from hiding each other.
 * - Its height is the priority score of the explainable model (priorityModel),
 *   so the tallest pillar is the one the priority field recommends.
 *
 * Field units: x and z run from -1 to 1. x > 0 is the urgent half (the right,
 * where Persian reading starts), z < 0 the important half (the far side), so
 * quadrant 1 sits at the top right and quadrant 4 at the bottom left.
 */

export const QUADRANTS: EisenhowerQuadrant[] = ['q1', 'q2', 'q3', 'q4'];

export const QUADRANT_FIELD: Record<EisenhowerQuadrant, { action: string; note: string; urgent: boolean; important: boolean; index: number }> = {
  q1: { action: 'انجام بده', note: 'مهم و فوری', urgent: true, important: true, index: 1 },
  q2: { action: 'برنامه‌ریزی کن', note: 'مهم و غیرفوری', urgent: false, important: true, index: 2 },
  q3: { action: 'واگذار کن', note: 'غیرمهم و فوری', urgent: true, important: false, index: 3 },
  q4: { action: 'حذف یا محدود کن', note: 'غیرمهم و غیرفوری', urgent: false, important: false, index: 4 },
};

/** At most this many pillars stand on the map (highest scores); the list always holds every task. */
export const MAX_ON_FIELD = 60;

export type DueKind = 'overdue' | 'today' | 'tomorrow' | 'soon' | 'week' | 'later' | 'none';

export interface DueInfo {
  kind: DueKind;
  /** Days until the due date (negative when overdue); null without a date. */
  days: number | null;
  label: string;
}

export interface FieldTask {
  id: string;
  task: Task;
  assessment: PriorityAssessment;
  quadrant: EisenhowerQuadrant;
  /** Field position (-1..1). */
  x: number;
  z: number;
  /** 0-1: the priority score over 100. */
  height: number;
  /** 0-1 placement inputs, kept for explanations and tests. */
  urgency: number;
  importance: number;
  due: DueInfo;
  subtasks: { done: number; total: number } | null;
  inProgress: boolean;
  blocked: boolean;
  /** Open tasks this one waits for. */
  blockers: Task[];
}

export interface QuadrantSummary {
  count: number;
  overdue: number;
  dueToday: number;
  blocked: number;
  inProgress: number;
}

export interface TaskFieldData {
  /** Every open task the room shows, highest score first. */
  tasks: FieldTask[];
  /** The ones standing on the map. */
  drawn: FieldTask[];
  byId: Map<string, FieldTask>;
  quadrants: Record<EisenhowerQuadrant, QuadrantSummary>;
  overdue: number;
  /** Pillar width in field units (smaller when a quadrant is crowded). */
  footprint: number;
}

const faDate = (dateKey: string) => fa(formatJalaaliShort(dateKey));

export function dueInfo(task: Pick<Task, 'dueDate' | 'dueTime'>, todayKey: string): DueInfo {
  if (!task.dueDate) return { kind: 'none', days: null, label: 'بدون موعد' };
  const days = diffDays(todayKey, task.dueDate);
  if (days < 0) return { kind: 'overdue', days, label: `${fa(-days)} روز گذشته از موعد` };
  if (days === 0) return { kind: 'today', days, label: task.dueTime ? `امروز ${fa(task.dueTime)}` : 'امروز' };
  if (days === 1) return { kind: 'tomorrow', days, label: 'فردا' };
  if (days <= 3) return { kind: 'soon', days, label: `${fa(days)} روز دیگر` };
  if (days <= 7) return { kind: 'week', days, label: `${fa(days)} روز دیگر` };
  return { kind: 'later', days, label: faDate(task.dueDate) };
}

/** 0 (no deadline) to 1 (long overdue): how close the user's own deadline is. */
export function urgencyOf(due: DueInfo, overdueToday = false): number {
  const d = due.days ?? 0;
  switch (due.kind) {
    case 'overdue': return 0.9 + 0.1 * (Math.min(-d, 7) / 7);
    case 'today': return overdueToday ? 0.88 : 0.82;
    case 'tomorrow': return 0.7;
    case 'soon': return d === 2 ? 0.58 : 0.52;
    case 'week': return 0.44 - (d - 4) * 0.03;
    case 'later': return Math.max(0.08, 0.27 - (d - 8) * 0.004);
    default: return 0.03;
  }
}

/** 0-1 from the priority the user chose. */
export function importanceOf(task: Pick<Task, 'priority'>): number {
  return task.priority === 'high' ? 0.88 : task.priority === 'medium' ? 0.55 : 0.22;
}

const AXIS_GAP = 0.06;
const EDGE = 0.1;
/** Centre-to-centre spacing of pillars, in pillar widths (foot rings stay apart). */
export const MIN_GAP = 1.6;

/** Where a task would stand before crowding is resolved. */
export function idealPoint(quadrant: EisenhowerQuadrant, urgency: number, importance: number): { x: number; z: number } {
  const { urgent, important } = QUADRANT_FIELD[quadrant];
  const lo = AXIS_GAP + 0.04;
  const hi = 1 - EDGE;
  const span = hi - lo;
  const u = Math.max(0, Math.min(1, urgency));
  const v = Math.max(0, Math.min(1, importance));
  const x = urgent ? lo + u * span : -hi + u * span;
  const z = important ? -(lo + v * span) : hi - v * span;
  return { x, z };
}

function tileBounds(quadrant: EisenhowerQuadrant, half: number) {
  const { urgent, important } = QUADRANT_FIELD[quadrant];
  const inner = AXIS_GAP + half;
  const outer = 1 - half - 0.02;
  return {
    minX: urgent ? inner : -outer,
    maxX: urgent ? outer : -inner,
    minZ: important ? -outer : inner,
    maxZ: important ? -inner : outer,
  };
}

/** Seat offsets on a fine hexagonal grid, nearest first (ties by angle, so always the same order). */
function seatOffsets(step: number, reach: number): Array<[number, number]> {
  const seats: Array<[number, number, number, number]> = [];
  const dz = (step * Math.sqrt(3)) / 2;
  const rows = Math.ceil(reach / dz);
  const cols = Math.ceil(reach / step) + 1;
  for (let j = -rows; j <= rows; j++) {
    const shift = Math.abs(j) % 2 === 1 ? step / 2 : 0;
    for (let i = -cols; i <= cols; i++) {
      const x = i * step + shift;
      const z = j * dz;
      const d = Math.hypot(x, z);
      if (d <= reach) seats.push([x, z, d, Math.atan2(z, x)]);
    }
  }
  seats.sort((a, b) => a[2] - b[2] || a[3] - b[3]);
  return seats.map(([x, z]) => [x, z]);
}

/**
 * Stands the pillars of one quadrant without overlap. Highest score first: a
 * task stands exactly on its own point when that is free. Otherwise it takes
 * the free seat nearest its point on one hexagonal lattice shared by the whole
 * quadrant (anchored at its first pillar), so tied tasks pack into a tight 2D
 * cluster where they belong — never a line along the tile's edge.
 * Deterministic: fixed order, fixed seats.
 */
function place(points: Array<{ id: string; x: number; z: number }>, quadrant: EisenhowerQuadrant, minGap: number) {
  const bounds = tileBounds(quadrant, minGap / 2);
  const eps = 1e-9;
  const inside = (x: number, z: number) => x >= bounds.minX - eps && x <= bounds.maxX + eps && z >= bounds.minZ - eps && z <= bounds.maxZ + eps;
  const placed: Array<{ x: number; z: number }> = [];
  const free = (x: number, z: number) => placed.every((q) => Math.hypot(q.x - x, q.z - z) >= minGap - eps);
  const lattice = seatOffsets(minGap, 2.6);
  const fine = seatOffsets(minGap / 2, 2);
  const rowH = (minGap * Math.sqrt(3)) / 2;
  let anchor: { x: number; z: number } | null = null;
  for (const point of points) {
    const ix = Math.max(bounds.minX, Math.min(bounds.maxX, point.x));
    const iz = Math.max(bounds.minZ, Math.min(bounds.maxZ, point.z));
    let seat: { x: number; z: number } | null = free(ix, iz) ? { x: ix, z: iz } : null;
    if (!seat && anchor) {
      // The lattice node nearest this task's point, then the nearest free node around it.
      const j = Math.round((iz - anchor.z) / rowH);
      const i = Math.round((ix - anchor.x - (Math.abs(j) % 2 === 1 ? minGap / 2 : 0)) / minGap);
      const nx: number = anchor.x + i * minGap + (Math.abs(j) % 2 === 1 ? minGap / 2 : 0);
      const nz: number = anchor.z + j * rowH;
      const r0 = Math.hypot(nx - ix, nz - iz);
      let best = Infinity;
      for (const [ox, oz] of lattice) {
        const reach = Math.hypot(ox, oz);
        if (reach - r0 > best) break;
        // A table offset from a lattice node is always another node of the same lattice.
        const x: number = nx + ox;
        const z: number = nz + oz;
        if (!inside(x, z) || !free(x, z)) continue;
        const d = Math.hypot(x - ix, z - iz);
        if (d < best - eps) { best = d; seat = { x, z }; }
      }
    }
    if (!seat) {
      for (const [ox, oz] of fine) {
        const x = ix + ox;
        const z = iz + oz;
        if (inside(x, z) && free(x, z)) { seat = { x, z }; break; }
      }
    }
    // Only an impossible density (more pillars than seats) falls back to the ideal point.
    const at: { x: number; z: number } = seat ?? { x: ix, z: iz };
    if (!anchor) anchor = at;
    point.x = at.x;
    point.z = at.z;
    placed.push(at);
  }
}

export function emptySummary(): Record<EisenhowerQuadrant, QuadrantSummary> {
  const row = () => ({ count: 0, overdue: 0, dueToday: 0, blocked: 0, inProgress: 0 });
  return { q1: row(), q2: row(), q3: row(), q4: row() };
}

/**
 * Builds the map from the tasks the room shows. `assessments` are the priority
 * model's verdicts over all tasks (dependencies need the whole list), exactly
 * the ones the priority field shows, so the two never disagree.
 */
export function buildTaskField(tasks: Task[], assessments: Map<string, PriorityAssessment>, todayKey: string, now: Date = new Date()): TaskFieldData {
  const quadrants = emptySummary();
  const rows: FieldTask[] = [];
  for (const task of tasks) {
    const assessment = assessments.get(task.id);
    if (!assessment || task.archived || task.status === 'completed') continue;
    const due = dueInfo(task, todayKey);
    const pastTimeToday = due.kind === 'today' && !!task.dueTime && (() => {
      const [h, m] = task.dueTime!.split(':').map(Number);
      return Number.isFinite(h) && Number.isFinite(m) && h * 60 + m < now.getHours() * 60 + now.getMinutes();
    })();
    const subtasks = task.subtasks?.length ? { done: task.subtasks.filter((item) => item.completed).length, total: task.subtasks.length } : null;
    const urgency = urgencyOf(due, pastTimeToday);
    const importance = importanceOf(task);
    // Exactly where urgency and importance put it; `place` below keeps neighbours apart.
    const p = idealPoint(task.quadrant, urgency, importance);
    const row: FieldTask = {
      id: task.id,
      task,
      assessment,
      quadrant: task.quadrant,
      x: p.x,
      z: p.z,
      height: Math.max(0, Math.min(1, assessment.score / 100)),
      urgency,
      importance,
      due,
      subtasks,
      inProgress: task.status === 'in_progress',
      blocked: assessment.blockedBy.length > 0,
      blockers: assessment.blockedBy,
    };
    rows.push(row);
    const summary = quadrants[task.quadrant];
    summary.count += 1;
    if (due.kind === 'overdue') summary.overdue += 1;
    if (due.kind === 'today') summary.dueToday += 1;
    if (row.blocked) summary.blocked += 1;
    if (row.inProgress) summary.inProgress += 1;
  }
  rows.sort((a, b) => b.assessment.score - a.assessment.score || (a.task.dueDate ?? '9999').localeCompare(b.task.dueDate ?? '9999') || a.id.localeCompare(b.id));
  const drawn = rows.slice(0, MAX_ON_FIELD);
  const densest = Math.max(1, ...QUADRANTS.map((q) => drawn.filter((row) => row.quadrant === q).length));
  const usable = (1 - AXIS_GAP - EDGE) ** 2;
  const footprint = Math.max(0.05, Math.min(0.15, Math.sqrt(usable / densest) * 0.5));
  for (const q of QUADRANTS) {
    // `drawn` is already highest score first, so the strongest claim keeps its exact point.
    place(drawn.filter((row) => row.quadrant === q), q, footprint * MIN_GAP);
  }
  return {
    tasks: rows,
    drawn,
    byId: new Map(rows.map((row) => [row.id, row])),
    quadrants,
    overdue: rows.filter((row) => row.due.kind === 'overdue').length,
    footprint,
  };
}

/** "Tomorrow" is offered for work due today, overdue, or not scheduled yet. */
export function canMoveToTomorrow(row: Pick<FieldTask, 'due'>): boolean {
  return row.due.kind === 'overdue' || row.due.kind === 'today' || row.due.kind === 'none';
}

export function tomorrowOf(todayKey: string): string {
  return addDays(todayKey, 1);
}
