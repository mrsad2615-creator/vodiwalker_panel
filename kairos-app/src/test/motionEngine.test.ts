import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  classifyDevice,
  createMotionGovernor,
  currentMotionBudget,
  judgeFrames,
  keepAliveFor,
  mayPrepareRooms,
  motionGovernor,
  resetDeviceTierForTests,
} from '@/lib/deviceTier';
import { DURATION, SPRING, STAGGER, dampingRatio, springPosition, springSettleMs, springTiming } from '@/lib/motionTokens';
import { ROOM_MOTION, entrancePlan } from '@/components/layout/roomEntrances';
import { markShownRoom, noteRoomScroll, resetRoomScrollForTests, restoreRoomScroll, savedRoomScroll } from '@/lib/roomScroll';
import { NAV_GRAPH_KEY, confidentPrediction, createWarmupRunner, planWarmup, predictNext, recordTransition, resetRoomPrefetchForTests } from '@/lib/roomPrefetch';
import { dropRoom, initialNavState, navigate, prepareRoom } from '@/lib/roomCache';
import type { MotionSection } from '@/components/motion/SectionMotion';
import type { NavTab } from '@/types/domain';

/**
 * The R25 navigation and motion engine, module by module: device budgets, the
 * motion vocabulary, the per-room identity matrix, per-room scroll memory and
 * predictive warm-up.
 */

describe('device tiers', () => {
  afterEach(() => resetDeviceTierForTests());

  it('lets memory decide, with the core count only as a fallback', () => {
    expect(classifyDevice({ memoryGb: 8, cores: 8 })).toBe('high');
    expect(classifyDevice({ memoryGb: 8, cores: 4 })).toBe('mid');
    expect(classifyDevice({ memoryGb: 4, cores: 8 })).toBe('mid');
    expect(classifyDevice({ memoryGb: 2, cores: 8 })).toBe('low');
    expect(classifyDevice({ memoryGb: 1 })).toBe('low');
    // A two-core machine with plenty of memory is not memory-starved.
    expect(classifyDevice({ memoryGb: 8, cores: 2 })).toBe('mid');
    expect(classifyDevice({ cores: 2 })).toBe('low');
    expect(classifyDevice({})).toBe('mid');
    expect(classifyDevice({ memoryGb: 8, cores: 8, saveData: true })).toBe('low');
  });

  it('keeps fewer rooms and prepares none on a low-memory phone', () => {
    expect(keepAliveFor('high')).toBe(6);
    expect(keepAliveFor('mid')).toBe(6);
    expect(keepAliveFor('low')).toBe(4);
    expect(mayPrepareRooms('mid')).toBe(true);
    expect(mayPrepareRooms('low')).toBe(false);
  });

  it('judges frames against the device’s own refresh, not 60 Hz', () => {
    const at120 = Array.from({ length: 30 }, () => 8.3);
    expect(judgeFrames({ deltas: at120 }).bad).toBe(false);
    expect(judgeFrames({ deltas: at120 }).budget).toBeCloseTo(8.3, 1);
    // A quarter of the frames missing a refresh is a bad entrance.
    const janky = [...Array.from({ length: 21 }, () => 16.7), ...Array.from({ length: 9 }, () => 50)];
    expect(judgeFrames({ deltas: janky }).bad).toBe(true);
    const oneHitch = [...Array.from({ length: 29 }, () => 16.7), 70];
    expect(judgeFrames({ deltas: oneHitch }).bad).toBe(false);
    // Too few frames say nothing.
    expect(judgeFrames({ deltas: [100, 100] }).bad).toBe(false);
  });

  it('drops to lean after two bad entrances in a row and returns after four good ones', () => {
    const governor = createMotionGovernor();
    const bad = judgeFrames({ deltas: Array.from({ length: 12 }, (_, i) => (i % 2 ? 60 : 16.7)) });
    const good = judgeFrames({ deltas: Array.from({ length: 12 }, () => 16.7) });
    expect(governor.report(bad)).toBe('rich');
    expect(governor.report(good)).toBe('rich'); // a streak, not a total
    expect(governor.report(bad)).toBe('rich');
    expect(governor.report(bad)).toBe('lean');
    for (let i = 0; i < 3; i += 1) expect(governor.report(good)).toBe('lean');
    expect(governor.report(good)).toBe('rich');
  });

  it('starts lean on a low tier whatever the governor says', () => {
    resetDeviceTierForTests('low');
    expect(currentMotionBudget()).toBe('lean');
    resetDeviceTierForTests('mid');
    expect(currentMotionBudget()).toBe(motionGovernor.budget);
  });
});

describe('motion tokens', () => {
  it('uses near critically damped springs: no visible bounce', () => {
    for (const spring of Object.values(SPRING)) {
      expect(dampingRatio(spring)).toBeGreaterThanOrEqual(0.85);
      expect(dampingRatio(spring)).toBeLessThan(1);
      // Overshoot below 1% of the travel.
      let peak = 0;
      for (let t = 0; t < 1.5; t += 0.002) peak = Math.max(peak, springPosition(spring, t));
      expect(peak).toBeLessThan(1.01);
    }
  });

  it('settles presses fastest and large surfaces slowest, all within half a second', () => {
    const settle = (name: keyof typeof SPRING) => springSettleMs(SPRING[name], 0.01);
    expect(settle('press')).toBeLessThan(settle('snappy'));
    expect(settle('snappy')).toBeLessThan(settle('sheet'));
    expect(settle('sheet')).toBeLessThan(settle('gentle'));
    expect(settle('gentle')).toBeLessThanOrEqual(500);
  });

  it('turns a spring into a CSS timing, with a curve fallback where linear() is unknown', () => {
    const timing = springTiming(SPRING.gentle);
    expect(timing.duration).toBeGreaterThan(0);
    expect(timing.duration).toBeLessThanOrEqual(1000);
    expect(typeof timing.easing).toBe('string');
  });
});

const ROOMS = Object.keys(ROOM_MOTION) as MotionSection[];
const firstVisit = { revisit: false, quiet: false, budget: 'rich' as const, direction: 1 };

describe('room identity matrix', () => {
  it('gives every room its own personality', () => {
    expect(ROOMS).toHaveLength(12);
    expect(new Set(ROOMS.map((room) => ROOM_MOTION[room].personality)).size).toBe(12);
  });

  it('animates only transform and opacity', () => {
    for (const room of ROOMS) {
      for (const context of [firstVisit, { ...firstVisit, revisit: true }, { ...firstVisit, quiet: true }]) {
        const plan = entrancePlan(room, context);
        for (const frame of plan.frame.keyframes) {
          for (const key of Object.keys(frame)) expect(['opacity', 'transform', 'offset', 'easing', 'composite']).toContain(key);
        }
      }
    }
  });

  it('keeps every first arrival short and its choreography inside the stagger budget', () => {
    for (const room of ROOMS) {
      const plan = entrancePlan(room, firstVisit);
      expect(plan.frame.duration).toBeLessThanOrEqual(DURATION.extended);
      if (!plan.blocks) continue;
      expect(plan.blocks.count).toBeLessThanOrEqual(STAGGER.maxItems);
      for (let i = 0; i < plan.blocks.count; i += 1) {
        const step = plan.blocks.plan(i);
        expect(step.delay).toBeLessThanOrEqual(STAGGER.maxTotal);
        expect(step.delay + step.duration).toBeLessThanOrEqual(STAGGER.maxTotal + DURATION.extended);
      }
    }
  });

  it('moves the heading block with the room only: no travel of its own on top of the arrival', () => {
    let withBlocks = 0;
    for (const room of ROOMS) {
      const plan = entrancePlan(room, firstVisit);
      if (!plan.blocks) continue;
      withBlocks += 1;
      expect(plan.blocks.plan(0).transform).toBeNull();
      // The others keep the room's choreography.
      expect(plan.blocks.plan(1).transform).toEqual(expect.any(String));
      expect(plan.blocks.plan(0).duration).toBe(plan.blocks.plan(1).duration);
    }
    expect(withBlocks).toBeGreaterThanOrEqual(8);
  });

  it('makes a revisit lighter: less travel, less time, no choreography, visible from the first frame', () => {
    for (const room of ROOMS) {
      const first = entrancePlan(room, firstVisit);
      const again = entrancePlan(room, { ...firstVisit, revisit: true });
      expect(again.blocks).toBeNull();
      expect(again.frame.duration).toBeLessThan(first.frame.duration);
      expect(Number(again.frame.keyframes[0].opacity)).toBeGreaterThan(0);
    }
  });

  it('drops choreography on the lean budget and turns travel into a fade for reduced motion', () => {
    for (const room of ROOMS) {
      expect(entrancePlan(room, { ...firstVisit, budget: 'lean' }).blocks).toBeNull();
      const quiet = entrancePlan(room, { ...firstVisit, quiet: true });
      expect(quiet.blocks).toBeNull();
      expect(quiet.frame.duration).toBeLessThanOrEqual(160);
      expect(JSON.stringify(quiet.frame.keyframes)).not.toContain('transform');
    }
  });

  it('arrives from the side you travelled towards (RTL: forward comes from the left)', () => {
    const forward = String(entrancePlan('tasks', { ...firstVisit, direction: 1 }).frame.keyframes[0].transform);
    const back = String(entrancePlan('tasks', { ...firstVisit, direction: -1 }).frame.keyframes[0].transform);
    expect(forward).toContain('translate3d(-');
    expect(back).not.toContain('translate3d(-');
  });
});

describe('room scroll memory', () => {
  beforeEach(() => resetRoomScrollForTests());

  it('records the room on screen and restores each room to its own place, instantly', () => {
    const scroller = document.createElement('div');
    const calls: ScrollToOptions[] = [];
    scroller.scrollTo = ((options: ScrollToOptions) => {
      calls.push(options);
      scroller.scrollTop = Number(options.top);
    }) as typeof scroller.scrollTo;

    markShownRoom('tasks');
    noteRoomScroll(700);
    markShownRoom('dashboard');
    restoreRoomScroll(scroller, 'dashboard');
    expect(scroller.scrollTop).toBe(0);
    noteRoomScroll(120);
    restoreRoomScroll(scroller, 'tasks');
    expect(scroller.scrollTop).toBe(700);
    expect(calls.every((call) => call.behavior === 'instant')).toBe(true);
    expect(savedRoomScroll('dashboard')).toBe(120);
    // Already in place: no scroll at all.
    calls.length = 0;
    restoreRoomScroll(scroller, 'tasks');
    expect(calls).toHaveLength(0);
  });
});

describe('predictive warm-up', () => {
  const DOCK: NavTab[] = ['dashboard', 'tasks', 'habits', 'assistant', 'projects', 'calendar', 'focus', 'analytics', 'settings', 'motivation', 'knowledge', 'planner'];

  beforeEach(() => {
    window.localStorage.clear();
    resetRoomPrefetchForTests();
  });

  it('learns the user’s own paths and falls back to the dock order', () => {
    expect(predictNext('dashboard', DOCK)).toEqual(['tasks', 'habits']);
    for (let i = 0; i < 3; i += 1) recordTransition('dashboard', 'focus');
    recordTransition('dashboard', 'calendar');
    expect(predictNext('dashboard', DOCK)).toEqual(['focus', 'calendar']);
    // Rooms already mounted are never predicted.
    expect(predictNext('dashboard', DOCK, ['focus'])).toEqual(['calendar', 'tasks']);
  });

  it('keeps the learnt graph on the device, bounded', async () => {
    vi.useFakeTimers();
    try {
      recordTransition('tasks', 'habits');
      vi.advanceTimersByTime(2500);
      const stored = JSON.parse(window.localStorage.getItem(NAV_GRAPH_KEY) ?? '{}');
      expect(stored.tasks.habits).toBe(1);
    } finally {
      vi.useRealTimers();
    }
    resetRoomPrefetchForTests();
    window.localStorage.setItem(NAV_GRAPH_KEY, JSON.stringify({ tasks: { calendar: 5, bogus: 'x' } }));
    expect(predictNext('tasks', DOCK)[0]).toBe('calendar');
  });

  it('renders a room in advance only when the user’s history earns it', () => {
    const context = { current: 'dashboard' as NavTab, alive: ['dashboard'] as NavTab[], fallback: DOCK, keepAlive: 6, allowPrepare: true };
    // No history: code is warmed for the dock order, nothing is rendered.
    expect(planWarmup(context)).toEqual({ load: ['tasks', 'habits'], prepare: null });
    recordTransition('dashboard', 'tasks');
    expect(confidentPrediction('dashboard', 'tasks')).toBe(false); // once is not a habit
    recordTransition('dashboard', 'tasks');
    expect(planWarmup(context)).toEqual({ load: ['tasks', 'habits'], prepare: 'tasks' });
    // Exactly 40% of the exits from this room still counts (2 of 5)…
    for (const room of ['focus', 'calendar', 'projects'] as NavTab[]) recordTransition('dashboard', room);
    expect(confidentPrediction('dashboard', 'tasks')).toBe(true);
    // …below it does not (2 of 6).
    recordTransition('dashboard', 'habits');
    expect(confidentPrediction('dashboard', 'tasks')).toBe(false);
    expect(planWarmup(context).prepare).toBeNull();
  });

  it('prepares only with two free slots and permission, and loads at most two', () => {
    recordTransition('dashboard', 'tasks');
    recordTransition('dashboard', 'tasks');
    const context = { current: 'dashboard' as NavTab, alive: ['dashboard'] as NavTab[], fallback: DOCK, keepAlive: 6, allowPrepare: true };
    expect(planWarmup(context).prepare).toBe('tasks');
    expect(planWarmup({ ...context, allowPrepare: false }).prepare).toBeNull();
    const oneFree = ['dashboard', 'habits', 'assistant', 'projects', 'calendar'] as NavTab[];
    expect(planWarmup({ ...context, alive: oneFree }).prepare).toBeNull();
    expect(planWarmup({ ...context, alive: oneFree.slice(0, 4) }).prepare).toBe('tasks');
    const full = [...oneFree, 'focus'] as NavTab[];
    expect(planWarmup({ ...context, alive: full }).prepare).toBeNull();
    expect(planWarmup({ ...context, alive: full }).load).toHaveLength(2);
  });

  it('runs one step per idle period after the room settles, and a navigation cancels it', () => {
    vi.useFakeTimers();
    const idle: Array<() => void> = [];
    const w = window as unknown as Record<string, unknown>;
    w.requestIdleCallback = (task: () => void) => idle.push(task);
    w.cancelIdleCallback = () => undefined;
    try {
      recordTransition('dashboard', 'tasks');
      recordTransition('dashboard', 'tasks');
      const loaded: NavTab[] = [];
      const prepared: NavTab[] = [];
      const runner = createWarmupRunner(async (room) => { loaded.push(room); }, (room) => prepared.push(room), 1000);
      const context = { current: 'dashboard' as NavTab, alive: ['dashboard'] as NavTab[], fallback: DOCK, keepAlive: 6, allowPrepare: true };
      runner.schedule(context);
      vi.advanceTimersByTime(999);
      expect(idle).toHaveLength(0);
      vi.advanceTimersByTime(1);
      idle.shift()!();
      expect(loaded).toEqual(['tasks']);
      idle.shift()!();
      expect(loaded).toEqual(['tasks', 'habits']);
      idle.shift()!();
      expect(prepared).toEqual(['tasks']);

      // A navigation before the room settles: nothing runs.
      loaded.length = 0;
      runner.schedule(context);
      runner.cancel();
      vi.advanceTimersByTime(5000);
      expect(idle).toHaveLength(1); // only the tail of the finished sequence
      idle.length = 0;
      expect(loaded).toEqual([]);
    } finally {
      Reflect.deleteProperty(w, 'requestIdleCallback');
      Reflect.deleteProperty(w, 'cancelIdleCallback');
      vi.useRealTimers();
    }
  });
});

describe('prepared rooms in the cache', () => {
  it('fill only a free slot, never evict a visited room, and leave first', () => {
    let state = initialNavState();
    state = navigate(state, 'tasks', 4);
    state = prepareRoom(state, 'habits', 4);
    expect(state.tab).toBe('tasks');
    expect(state.alive).toEqual(['dashboard', 'tasks', 'habits']);
    expect(state.recency[0]).toBe('habits');
    state = navigate(state, 'calendar', 4);
    // Full: preparing changes nothing.
    expect(prepareRoom(state, 'focus', 4)).toBe(state);
    // The next visit evicts the prepared room the user never opened, not a visited one.
    state = navigate(state, 'projects', 4);
    expect(state.alive).toEqual(['dashboard', 'tasks', 'calendar', 'projects']);
  });

  it('becomes a normal visited room once opened', () => {
    let state = prepareRoom(initialNavState(), 'tasks');
    state = navigate(state, 'tasks');
    expect(state.recency[state.recency.length - 1]).toBe('tasks');
    expect(state.alive).toEqual(['dashboard', 'tasks']);
  });

  it('can be let go when the user went elsewhere, never the room on screen or Home', () => {
    let state = prepareRoom(initialNavState(), 'tasks');
    state = navigate(state, 'calendar');
    state = dropRoom(state, 'tasks');
    expect(state.alive).toEqual(['dashboard', 'calendar']);
    expect(state.recency).not.toContain('tasks');
    expect(dropRoom(state, 'calendar')).toBe(state);
    expect(dropRoom(state, 'dashboard')).toBe(state);
  });
});
