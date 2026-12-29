import { lazy, Suspense, useCallback, useEffect, useState } from 'react';
import { MotionProvider } from '@/components/motion/MotionProvider';
import { AppProvider, useAppReady, useTaskModalState } from '@/context/AppContext';
import { useSettings } from '@/lib/queries';
import { AppShell } from '@/components/layout/AppShell';
import { RoomHost } from '@/components/layout/RoomHost';
import { LaunchScreen } from '@/components/ui/LaunchScreen';
import { ErrorBoundary } from '@/components/ui/ErrorBoundary';
import { IconContext } from '@/components/ui/icons';
import { SampleSetup } from '@/components/settings/SampleSetup';

// Rooms are lazy (components/layout/RoomHost); the task sheet too.
const TaskModal = lazy(() => import('@/features/tasks/TaskModal').then((module) => ({ default: module.TaskModal })));

type SplashPhase = 'playing' | 'exiting' | 'done';

/** Single source of truth for the launch choreography (mirrors design-system.css). */
const LAUNCH = {
  /** No minimum on-screen time (R28): the launch hands over as soon as data and
   *  fonts are in, even mid-sweep — opening fast matters more than the full shot. */
  splashHoldMs: 0,
  /** Cross-fade into the shell (ms) — mirrors .kairos-launch in the CSS. The shell
   *  is already mounted and the fading screen ignores touches, so it costs no wait. */
  exitFadeMs: 160,
  /** Font loading may delay reveal, but a slow local font must never trap the user on splash. */
  fontGateFallbackMs: 600,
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
  const ready = useAppReady();
  const settings = useSettings();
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
          <RoomHost />
          <TaskSheetHost />
        </AppShell>
      )}
    </>
  );
}

/** Only this small host follows the task sheet's state, not the whole app. */
function TaskSheetHost() {
  const taskModal = useTaskModalState();
  return <Suspense fallback={null}>{taskModal.open && <TaskModal />}</Suspense>;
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
