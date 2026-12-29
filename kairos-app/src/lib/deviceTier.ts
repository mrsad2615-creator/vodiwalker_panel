/**
 * Device-aware budgets (R25).
 *
 * Two kinds of signal decide how much the app does ahead of time and how rich
 * its motion is:
 *
 * - Static, read once: navigator.deviceMemory (GB, Chromium and Android
 *   WebView), hardwareConcurrency, and the Save-Data preference. They choose how
 *   many rooms stay alive and whether the predicted next room may be prepared
 *   in the background. A low-memory phone keeps fewer rooms and prepares none.
 *
 * - Runtime: how the device actually keeps up. Every room entrance samples its
 *   own frames (requestAnimationFrame deltas while it runs). When two entrances
 *   in a row miss the frame budget badly, choreography drops to the lean profile
 *   (room-level motion only, no per-block stagger). After four smooth entrances
 *   in a row it returns. The refresh rate is not assumed: the frame budget is the
 *   smallest steady interval seen, so a 90 or 120 Hz screen is judged by its own
 *   budget, not by 60 Hz.
 */
export type DeviceTier = 'high' | 'mid' | 'low';
export type MotionBudget = 'rich' | 'lean';

export interface DeviceSignals {
  memoryGb?: number;
  cores?: number;
  saveData?: boolean;
}

interface NavigatorWithHints extends Navigator {
  deviceMemory?: number;
  connection?: { saveData?: boolean };
}

export function readDeviceSignals(): DeviceSignals {
  if (typeof navigator === 'undefined') return {};
  const nav = navigator as NavigatorWithHints;
  return {
    memoryGb: typeof nav.deviceMemory === 'number' ? nav.deviceMemory : undefined,
    cores: typeof nav.hardwareConcurrency === 'number' && nav.hardwareConcurrency > 0 ? nav.hardwareConcurrency : undefined,
    saveData: nav.connection?.saveData === true,
  };
}

/**
 * Memory decides first: it is what keeping rooms alive costs, and Android
 * WebView always reports it (rounded to a power of two, at most 8). The core
 * count is only a fallback when memory is not reported.
 */
export function classifyDevice(signals: DeviceSignals): DeviceTier {
  const { memoryGb, cores, saveData } = signals;
  if (saveData) return 'low';
  if (memoryGb !== undefined) {
    if (memoryGb <= 2) return 'low';
    return memoryGb >= 8 && (cores === undefined || cores >= 6) ? 'high' : 'mid';
  }
  if (cores !== undefined && cores <= 2) return 'low';
  return 'mid';
}

let cachedTier: DeviceTier | null = null;

export function deviceTier(): DeviceTier {
  if (cachedTier === null) cachedTier = classifyDevice(readDeviceSignals());
  return cachedTier;
}

/**
 * Rooms kept alive behind <Activity> (lib/roomCache). Six was measured in R24
 * (heap 13 MB for the whole app with six rooms); a phone reporting 2 GB or less
 * keeps four — Home, the assistant once opened, and the two most recent rooms.
 */
export function keepAliveFor(tier: DeviceTier): number {
  return tier === 'low' ? 4 : 6;
}

/** Whether the predicted next room may be rendered in advance (hidden, idle priority). */
export function mayPrepareRooms(tier: DeviceTier): boolean {
  return tier !== 'low';
}

/* ------------------------------------------------------------------------ */
/* Runtime frame governor                                                   */
/* ------------------------------------------------------------------------ */

export interface FrameSample {
  /** Frame intervals seen while the animation ran (ms). */
  deltas: number[];
}

export interface FrameVerdict {
  frames: number;
  slow: number;
  worst: number;
  budget: number;
  bad: boolean;
}

/**
 * Judges one sample. The budget is the device's own frame interval: the 25th
 * percentile of the deltas, floored at 6.9 ms (144 Hz) — a sample is never
 * judged against a refresh rate the screen does not have. A frame is slow when
 * it took longer than 1.75 budgets (at least one missed refresh). The sample is
 * bad when at least a quarter of its frames were slow.
 */
export function judgeFrames(sample: FrameSample): FrameVerdict {
  const deltas = sample.deltas.filter((d) => Number.isFinite(d) && d > 0);
  if (deltas.length < 6) return { frames: deltas.length, slow: 0, worst: Math.max(0, ...deltas), budget: 16.7, bad: false };
  const sorted = [...deltas].sort((a, b) => a - b);
  const budget = Math.max(6.9, Math.min(sorted[Math.floor(sorted.length * 0.25)], 34));
  const slow = deltas.filter((d) => d > budget * 1.75).length;
  return { frames: deltas.length, slow, worst: sorted[sorted.length - 1], budget, bad: slow / deltas.length >= 0.25 };
}

export interface MotionGovernor {
  readonly budget: MotionBudget;
  report(verdict: FrameVerdict): MotionBudget;
  reset(): void;
}

export function createMotionGovernor(badToLean = 2, goodToRich = 4): MotionGovernor {
  let budget: MotionBudget = 'rich';
  let badStreak = 0;
  let goodStreak = 0;
  return {
    get budget() {
      return budget;
    },
    report(verdict) {
      if (verdict.frames < 6) return budget;
      if (verdict.bad) {
        badStreak += 1;
        goodStreak = 0;
        if (budget === 'rich' && badStreak >= badToLean) budget = 'lean';
      } else {
        goodStreak += 1;
        badStreak = 0;
        if (budget === 'lean' && goodStreak >= goodToRich) budget = 'rich';
      }
      return budget;
    },
    reset() {
      budget = 'rich';
      badStreak = 0;
      goodStreak = 0;
    },
  };
}

/** The app's one governor; low-tier devices start lean. */
export const motionGovernor = createMotionGovernor();

export function currentMotionBudget(): MotionBudget {
  return deviceTier() === 'low' ? 'lean' : motionGovernor.budget;
}

/**
 * Samples frame intervals for `ms` milliseconds and reports them to the
 * governor. Costs one rAF callback per frame, only while an entrance runs;
 * nothing is sampled while the page is hidden.
 */
export function sampleEntranceFrames(ms: number, governor: MotionGovernor = motionGovernor): () => void {
  if (typeof requestAnimationFrame !== 'function' || typeof document === 'undefined' || document.visibilityState !== 'visible') return () => undefined;
  const deltas: number[] = [];
  let last = 0;
  let start = 0;
  let raf = 0;
  let done = false;
  const step = (now: number) => {
    if (done) return;
    if (start === 0) start = now;
    else deltas.push(now - last);
    last = now;
    if (now - start < ms) {
      raf = requestAnimationFrame(step);
      return;
    }
    done = true;
    if (document.visibilityState === 'visible') governor.report(judgeFrames({ deltas }));
  };
  raf = requestAnimationFrame(step);
  return () => {
    done = true;
    cancelAnimationFrame(raf);
  };
}

/** Tests: pin a tier (or forget it, so signals are read again) and reset the governor. */
export function resetDeviceTierForTests(tier: DeviceTier | null = null): void {
  cachedTier = tier;
  motionGovernor.reset();
}
