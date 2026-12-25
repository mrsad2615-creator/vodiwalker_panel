/**
 * KAIROS motion tokens (R25): one timing vocabulary for every interaction.
 *
 * The rules behind the numbers:
 * - Feedback is immediate. A press answers in the same frame (pressFeedback)
 *   and settles in 90 ms. Nothing waits for an animation: every animation is
 *   decoration on UI that is already interactive, and a newer interaction
 *   always wins (entrances are finished on hide, sheets close from wherever
 *   they are, navigation is interruptible).
 * - Only transform and opacity animate (compositor-only), so motion never costs
 *   layout or paint on the main thread.
 * - Durations follow Material 3's short/medium bands. Arrivals decelerate
 *   (emphasized decelerate); departures accelerate and are shorter than
 *   arrivals.
 * - Springs carry physical gestures (sheets, presses) and are near critically
 *   damped (ζ ≥ 0.85): they settle without visible bounce.
 * - Concurrency is capped: at most STAGGER.maxItems blocks choreograph per
 *   arrival, and the whole stagger fits in STAGGER.maxTotal ms.
 * - Reduced motion (the OS, the «سبک» level or the battery governor) turns
 *   spatial motion into a 140 ms fade; the lean runtime budget (deviceTier)
 *   keeps room-level motion and drops choreography.
 */
export const DURATION = {
  micro: 90,
  quick: 160,
  standard: 240,
  emphasized: 320,
  extended: 420,
} as const;

export const EASING = {
  standard: 'cubic-bezier(0.2, 0, 0, 1)',
  decelerate: 'cubic-bezier(0, 0, 0, 1)',
  accelerate: 'cubic-bezier(0.3, 0, 1, 1)',
  emphasizedDecelerate: 'cubic-bezier(0.05, 0.7, 0.1, 1)',
  emphasizedAccelerate: 'cubic-bezier(0.3, 0, 0.8, 0.15)',
} as const;

export interface Spring {
  stiffness: number;
  damping: number;
  mass: number;
}

export const SPRING = {
  /** Presses and toggles: fast, ζ ≈ 0.86. */
  press: { stiffness: 680, damping: 45, mass: 1 },
  /** Small elements that travel (chips, indicators): ζ ≈ 0.88. */
  snappy: { stiffness: 520, damping: 40, mass: 1 },
  /** Sheets following and leaving a finger: ζ ≈ 0.93. */
  sheet: { stiffness: 420, damping: 38, mass: 1 },
  /** Large surfaces (rooms in the rhythm family): ζ ≈ 0.9. */
  gentle: { stiffness: 240, damping: 28, mass: 1 },
} as const satisfies Record<string, Spring>;

export const STAGGER = {
  maxItems: 6,
  maxTotal: 180,
} as const;

/** The reduced-motion replacement for any spatial arrival. */
export const QUIET_FADE = { duration: 140, easing: 'linear' } as const;

export function dampingRatio(spring: Spring): number {
  return spring.damping / (2 * Math.sqrt(spring.stiffness * spring.mass));
}

/**
 * Position of a unit spring (from 0 to 1, starting at rest) at time t seconds.
 * Closed form for under- and critically damped springs.
 */
export function springPosition(spring: Spring, t: number): number {
  const { stiffness: k, damping: c, mass: m } = spring;
  const w0 = Math.sqrt(k / m);
  const zeta = c / (2 * Math.sqrt(k * m));
  if (zeta < 1) {
    const wd = w0 * Math.sqrt(1 - zeta * zeta);
    return 1 - Math.exp(-zeta * w0 * t) * (Math.cos(wd * t) + ((zeta * w0) / wd) * Math.sin(wd * t));
  }
  return 1 - Math.exp(-w0 * t) * (1 + w0 * t);
}

/** Time (ms) until the spring stays within `epsilon` of its target. */
export function springSettleMs(spring: Spring, epsilon = 0.001): number {
  let settled = 0;
  for (let ms = 0; ms <= 3000; ms += 4) {
    if (Math.abs(1 - springPosition(spring, ms / 1000)) > epsilon) settled = ms + 4;
  }
  return Math.max(DURATION.micro, settled);
}

let linearSupport: boolean | null = null;

function supportsLinearEasing(): boolean {
  if (linearSupport === null) {
    try {
      linearSupport = typeof CSS !== 'undefined' && typeof CSS.supports === 'function' && CSS.supports('animation-timing-function', 'linear(0, 0.5 50%, 1)');
    } catch {
      linearSupport = false;
    }
  }
  return linearSupport;
}

export interface SpringTiming {
  duration: number;
  easing: string;
}

/**
 * A spring as a compositor-friendly timing: CSS linear() sampled from the
 * closed-form motion, so springs run through the Web Animations API (and CSS)
 * without a JavaScript frame loop. Where linear() is unknown (older WebViews)
 * the emphasized deceleration curve stands in.
 */
export function springTiming(spring: Spring, points = 28): SpringTiming {
  const duration = springSettleMs(spring);
  if (!supportsLinearEasing()) return { duration: Math.min(duration, DURATION.extended), easing: EASING.emphasizedDecelerate };
  const stops: string[] = [];
  for (let i = 0; i <= points; i += 1) {
    const progress = i / points;
    const value = i === points ? 1 : springPosition(spring, (progress * duration) / 1000);
    stops.push(`${value.toFixed(4)} ${(progress * 100).toFixed(1)}%`);
  }
  return { duration, easing: `linear(${stops.join(', ')})` };
}

export function resetMotionTokensForTests(): void {
  linearSupport = null;
}
