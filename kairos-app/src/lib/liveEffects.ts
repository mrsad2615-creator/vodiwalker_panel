import { MotionGlobalConfig } from 'framer-motion';

/**
 * Live effects switch (Request 28).
 *
 * KAIROS runs without live motion: no entrance choreography, no decorative
 * loops, no springs or smooth scrolling, no WebGL fields (their static SVG
 * pictures are shown instead), no animated launch reveal. Anything that used to
 * wait for an animation appears at once. The user asked for this: moving effects
 * made the app feel slow to open and to respond.
 *
 * The effect code stays in the project, so the switch can be turned back on.
 * The test suite turns it on (src/test/setup.ts) to keep exercising those
 * paths; `liveEffects.test.tsx` covers the default, off.
 *
 * CSS animations and transitions are stopped by `styles/instant.css`, which
 * does not depend on this flag.
 */
let enabled = false;

export function liveEffectsEnabled(): boolean {
  return enabled;
}

/** Tests only: switch the live effects on or off. */
export function setLiveEffects(on: boolean): void {
  enabled = on;
  MotionGlobalConfig.skipAnimations = !on;
}

/**
 * Called once at startup (main.tsx), before the first render: framer-motion
 * finishes every animation at once instead of playing it.
 */
export function applyLiveEffectsPolicy(): void {
  MotionGlobalConfig.skipAnimations = !enabled;
}
