import { lazy, Suspense, useCallback, useEffect, useState } from 'react';
import { AnimatePresence } from 'framer-motion';
import { MotionProvider } from '@/components/motion/MotionProvider';
import { normalizeMotionSection, SectionRouteMotion } from '@/components/motion/SectionMotion';
import { AppProvider, useApp } from '@/context/AppContext';
import { AppShell } from '@/components/layout/AppShell';
import { LaunchScreen } from '@/components/ui/LaunchScreen';
import { ErrorBoundary } from '@/components/ui/ErrorBoundary';
import { IconContext } from '@/components/ui/icons';
import { SampleSetup } from '@/components/settings/SampleSetup';

// Keep the startup graph small; warm the initial destination while the splash is visible,
// so the first useful screen is ready without making every feature a blocking dependency.
const DashboardPage = lazy(() => import('@/features/dashboard/DashboardPage').then((module) => ({ default: module.DashboardPage })));
const PlannerPage = lazy(() => import('@/features/planner/PlannerPage').then((module) => ({ default: module.PlannerPage })));
const TasksPage = lazy(() => import('@/features/tasks/TasksPage').then((module) => ({ default: module.TasksPage })));
const TaskModal = lazy(() => import('@/features/tasks/TaskModal').then((module) => ({ default: module.TaskModal })));
const HabitsPage = lazy(() => import('@/features/habits/HabitsPage').then((module) => ({ default: module.HabitsPage })));
const ProjectsPage = lazy(() => import('@/features/projects/ProjectsPage').then((module) => ({ default: module.ProjectsPage })));
const CalendarPage = lazy(() => import('@/features/calendar/CalendarPage').then((module) => ({ default: module.CalendarPage })));
const FocusPage = lazy(() => import('@/features/focus/FocusPage').then((module) => ({ default: module.FocusPage })));
const AnalyticsPage = lazy(() => import('@/features/analytics/AnalyticsPage').then((module) => ({ default: module.AnalyticsPage })));
const SettingsPage = lazy(() => import('@/features/settings/SettingsPage').then((module) => ({ default: module.SettingsPage })));
const MotivationPage = lazy(() => import('@/features/motivation/MotivationPage').then((module) => ({ default: module.MotivationPage })));
const KnowledgePage = lazy(() => import('@/features/knowledge/KnowledgePage').then((module) => ({ default: module.KnowledgePage })));
const JournalPage = lazy(() => import('@/features/journal/JournalPage').then((module) => ({ default: module.JournalPage })));
const RemindersPage = lazy(() => import('@/features/reminders/RemindersPage').then((module) => ({ default: module.RemindersPage })));
// Warm the dashboard asynchronously during boot; module fetch overlaps with DB/fonts.
void import('@/features/dashboard/DashboardPage');

type SplashPhase = 'playing' | 'exiting' | 'done';

/** Single source of truth for the launch choreography (mirrors design-system.css). */
const LAUNCH = {
  /** Minimum on-screen time = the length of the logo motion itself (ms).
   *  It is not padding: the sweep lands at ~960 ms, so exiting earlier would
   *  cut the shot. As soon as data + fonts are in, we hand over immediately. */
  splashHoldMs: 1000,
  /** Cross-fade into the shell (ms) — mirrors .kairos-launch in the CSS. */
  exitFadeMs: 240,
  /** Font loading may delay reveal, but a slow local font must never trap the user on splash. */
  fontGateFallbackMs: 1800,
  /** Above this the app shows the recovery screen instead of an endless splash. */
  bootFailsafeMs: 4000,
} as const;

function RouteLoading() {
  return (
    <div role="status" aria-busy="true" aria-label="در حال آماده‌سازی بخش" className="space-y-3 py-2">
      <span className="sr-only">در حال آماده‌سازی بخش…</span>
      <div aria-hidden="true" className="space-y-3 motion-safe:animate-pulse">
        <div className="h-3 w-24 rounded-full bg-[var(--surface-2)]" />
        <div className="h-24 rounded-2xl border border-[var(--border)] bg-[var(--surface-1)]" />
        <div className="grid grid-cols-2 gap-3">
          <div className="h-20 rounded-2xl border border-[var(--border)] bg-[var(--surface-1)]" />
          <div className="h-20 rounded-2xl border border-[var(--border)] bg-[var(--surface-1)]" />
        </div>
      </div>
    </div>
  );
}

function BootRecovery() {
  return (
    <div className="flex h-full min-h-[100dvh] flex-col items-center justify-center gap-4 overflow-y-auto bg-[var(--bg)] px-8 py-10 text-center">
      <span className="text-[13px] font-semibold text-[var(--text)]">راه‌اندازی طول کشید</span>
      <p className="text-[12px] leading-6 text-[var(--text-2)]">
        داده‌های محلی در دسترس نیستند. یک‌بار برنامه را بازخوانی کنید.
      </p>
      <button
        type="button"
        onClick={() => window.location.reload()}
        className="btn-royal px-5 py-2.5 text-[12px]"
      >
        بازخوانی برنامه
      </button>
    </div>
  );
}

function KairosRouter() {
  const { ready, activeTab, settings, taskModal } = useApp();
  const routeTab = normalizeMotionSection(String(activeTab));
  const [phase, setPhase] = useState<SplashPhase>('playing');
  const [bootStalled, setBootStalled] = useState(false);
  const [fontsReady, setFontsReady] = useState(false);
  const [minDwellElapsed, setMinDwellElapsed] = useState(false);
  const [skipRequested, setSkipRequested] = useState(false);

  // Minimum dwell so the launch motion is never cut in half.
  useEffect(() => {
    const timer = window.setTimeout(() => setMinDwellElapsed(true), LAUNCH.splashHoldMs);
    return () => window.clearTimeout(timer);
  }, []);

  // Keep font metrics stable when possible, but never let an unresolved FontFaceSet trap the app on splash.
  useEffect(() => {
    let alive = true;
    let settled = false;
    let fallback = 0;
    const finish = () => {
      if (!alive || settled) return;
      settled = true;
      window.clearTimeout(fallback);
      setFontsReady(true);
    };
    fallback = window.setTimeout(finish, LAUNCH.fontGateFallbackMs);
    const fonts = typeof document !== 'undefined' ? document.fonts : undefined;
    if (!fonts || typeof fonts.load !== 'function') {
      Promise.resolve().then(finish);
      return () => {
        alive = false;
        window.clearTimeout(fallback);
      };
    }
    const weights: Array<Promise<unknown>> = [];
    try {
      weights.push(fonts.load('600 16px "Estedad Variable"'));
      weights.push(fonts.load('600 16px "Space Grotesk Variable"'));
    } catch {
      // The bounded fallback below safely reveals the system-font layout.
    }
    Promise.allSettled([...weights, fonts.ready]).then(finish, finish);
    return () => {
      alive = false;
      window.clearTimeout(fallback);
    };
  }, []);

  // Recovery path: if the local database never resolves, offer a reload instead
  // of leaving the user on the splash forever.
  useEffect(() => {
    const timer = window.setTimeout(() => setBootStalled(true), LAUNCH.bootFailsafeMs);
    return () => window.clearTimeout(timer);
  }, []);

  // A tap during boot is queued rather than discarded; never reveal before local data is ready.
  useEffect(() => {
    if (skipRequested && ready) setPhase('done');
  }, [ready, skipRequested]);

  // Hand over to the shell once data + fonts are in and the dwell has passed.
  useEffect(() => {
    if (phase !== 'playing' || !ready || !fontsReady || !minDwellElapsed) return;
    let handedOff = false;
    const handoff = () => {
      if (handedOff) return;
      handedOff = true;
      setPhase('exiting');
    };
    const frame = window.requestAnimationFrame(handoff);
    // Some embedded/webview environments throttle rAF while the document is not visible.
    const fallback = window.setTimeout(handoff, 80);
    return () => {
      window.cancelAnimationFrame(frame);
      window.clearTimeout(fallback);
    };
  }, [ready, fontsReady, minDwellElapsed, phase]);

  useEffect(() => {
    if (phase !== 'exiting') return;
    const timer = window.setTimeout(() => setPhase('done'), LAUNCH.exitFadeMs);
    return () => window.clearTimeout(timer);
  }, [phase]);

  const handleSkipIntro = useCallback(() => {
    // Queue early taps without bypassing readiness: a fast gesture should not be lost.
    setSkipRequested(true);
  }, []);

  const progress = phase !== 'playing' ? 1 : ready ? (fontsReady ? 0.94 : 0.62) : fontsReady ? 0.34 : 0.16;
  // Mount the shell only once we start handing over: while the splash owns the
  // screen the tree stays out of the a11y tree (and never mounts twice).
  const shouldRenderApp = ready && phase !== 'playing';

  if (!ready && bootStalled) return <BootRecovery />;

  return (
    <>
      {phase !== 'done' && (
        <LaunchScreen exiting={phase === 'exiting'} progress={progress} onSkip={handleSkipIntro} />
      )}

      {shouldRenderApp && settings.sampleSetupComplete !== true && <SampleSetup />}
      {shouldRenderApp && settings.sampleSetupComplete === true && (
        <AppShell>
          <AnimatePresence mode="sync" initial={false}>
            <SectionRouteMotion key={routeTab} section={routeTab}>
              <Suspense fallback={<RouteLoading />}>
                {routeTab === 'dashboard' && <DashboardPage />}
                {routeTab === 'planner' && <PlannerPage />}
                {routeTab === 'tasks' && <TasksPage />}
                {routeTab === 'habits' && <HabitsPage />}
                {routeTab === 'projects' && <ProjectsPage />}
                {routeTab === 'calendar' && <CalendarPage />}
                {routeTab === 'focus' && <FocusPage />}
                {routeTab === 'analytics' && <AnalyticsPage />}
                {routeTab === 'settings' && <SettingsPage />}
                {routeTab === 'motivation' && <MotivationPage />}
                {routeTab === 'knowledge' && <KnowledgePage />}
                {routeTab === 'journal' && <JournalPage />}
                {routeTab === 'reminders' && <RemindersPage />}
              </Suspense>
            </SectionRouteMotion>
          </AnimatePresence>

          <Suspense fallback={null}>{taskModal.open && <TaskModal />}</Suspense>
        </AppShell>
      )}
    </>
  );
}

/** Hoisted so icons never re-render from a fresh context object. */
const ICON_CONTEXT = { weight: 'duotone', size: 18, mirrored: false } as const;

export default function App() {
  return (
    <ErrorBoundary>
      <MotionProvider>
        {/* Duotone icons: two-tone, solid shapes — reads as real objects, not wireframes. */}
        <IconContext.Provider value={ICON_CONTEXT}>
          <AppProvider>
            <KairosRouter />
          </AppProvider>
        </IconContext.Provider>
      </MotionProvider>
    </ErrorBoundary>
  );
}
