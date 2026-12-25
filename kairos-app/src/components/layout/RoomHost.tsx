import {
  Activity,
  Component,
  lazy,
  memo,
  Suspense,
  useEffect,
  useEffectEvent,
  useLayoutEffect,
  useRef,
  type ComponentType,
  type ErrorInfo,
  type LazyExoticComponent,
  type ReactNode,
} from 'react';
import { useReducedMotion } from 'framer-motion';
import type { NavTab } from '@/types/domain';
import { MotionAtmosphere, normalizeMotionSection, type MotionSection } from '@/components/motion/SectionMotion';
import { useMotionLevel } from '@/lib/useAppearance';
import { useActiveTab, useAliveRooms } from '@/context/AppContext';
import { isReloadingForStaleBuild } from '@/lib/staleBuild';
import { sweepParkedRenderers } from '@/components/gl/glKeeper';
import { ROOM_ENTRANCES } from './roomEntrances';
import { DESTINATIONS } from './destinations';

/**
 * The room host (R24).
 *
 * Before, the router rendered one room at a time inside
 * <AnimatePresence mode="sync">: every switch unmounted the room you left
 * (losing its view, filters, typed text and scroll), mounted the new one from
 * scratch (all its queries, a new WebGL context for the 3D panels) and, for the
 * length of the exit animation, kept BOTH rooms in the page flow — the new room
 * was laid out below the old one, played its entrance off screen and then
 * jumped to the top.
 *
 * Now every visited room stays mounted behind <Activity>. Exactly one room is
 * visible; the others are display:none with their effects paused (timers,
 * observers and live queries released, WebGL renderers parked by glKeeper), so
 * a hidden room costs memory but no work. Coming back is instant and keeps
 * everything as it was, including the scroll position (restored by the shell).
 * At most ROOM_KEEP_ALIVE rooms are kept (lib/roomCache): the least recently
 * used one is unmounted first, Home never.
 *
 * Each room has its own error boundary, so a failure in one room shows a
 * recovery card in that room while the navigation, the header and every other
 * room keep working.
 */

const ROOMS: Record<MotionSection, LazyExoticComponent<ComponentType>> = {
  dashboard: lazy(() => import('@/features/dashboard/DashboardPage').then((module) => ({ default: module.DashboardPage }))),
  planner: lazy(() => import('@/features/planner/PlannerPage').then((module) => ({ default: module.PlannerPage }))),
  assistant: lazy(() => import('@/features/assistant/CommandCenter').then((module) => ({ default: module.CommandCenter }))),
  tasks: lazy(() => import('@/features/tasks/TasksPage').then((module) => ({ default: module.TasksPage }))),
  habits: lazy(() => import('@/features/habits/HabitsPage').then((module) => ({ default: module.HabitsPage }))),
  projects: lazy(() => import('@/features/projects/ProjectsPage').then((module) => ({ default: module.ProjectsPage }))),
  calendar: lazy(() => import('@/features/calendar/CalendarPage').then((module) => ({ default: module.CalendarPage }))),
  focus: lazy(() => import('@/features/focus/FocusPage').then((module) => ({ default: module.FocusPage }))),
  analytics: lazy(() => import('@/features/analytics/AnalyticsPage').then((module) => ({ default: module.AnalyticsPage }))),
  settings: lazy(() => import('@/features/settings/SettingsPage').then((module) => ({ default: module.SettingsPage }))),
  motivation: lazy(() => import('@/features/motivation/MotivationPage').then((module) => ({ default: module.MotivationPage }))),
  knowledge: lazy(() => import('@/features/knowledge/KnowledgePage').then((module) => ({ default: module.KnowledgePage }))),
};

// Warm Home during boot: its module fetch overlaps with the database and the fonts.
void import('@/features/dashboard/DashboardPage');

export function RouteLoading() {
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

interface BoundaryProps { room: MotionSection; children: ReactNode }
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
    if (!error) return <RoomAttempt key={attempt}>{this.props.children}</RoomAttempt>;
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

function RoomFrame({ room, children }: { room: MotionSection; children: ReactNode }) {
  const ref = useRef<HTMLDivElement>(null);
  const phase = useRef<'new' | 'mounting' | 'mounted'>('new');
  const systemReduce = useReducedMotion();
  const level = useMotionLevel();
  const quiet = systemReduce === true || level === 'standard';

  // Read through an effect event: a motion-level change must not replay the entrance.
  const playEntrance = useEffectEvent((node: HTMLDivElement) => {
    const entrance = ROOM_ENTRANCES[room];
    return quiet
      ? node.animate([{ opacity: 0.4 }, { opacity: 1 }], { duration: 140, easing: 'linear' })
      : node.animate(entrance.keyframes, { duration: level === 'ultra' ? Math.round(entrance.duration * 1.25) : entrance.duration, easing: entrance.easing });
  });

  // Runs when the room mounts AND every time <Activity> shows it again (effects
  // are re-created on reveal). The entrance is compositor-only (opacity and
  // transform through the Web Animations API): no React render, no layout.
  // No cleanup on purpose: if the room is hidden mid-entrance the short
  // animation simply runs out, and the next reveal starts a new one.
  useLayoutEffect(() => {
    const node = ref.current;
    if (!node) return;
    // StrictMode (development) re-runs the mount effect at once: nothing new is shown.
    if (phase.current === 'mounting') return;
    const revisit = phase.current === 'mounted';
    if (revisit) {
      settleReplayedEntrances(node);
    } else {
      phase.current = 'mounting';
      queueMicrotask(() => {
        phase.current = 'mounted';
      });
    }
    if (firstReveal) {
      firstReveal = false;
      return;
    }
    if (typeof node.animate === 'function') playEntrance(node);
  }, [room]);

  return (
    <div
      ref={ref}
      className="room-frame"
      data-motion-section={room}
      data-motion-level={quiet ? 'standard' : level}
      style={{ transformOrigin: '50% 0' }}
    >
      <MotionAtmosphere section={room} />
      {children}
    </div>
  );
}

/**
 * One room's subtree. Memoised on `room`, so a switch re-renders only the host
 * and flips two <Activity> modes: the rooms themselves (visible or hidden) are
 * not rendered again because the active tab changed.
 */
const RoomSlot = memo(function RoomSlot({ room }: { room: MotionSection }) {
  const Room = ROOMS[room];
  return (
    <RoomFrame room={room}>
      <RoomErrorBoundary room={room}>
        <Suspense fallback={<RouteLoading />}>
          <Room />
        </Suspense>
      </RoomErrorBoundary>
    </RoomFrame>
  );
});

export function RoomHost() {
  const alive = useAliveRooms();
  const active = normalizeMotionSection(String(useActiveTab()));

  // Rooms that were evicted took their canvases with them: free parked renderers now.
  useEffect(() => {
    sweepParkedRenderers();
  }, [alive]);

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
