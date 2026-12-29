import type { MotionLevel } from '@/lib/theme';

export interface MotionProfile {
  /** Decorative loops and spatial transitions are disabled for system/standard reduction. */
  spatial: boolean;
  /** Short, non-spatial feedback may still run in the standard product profile. */
  feedback: boolean;
}

/** One deterministic policy shared by motion-aware UI. */
export function getMotionProfile(level: MotionLevel, prefersReducedMotion: boolean): MotionProfile {
  if (prefersReducedMotion) return { spatial: false, feedback: false };
  if (level === 'standard') return { spatial: false, feedback: true };
  return { spatial: true, feedback: true };
}
