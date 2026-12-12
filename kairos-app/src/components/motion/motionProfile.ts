import type { MotionLevel } from '@/lib/theme';

export interface MotionProfile {
  /** Decorative loops and spatial transitions are disabled for system/standard reduction. */
  spatial: boolean;
  /** Short, non-spatial feedback may still run in the standard product profile. */
  feedback: boolean;
  mascot: {
    bob: number;
    tilt: number;
    scale: number;
    cycleSeconds: number;
  };
}

/** One deterministic policy shared by characters and motion-aware UI. */
export function getMotionProfile(level: MotionLevel, prefersReducedMotion: boolean): MotionProfile {
  if (prefersReducedMotion) {
    return { spatial: false, feedback: false, mascot: { bob: 0, tilt: 0, scale: 0, cycleSeconds: 0 } };
  }
  if (level === 'standard') {
    return { spatial: false, feedback: true, mascot: { bob: 0, tilt: 0, scale: 0, cycleSeconds: 0 } };
  }
  if (level === 'ultra') {
    return { spatial: true, feedback: true, mascot: { bob: 4, tilt: 1.4, scale: 0.018, cycleSeconds: 3.4 } };
  }
  return { spatial: true, feedback: true, mascot: { bob: 2.5, tilt: 0.7, scale: 0.01, cycleSeconds: 4.8 } };
}
