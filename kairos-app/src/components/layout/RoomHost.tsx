import {
  Activity,
  Component,
  lazy,
  memo,
  Suspense,
  useDeferredValue,
  useEffect,
  useEffectEvent,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type ComponentType,
  type ErrorInfo,
  type LazyExoticComponent,
  type ReactNode,
} from 'react';
import { MotionGlobalConfig, useReducedMotion } from 'framer-motion';
import type { NavTab } from '@/types/domain';
import { MotionAtmosphere, normalizeMotionSection, type MotionSection } from '@/components/motion/SectionMotion';
import { useMotionLevel } from '@/lib/useAppearance';
import { useActiveTab, useAliveRooms, useAppStores } from '@/context/AppContext';
import { useSettings } from '@/lib/queries';
import { isReloadingForStaleBuild } from '@/lib/staleBuild';
import { sweepParkedRenderers } from '@/components/gl/glKeeper';
import { dropRoom, prepareRoom } from '@/lib/roomCache';
import { whenIdle, type IdleHandle } from '@/lib/idle';
import { markShownRoom, restoreRoomScroll, shownRoom } from '@/lib/roomScroll';
import { createWarmupRunner, recordTransition } from '@/lib/roomPrefetch';
import { currentMotionBudget, deviceTier, keepAliveFor, mayPrepareRooms, sampleEntranceFrames } from '@/lib/deviceTier';
import { EASING } from '@/lib/motionTokens';
import { normalizeShortcuts } from '@/lib/navigation';
import { entrancePlan, type EntrancePlan } from './roomEntrances';
import { DESTINATIONS } from './destinations';
import { liveEffectsEnabled } from '@/lib/liveEffects';

/**
 * The room host (R24, navigation engine R25).
 *
 * Every visited room stays mounted behind <Activity>: exactly one is visible,
 * the others are display:none with their effects released (timers, observers,
 * live queries; WebGL renderers parked by glKeeper). Coming back keeps the
 * view, the filters and the scroll position. At most keepAliveFor(deviceTier)
 * rooms are kept (lib/roomCache), least recently used first out, Home never.
 *
 * R25 makes navigation non-blocking:
 * - The tap updates only the shell (dock glider, header chip): that frame is
 *   painted at once. The room itself switches in a deferred render
 *   (useDeferredValue), which React prepares without blocking input and
 *   abandons if another tap arrives first — rapid taps never queue up.
 * - The room restores its own scroll when revealed, and a room shown again
 *   does not replay entrance animations (framer-motion resets its animation
 *   state when a component is hidden; the reveal skips those replays).
 * - Predictive warm-up (lib/roomPrefetch): after a room settles, the likeliest
 *   next rooms' code is loaded at idle time, and on capable devices the single
 *   likeliest room is rendered in advance, hidden. A room whose code is loaded
 *   renders synchronously — no loading frame at all.
 *
 * Each room has its own error boundary: a failure shows a recovery card in that
 * room while the dock, the header and every other room keep working.
 */

type RoomComponent = ComponentType;

const LOADERS: Record<MotionSection, () => Promise<RoomComponent>> = {
  dashboard: () => import('@/features/dashboard/DashboardPage').then((module) => module.DashboardPage),
  planner: () => import('@/features/planner/PlannerPage').then((module) => module.PlannerPage),
  assistant: () => import('@/features/assistant/CommandCenter').then((module) => module.CommandCenter),
  tasks: () => import('@/features/tasks/TasksPage').then((module) => module.TasksPage),
  habits: () => import('@/features/habits/HabitsPage').then((module) => module.HabitsPage),
  projects: () => import('@/features/projects/ProjectsPage').then((module) => module.ProjectsPage),
  calendar: () => import('@/features/calendar/CalendarPage').then((module) => module.CalendarPage),
  focus: () => import('@/features/focus/FocusPage').then((module) => module.FocusPage),
  analytics: () => import('@/features/analytics/AnalyticsPage').then((module) => module.AnalyticsPage),
  settings: () => import('@/features/settings/SettingsPage').then((module) => module.SettingsPage),
  motivation: () => import('@/features/motivation/MotivationPage').then((module) => module.MotivationPage),
  knowledge: () => import('@/features/knowledge/KnowledgePage').then((module) => module.KnowledgePage),
};

const loadedRooms: Partial<Record<MotionSection, RoomComponent>> = {};
const loadingRooms: Partial<Record<MotionSection, Promise<RoomComponent>>> = {};

/** Loads a room's code once; a failed load can be tried again. */
export function loadRoom(room: MotionSection): Promise<RoomComponent> {
  const ready = loadedRooms[room];
  if (ready) return Promise.resolve(ready);
  const inFlight = loadingRooms[room];
  if (inFlight) return inFlight;
  const promise = LOADERS[room]().then(
    (component) => {
      loadedRooms[room] = component;
      delete loadingRooms[room];
      return component;
    },
    (error: unknown) => {
      delete loadingRooms[room];
      throw error;
    }
  );
  loadingRooms[room] = promise;
  return promise;
}

const lazyRooms = new Map<string, LazyExoticComponent<RoomComponent>>();

/**
 * The component to render for a room. Code already loaded (warm-up, an earlier
 * visit) renders directly; otherwise a lazy wrapper suspends until it arrives.
 * React caches a lazy wrapper's failure, so each retry gets a fresh one.
 */
function roomComponent(room: MotionSection, attempt: number): RoomComponent {
  const ready = loadedRooms[room];
  if (ready) return ready;
  const key = `${room}:${attempt}`;
  let wrapper = lazyRooms.get(key);
  if (!wrapper) {
    wrapper = lazy(() => loadRoom(room).then((component) => ({ default: component })));
    lazyRooms.set(key, wrapper);
  }
  return wrapper;
}

// Warm Home during boot: its module fetch overlaps with the database and the fonts.
void loadRoom('dashboard').catch(() => undefined);

export function RouteLoading({ onShown }: { onShown?: () => void } = {}) {
  useLayoutEffect(() => {
    onShown?.();
  }, [onShown]);
  return (
    <div role="status" aria-busy="true" aria-label="در حال آماده‌سازی بخش" className="room-loading">
      <span className="sr-only">در حال آماده‌سازی بخش…</span>
      <div aria-hidden="true" className="room-loading__frame">
        <div className="room-loading__line room-loading__line--short" />
        <div className="room-loading__block room-loading__block--hero" />
        <div className="room-loading__grid">
          <div className="room-loading__block" />
          <div className="room-loading__block" />
        </div>
        <div className="room-loading__block room-loading__block--wide" />
      </div>
    </div>
  );
}

interface BoundaryProps { room: MotionSection; children: ReactNode | ((attempt: number) => ReactNode) }
interface BoundaryState { error: Error | null; attempt: number }

/** A failure stays inside its room: the shell, the dock and the other rooms keep working. */
export class RoomErrorBoundary extends Component<BoundaryProps, BoundaryState> {
  state: BoundaryState = { error: null, attempt: 0 };

  static getDerivedStateFromError(error: Error): Partial<BoundaryState> {
    return { error };
  }

  componentDidCatch(error: Error, info: ErrorInfo): void {
    if (isReloadingForStaleBuild()) return;
    try {
      window.localStorage.setItem('kairos:last-error', JSON.stringify({ room: this.props.room, message: error.message, stack: error.stack, component: info.componentStack }));
    } catch {
      /* storage unavailable */
    }
  }

  private retry = () => this.setState((state) => ({ error: null, attempt: state.attempt + 1 }));

  render(): ReactNode {
    const { error, attempt } = this.state;
    const { children } = this.props;
    if (!error) return <RoomAttempt key={attempt}>{typeof children === 'function' ? children(attempt) : children}</RoomAttempt>;
    if (isReloadingForStaleBuild()) return <div className="min-h-[40dvh]" aria-busy="true" />;
    const label = DESTINATIONS.find((item) => item.id === this.props.room)?.label ?? 'این بخش';
    return (
      <div role="alert" className="room-fault">
        <span className="room-fault__mark" aria-hidden="true" />
        <p className="room-fault__title">{label} باز نشد</p>
        <p className="room-fault__body">داده‌های شما روی دستگاه محفوظ است و بقیهٔ بخش‌ها کار می‌کنند. یک‌بار دیگر امتحان کنید؛ اگر تکرار شد، برنامه را بازخوانی کنید.</p>
        <div className="room-fault__actions">
          <button type="button" onClick={this.retry} className="btn-royal min-h-11 px-5 text-[13px]">دوباره امتحان کن</button>
          <button type="button" onClick={() => window.location.reload()} className="btn-ghost-luxury min-h-11 px-4 text-[13px]">بازخوانی برنامه</button>
        </div>
      </div>
    );
  }
}

/** Keyed by the retry count, so "try again" remounts the room from a clean state. */
function RoomAttempt({ children }: { children: ReactNode }) {
  return <>{children}</>;
}

/** The very first room at launch does not animate: the splash hands over to it. */
let firstReveal = true;

type CssAnimation = Animation & { animationName?: string };

/**
 * A room shown again must look exactly as it was left. Hiding it (display:none)
 * cancelled its CSS animations, and showing it restarts them: infinite loops
 * should restart, but one-shot entrances (cards rising in, rings drawing) would
 * replay on every return — the room would seem to rebuild itself. They are
 * finished at once instead, before the first paint.
 */
function settleReplayedEntrances(node: HTMLElement): void {
  if (typeof node.getAnimations !== 'function') return;
  for (const animation of node.getAnimations({ subtree: true }) as CssAnimation[]) {
    if (typeof animation.animationName !== 'string') continue; // only CSS animations
    if (animation.effect?.getTiming?.().iterations === Infinity) continue;
    try {
      animation.finish();
    } catch {
      /* an animation with an unresolved end cannot be finished; leave it */
    }
  }
}

/**
 * framer-motion resets a component's animation state when it is hidden and
 * plays its `animate` targets again when it is shown — on a revisit every
 * card, bar and badge animated again (209 style writes on Home in 1.5 s,
 * measured). The reveal turns that into an instant settle: the flag is raised
 * in the frame's layout effect, before the children's passive effects start
 * their animations, and lowered by the frame's own passive effect, which React
 * runs after every child's. A backstop timer lowers it should that effect never
 * run (a stuck flag would only make framer animations instant).
 */
let skipDepth = 0;
let skipTimer: ReturnType<typeof setTimeout> | null = null;

function beginReplaySkip(): void {
  skipDepth += 1;
  MotionGlobalConfig.skipAnimations = true;
  if (skipTimer !== null) clearTimeout(skipTimer);
  skipTimer = setTimeout(endAllReplaySkips, 1000);
}

function endReplaySkip(): void {
  skipDepth = Math.max(0, skipDepth - 1);
  if (skipDepth === 0) endAllReplaySkips();
}

function endAllReplaySkips(): void {
  skipDepth = 0;
  // R28: with live effects off, framer animations stay skipped for good.
  MotionGlobalConfig.skipAnimations = !liveEffectsEnabled();
  if (skipTimer !== null) clearTimeout(skipTimer);
  skipTimer = null;
}

/** The room's top-level blocks that are on screen at arrival (at most `max`). */
function arrivalBlocks(frame: HTMLElement, max: number): HTMLElement[] {
  let root = [...frame.children].find((child) => !child.classList.contains('motion-atmosphere') && !child.hasAttribute('data-room-arrival')) as HTMLElement | undefined;
  for (let depth = 0; root && root.children.length === 1 && depth < 3; depth += 1) root = root.children[0] as HTMLElement;
  if (!root) return [];
  const bottom = (typeof window !== 'undefined' ? window.innerHeight : 0) || 800;
  const blocks: HTMLElement[] = [];
  for (const child of root.children) {
    if (blocks.length >= max) break;
    if (!(child instanceof HTMLElement)) continue;
    const rect = child.getBoundingClientRect();
    if (rect.height < 1) continue;
    if (rect.top > bottom) break;
    blocks.push(child);
  }
  return blocks;
}

function playPlan(frame: HTMLElement, plan: EntrancePlan): { animations: Animation[]; length: number } {
  const animations: Animation[] = [];
  let length = 0;
  // R28: no live motion — the room appears at once.
  if (!liveEffectsEnabled()) return { animations, length };
  // An entrance is decoration: a WebView that rejects any part of it (older
  // engines lack additive composition) shows the room without it, never an error.
  try {
    animations.push(frame.animate(plan.frame.keyframes, { duration: plan.frame.duration, easing: plan.frame.easing }));
    length = plan.frame.duration;
    if (plan.blocks) {
      const blocks = arrivalBlocks(frame, plan.blocks.count);
      blocks.forEach((block, index) => {
        const step = plan.blocks!.plan(index);
        const timing: KeyframeAnimationOptions = { duration: step.duration, delay: step.delay, easing: EASING.emphasizedDecelerate, fill: 'backwards' };
        // The travel is composed onto the block's own transform, so a block
        // positioned by a transform never jumps. Explicit keyframes, no style
        // read; top-level blocks are opaque, and `backwards` fill hands the
        // block back to its own styles when the entrance ends.
        if (step.transform) animations.push(block.animate([{ transform: step.transform }, { transform: 'translate3d(0, 0, 0)' }], { ...timing, composite: 'add' }));
        animations.push(block.animate([{ opacity: 0 }, { opacity: 1 }], timing));
        length = Math.max(length, step.delay + step.duration);
      });
    }
  } catch {
    for (const animation of animations) animation.cancel();
    return { animations: [], length: 0 };
  }
  return { animations, length };
}

function travelDirection(from: MotionSection | null, to: MotionSection): number {
  if (!from) return 0;
  const a = DESTINATIONS.findIndex((item) => item.id === from);
  const b = DESTINATIONS.findIndex((item) => item.id === to);
  if (a < 0 || b < 0 || a === b) return 0;
  return b > a ? 1 : -1;
}

function RoomFrame({ room, children }: { room: MotionSection; children: ReactNode }) {
  const ref = useRef<HTMLDivElement>(null);
  const phase = useRef<'new' | 'mounting' | 'mounted'>('new');
  const skipping = useRef(false);
  const systemReduce = useReducedMotion();
  const level = useMotionLevel();
  const quiet = systemReduce === true || level === 'standard';

  // Read through an effect event: a motion-level change must not replay the entrance.
  const playEntrance = useEffectEvent((node: HTMLDivElement, revisit: boolean, from: MotionSection | null) => {
    const plan = entrancePlan(room, { revisit, quiet, budget: currentMotionBudget(), direction: travelDirection(from, room), level });
    const { animations, length } = playPlan(node, plan);
    // First arrivals tell the governor how the device keeps up (deviceTier).
    const stopSampling = !quiet && !revisit ? sampleEntranceFrames(length) : () => undefined;
    return () => {
      stopSampling();
      for (const animation of animations) {
        try {
          animation.finish();
        } catch {
          /* already gone */
        }
      }
    };
  });

  // Runs when the room mounts AND every time <Activity> shows it again (effects
  // are re-created on reveal); its cleanup runs when the room is hidden. The
  // entrance is compositor-only: no React render, no layout.
  useLayoutEffect(() => {
    const node = ref.current;
    if (!node) return undefined;
    // StrictMode (development) re-runs the mount effect at once: nothing new is shown.
    if (phase.current === 'mounting') return undefined;
    const revisit = phase.current === 'mounted';
    const from = shownRoom();
    markShownRoom(room);
    restoreRoomScroll(node.closest<HTMLElement>('.app-scroll'), room);
    if (revisit) {
      settleReplayedEntrances(node);
      beginReplaySkip();
      skipping.current = true;
    } else {
      phase.current = 'mounting';
      queueMicrotask(() => {
        phase.current = 'mounted';
      });
    }
    if (firstReveal) {
      firstReveal = false;
      return undefined;
    }
    // A newer navigation finishes this entrance at once (cleanup on hide).
    return typeof node.animate === 'function' ? playEntrance(node, revisit, from) : undefined;
  }, [room]);

  // After every child's passive effects on this reveal: let framer animate again.
  useEffect(() => {
    if (skipping.current) {
      skipping.current = false;
      endReplaySkip();
    }
  }, [room]);

  return (
    <div
      ref={ref}
      className="room-frame"
      data-motion-section={room}
      data-sig={room}
      data-motion-level={quiet ? 'standard' : level}
      style={{ transformOrigin: '50% 0' }}
    >
      <MotionAtmosphere section={room} />
      {children}
    </div>
  );
}

/** Whether a room had to show its loading frame before its content. */
interface ArrivalFlag {
  mark: () => void;
  take: () => boolean;
}

function createArrivalFlag(): ArrivalFlag {
  let fellBack = false;
  return {
    mark: () => {
      fellBack = true;
    },
    take: () => {
      const was = fellBack;
      fellBack = false;
      return was;
    },
  };
}

/**
 * Loading → content: when a room had to show its loading frame (its code was
 * not warm yet), the real content fades in over it instead of replacing it in
 * one frame. Warm rooms never take this path.
 */
function ContentArrival({ arrival }: { arrival: ArrivalFlag }) {
  const marker = useRef<HTMLSpanElement>(null);
  useLayoutEffect(() => {
    if (!arrival.take() || !liveEffectsEnabled()) return;
    const content = marker.current?.nextElementSibling;
    if (content instanceof HTMLElement && typeof content.animate === 'function') {
      try {
        content.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 180, easing: EASING.standard });
      } catch {
        /* decoration only */
      }
    }
  }, [arrival]);
  return <span ref={marker} hidden data-room-arrival="" />;
}

/**
 * One room's subtree. Memoised on `room`, so a switch re-renders only the host
 * and flips two <Activity> modes: the rooms themselves (visible or hidden) are
 * not rendered again because the active tab changed.
 */
const RoomSlot = memo(function RoomSlot({ room }: { room: MotionSection }) {
  const [arrival] = useState(createArrivalFlag);
  return (
    <RoomFrame room={room}>
      <RoomErrorBoundary room={room}>
        {(attempt: number) => {
          const Room = roomComponent(room, attempt);
          return (
            <Suspense fallback={<RouteLoading onShown={arrival.mark} />}>
              <ContentArrival arrival={arrival} />
              <Room />
            </Suspense>
          );
        }}
      </RoomErrorBoundary>
    </RoomFrame>
  );
});

let warmupEnabled = import.meta.env.MODE !== 'test';

/** Tests opt in explicitly: warm-up schedules timers and idle work. */
export function setRoomWarmupForTests(enabled: boolean): void {
  warmupEnabled = enabled;
}

const FALLBACK_ORDER: readonly NavTab[] = DESTINATIONS.map((item) => item.id);

/** The room rendered in advance and not opened yet (at most one). */
interface PreparedSlot {
  set: (room: NavTab) => void;
  take: () => NavTab | null;
}

function createPreparedSlot(): PreparedSlot {
  let room: NavTab | null = null;
  return {
    set: (next) => {
      room = next;
    },
    take: () => {
      const current = room;
      room = null;
      return current;
    },
  };
}

export function RoomHost() {
  const stores = useAppStores();
  // The tap paints the shell first; the room switch follows in a deferred,
  // interruptible render. The room list is deferred with the active room, so a
  // room opened for the first time mounts visible in that same render (its
  // loading frame shows at once) instead of mounting hidden in the tap's render
  // and waiting for idle-priority work; the room that makes way for it is
  // unmounted in that render too, never inside the tap.
  const alive = useDeferredValue(useAliveRooms());
  const requested = normalizeMotionSection(String(useActiveTab()));
  const active = useDeferredValue(requested);
  const settings = useSettings();
  const shortcuts = settings.navShortcuts;
  const previous = useRef<MotionSection | null>(null);
  const [prepared] = useState(createPreparedSlot);
  const dropHandle = useRef<IdleHandle | null>(null);

  const runner = useMemo(() => createWarmupRunner(
    (room) => loadRoom(normalizeMotionSection(String(room))),
    (room) => {
      const before = stores.nav.get();
      stores.nav.set((state) => prepareRoom(state, room, keepAliveFor(deviceTier())));
      if (stores.nav.get() !== before) prepared.set(room);
    }
  ), [stores, prepared]);

  // Rooms that were evicted took their canvases with them: free parked renderers now.
  useEffect(() => {
    sweepParkedRenderers();
  }, [alive]);

  const warmUp = useEffectEvent((room: MotionSection) => {
    if (!warmupEnabled) return;
    const fallback = [...normalizeShortcuts(shortcuts), ...FALLBACK_ORDER];
    runner.schedule({
      current: room,
      alive: stores.nav.get().alive,
      fallback,
      keepAlive: keepAliveFor(deviceTier()),
      allowPrepare: mayPrepareRooms(deviceTier()) && document.documentElement.dataset.motion !== 'standard',
    });
  });

  // Learn from each completed switch, then warm the likeliest next rooms.
  useEffect(() => {
    if (previous.current && previous.current !== active) recordTransition(previous.current, active);
    previous.current = active;
    // A prepared room the user did not open is let go at idle time.
    const stale = prepared.take();
    if (stale && stale !== active) {
      dropHandle.current?.cancel();
      dropHandle.current = whenIdle(() => {
        dropHandle.current = null;
        stores.nav.set((state) => dropRoom(state, stale));
      }, 2000);
    }
    warmUp(active);
  }, [active, stores, prepared]);

  useEffect(() => () => {
    runner.cancel();
    dropHandle.current?.cancel();
  }, [runner]);

  return (
    <>
      {alive.map((tab: NavTab) => {
        const room = normalizeMotionSection(String(tab));
        return (
          <Activity key={room} mode={room === active ? 'visible' : 'hidden'} name={room}>
            <RoomSlot room={room} />
          </Activity>
        );
      })}
    </>
  );
}

export function resetRoomHostForTests(): void {
  firstReveal = true;
  endAllReplaySkips();
}
