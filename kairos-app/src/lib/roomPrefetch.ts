import type { NavTab } from '@/types/domain';
import { whenIdle, type IdleHandle } from './idle';

/**
 * Predictive room warm-up (R25).
 *
 * Opening a room for the first time costs three things: loading its code
 * chunk, rendering it, and showing it. The first two can happen before the tap.
 * After each room has settled and the main thread is idle, this module:
 *
 * 1. predicts the next rooms from the user's own navigation history (how often
 *    they went from this room to each other room, kept on the device), falling
 *    back to the dock order for a new user;
 * 2. loads the code of the two likeliest rooms that are not mounted yet, one
 *    per idle period;
 * 3. on capable devices (deviceTier), asks the host to render the single
 *    likeliest room in advance behind <Activity mode="hidden"> — React renders
 *    it at idle priority and runs none of its effects until it is shown — but
 *    only when the prediction is earned: the user went from this room to that
 *    one at least twice, and in at least 40% of their exits from this room.
 *
 * It never preloads everything: one room is prepared at a time, only when the
 * page is visible, the device is not on Save-Data or low memory, the battery
 * governor has not reduced motion, and two keep-alive slots are free — one
 * for the prepared room and one for wherever the user actually goes, so a
 * wrong guess never forces an eviction. The host drops a prepared room the user
 * did not open (at idle time). Any navigation cancels pending work, so warm-up
 * never competes with what the user is doing.
 */
export const PREPARE_MIN_COUNT = 2;
export const PREPARE_MIN_SHARE = 0.4;
export const NAV_GRAPH_KEY = 'kairos:nav-graph:v1';
const MAX_EDGES = 64;

type Graph = Record<string, Record<string, number>>;

let graph: Graph | null = null;
let saveTimer: ReturnType<typeof setTimeout> | null = null;

function loadGraph(): Graph {
  if (graph) return graph;
  graph = {};
  try {
    const raw = typeof localStorage !== 'undefined' ? localStorage.getItem(NAV_GRAPH_KEY) : null;
    const parsed = raw ? JSON.parse(raw) : null;
    if (parsed && typeof parsed === 'object') {
      for (const [from, row] of Object.entries(parsed as Graph)) {
        if (!row || typeof row !== 'object') continue;
        graph[from] = {};
        for (const [to, count] of Object.entries(row)) if (typeof count === 'number' && count > 0) graph[from][to] = Math.min(count, 1000);
      }
    }
  } catch {
    graph = {};
  }
  return graph;
}

function scheduleSave(): void {
  if (saveTimer !== null || typeof localStorage === 'undefined') return;
  saveTimer = setTimeout(() => {
    saveTimer = null;
    try {
      localStorage.setItem(NAV_GRAPH_KEY, JSON.stringify(graph ?? {}));
    } catch {
      /* storage full or unavailable: prediction falls back to the dock order */
    }
  }, 2000);
}

export function recordTransition(from: NavTab, to: NavTab): void {
  if (from === to) return;
  const g = loadGraph();
  const row = (g[from] ??= {});
  row[to] = (row[to] ?? 0) + 1;
  // Bounded: keep the strongest edges of a row.
  const edges = Object.entries(row);
  if (edges.length > MAX_EDGES) {
    g[from] = Object.fromEntries(edges.sort((a, b) => b[1] - a[1]).slice(0, MAX_EDGES));
  }
  scheduleSave();
}

/**
 * The likeliest next rooms from `from`, best first, excluding `exclude`.
 * History wins; ties and the unseen rest follow `fallback` (the dock first).
 */
export function predictNext(from: NavTab, fallback: readonly NavTab[], exclude: readonly NavTab[] = [], count = 2): NavTab[] {
  const row = loadGraph()[from] ?? {};
  const rank = (room: NavTab) => {
    const at = fallback.indexOf(room);
    return at < 0 ? fallback.length : at;
  };
  const candidates = new Set<NavTab>([...Object.keys(row) as NavTab[], ...fallback]);
  return [...candidates]
    .filter((room) => room !== from && !exclude.includes(room))
    .sort((a, b) => (row[b] ?? 0) - (row[a] ?? 0) || rank(a) - rank(b))
    .slice(0, count);
}

/** Whether history supports rendering `to` in advance when the user is in `from`. */
export function confidentPrediction(from: NavTab, to: NavTab): boolean {
  const row = loadGraph()[from] ?? {};
  const total = Object.values(row).reduce((sum, count) => sum + count, 0);
  const count = row[to] ?? 0;
  return total > 0 && count >= PREPARE_MIN_COUNT && count / total >= PREPARE_MIN_SHARE;
}

export interface WarmupPlan {
  /** Rooms whose code should be loaded. */
  load: NavTab[];
  /** The room to render in advance, if allowed. */
  prepare: NavTab | null;
}

export interface WarmupContext {
  current: NavTab;
  alive: readonly NavTab[];
  fallback: readonly NavTab[];
  keepAlive: number;
  allowPrepare: boolean;
}

export function planWarmup(context: WarmupContext): WarmupPlan {
  const next = predictNext(context.current, context.fallback, context.alive, 2);
  // Two free slots: the prepared room, and wherever the user actually goes.
  const room = next[0];
  const prepare = context.allowPrepare && room !== undefined && context.alive.length <= context.keepAlive - 2 && confidentPrediction(context.current, room);
  return { load: next, prepare: prepare ? room : null };
}

export interface WarmupRunner {
  /** Called after a room has been shown; restarts the idle sequence. */
  schedule(context: WarmupContext): void;
  cancel(): void;
}

export function createWarmupRunner(load: (room: NavTab) => Promise<unknown>, prepare: (room: NavTab) => void, settleMs = 1200): WarmupRunner {
  let pending: IdleHandle[] = [];
  let timer: ReturnType<typeof setTimeout> | null = null;
  const cancel = () => {
    if (timer !== null) clearTimeout(timer);
    timer = null;
    for (const handle of pending) handle.cancel();
    pending = [];
  };
  return {
    cancel,
    schedule(context) {
      cancel();
      if (typeof document !== 'undefined' && document.visibilityState === 'hidden') return;
      // Let the arrival (and its entrance) finish before doing anything.
      timer = setTimeout(() => {
        timer = null;
        const plan = planWarmup(context);
        const steps: Array<() => void> = plan.load.map((room) => () => { void load(room).catch(() => undefined); });
        if (plan.prepare) {
          const room = plan.prepare;
          steps.push(() => prepare(room));
        }
        // One step per idle period, so warm-up never fills a frame.
        const runNext = () => {
          const step = steps.shift();
          if (!step) return;
          if (typeof document !== 'undefined' && document.visibilityState === 'hidden') return;
          step();
          pending.push(whenIdle(runNext, 3000));
        };
        pending.push(whenIdle(runNext, 3000));
      }, settleMs);
    },
  };
}

export function resetRoomPrefetchForTests(): void {
  graph = null;
  if (saveTimer !== null) clearTimeout(saveTimer);
  saveTimer = null;
}
