import { useCallback, useEffect, useState } from 'react';
import { AnimatePresence } from 'framer-motion';
import { normalizeMotionSection, SectionRouteMotion } from '@/components/motion/SectionMotion';
import { AppProvider, useApp } from '@/context/AppContext';
import { AppShell } from '@/components/layout/AppShell';
import { LaunchScreen } from '@/components/ui/LaunchScreen';
import { ErrorBoundary } from '@/components/ui/ErrorBoundary';
import { IconContext } from '@/components/ui/icons';
import { DashboardPage } from '@/features/dashboard/DashboardPage';
import { TasksPage } from '@/features/tasks/TasksPage';
import { TaskModal } from '@/features/tasks/TaskModal';
import { HabitsPage } from '@/features/habits/HabitsPage';
import { CalendarPage } from '@/features/calendar/CalendarPage';
import { FocusPage } from '@/features/focus/FocusPage';
import { AnalyticsPage } from '@/features/analytics/AnalyticsPage';
import { SettingsPage } from '@/features/settings/SettingsPage';
import { ProjectsPage } from '@/features/projects/ProjectsPage';
import { MotivationPage } from '@/features/motivation/MotivationPage';
import { SampleSetup } from '@/components/settings/SampleSetup';
import { KnowledgePage } from '@/features/knowledge/KnowledgePage';
import { PlannerPage } from '@/features/planner/PlannerPage';

type SplashPhase = 'playing' | 'exiting' | 'done';

/** Single source of truth for the launch choreography (mirrors design-system.css). */
const LAUNCH = {
  /** Minimum on-screen time = the length of the logo motion itself (ms).
   *  It is not padding: the sweep lands at ~960 ms, so exiting earlier would
   *  cut the shot. As soon as data + fonts are in, we hand over immediately. */
  splashHoldMs: 1000,
  /** Cross-fade into the shell (ms) — mirrors .kairos-launch in the CSS. */
  exitFadeMs: 240,
  /** Above this the app shows the recovery screen instead of an endless splash. */
  bootFailsafeMs: 4000,
} as const;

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
  const { ready, activeTab, settings } = useApp();
  const routeTab = normalizeMotionSection(String(activeTab));
  const [phase, setPhase] = useState<SplashPhase>('playing');
  const [bootStalled, setBootStalled] = useState(false);
  const [fontsReady, setFontsReady] = useState(false);
  const [minDwellElapsed, setMinDwellElapsed] = useState(false);

  // Minimum dwell so the launch motion is never cut in half.
  useEffect(() => {
    const timer = window.setTimeout(() => setMinDwellElapsed(true), LAUNCH.splashHoldMs);
    return () => window.clearTimeout(timer);
  }, []);

  // Typography gate: never reveal the shell with fallback glyphs.
  useEffect(() => {
    let alive = true;
    const fonts = typeof document !== 'undefined' ? document.fonts : undefined;
    if (!fonts || typeof fonts.load !== 'function') {
      setFontsReady(true);
      return;
    }
    const weights: Array<Promise<unknown>> = [];
    try {
      weights.push(fonts.load('600 16px "Vazirmatn Variable"'));
      weights.push(fonts.load('600 16px "Space Grotesk Variable"'));
    } catch {
      // Font loading API quirks — the readiness promise below still gates us.
    }
    Promise.allSettled([...weights, fonts.ready])
      .then(() => {
        if (alive) setFontsReady(true);
      })
      .catch(() => {
        if (alive) setFontsReady(true);
      });
    return () => {
      alive = false;
    };
  }, []);

  // Recovery path: if the local database never resolves, offer a reload instead
  // of leaving the user on the splash forever.
  useEffect(() => {
    const timer = window.setTimeout(() => setBootStalled(true), LAUNCH.bootFailsafeMs);
    return () => window.clearTimeout(timer);
  }, []);

  // Hand over to the shell once data + fonts are in and the dwell has passed.
  useEffect(() => {
    if (phase !== 'playing') return;
    if (!ready || !fontsReady || !minDwellElapsed) return;
    setPhase('exiting');
  }, [ready, fontsReady, minDwellElapsed, phase]);

  useEffect(() => {
    if (phase !== 'exiting') return;
    const timer = window.setTimeout(() => setPhase('done'), LAUNCH.exitFadeMs);
    return () => window.clearTimeout(timer);
  }, [phase]);

  const handleSkipIntro = useCallback(() => {
    // Never bypass readiness: the shell is gated on local data and would be blank.
    if (ready) setPhase('done');
  }, [ready]);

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
          <AnimatePresence mode="wait" initial={false}>
            <SectionRouteMotion key={routeTab} section={routeTab}>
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
              {routeTab === 'motivation' && <MotivationPage />}
              {routeTab === 'knowledge' && <KnowledgePage />}
            </SectionRouteMotion>
          </AnimatePresence>

          <TaskModal />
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
      {/* Duotone icons: two-tone, solid shapes — reads as real objects, not wireframes. */}
      <IconContext.Provider value={ICON_CONTEXT}>
        <AppProvider>
          <KairosRouter />
        </AppProvider>
      </IconContext.Provider>
    </ErrorBoundary>
  );
}
