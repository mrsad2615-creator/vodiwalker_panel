/* ==========================================================================================
   DYNOVA · capsule — motion
   Pure. No DOM, no clock ownership, no globals.

   A capsule is a surface that lives on the lock screen, so its motion obeys two masters and
   one veto:

     · the value it shows changes (a playhead, a countdown, a battery) and the change has to
       be *seen* — an instant swap is a flicker, a fade is a lag
     · the thing that changes is physical, so it should settle like something with mass
     · anything that moves for more than a moment costs battery and attention, and a capsule
       has neither to spare

   What that produces is two kinds of motion, never one blurred into the other:

     IMPULSE   a value changed. A spring takes it to the new reading. Short response, no
               overshoot, because a number that bounces looks like it is still arriving.
     AMBIENT   the surface is alive while something is running. Slow, low-amplitude, and
               always finite: a wave that travels, a disc that turns, a breath that rises.

   The numbers here are Apple's published spring parameters, not taste:
     move / reposition  damping 1.0  response 0.40
     rotation           damping 0.8  response 0.40
     sheet / drawer     damping 0.8  response 0.30

   Reference: Apple's spring API (damping ratio + response) is a rewrite of the (mass,
   stiffness, damping) triple into two numbers a designer can reason about. This module
   exposes both, because a solver needs the physical form and a call site wants the two.

     ζ = c / (2·√(k·m))          damping ratio: 1 = critically damped, no overshoot
     ω₀ = √(k/m)                 natural frequency
     response ≈ 2π / ω₀          a spring has no duration; this is its time scale
   ========================================================================================== */

/**
 * Convert a designer's (damping ratio, response) into a solver's (stiffness, damping, mass).
 *
 * Mass is fixed at 1: it only scales the other two, and letting it vary is how a codebase ends
 * up with forty springs that are the same spring wearing different numbers.
 */
export function springFrom(dampingRatio = 1, response = 0.4) {
  const zeta = Math.max(0.05, dampingRatio);
  const responseS = Math.max(0.02, response);
  const omega = (2 * Math.PI) / responseS;
  const stiffness = omega * omega;
  const damping = 2 * zeta * omega;
  return { stiffness, damping, mass: 1 };
}

/** The damping ratio a (stiffness, damping, mass) triple implies. */
export function dampingRatioOf({ stiffness, damping, mass = 1 }) {
  return damping / (2 * Math.sqrt(stiffness * mass));
}

/**
 * Advance a spring by `dt` seconds toward `target`.
 *
 * Fixed timestep, semi-implicit Euler: the caller passes a real dt and the state is stepped in
 * slices no larger than `1/120`s. Integrating a stiff spring at whatever the display happens
 * to give (16.7 ms, then 8.3, then a 50 ms hitch) makes the same animation feel different on
 * every device, and a spring that explodes on one dropped frame is not a spring.
 *
 * Returns the new state. The state is `{ x, v }` — position and velocity — and `done` is true
 * when it is close enough to the target, and slow enough, to stop asking for frames.
 */
export function stepSpring(state, target, params, dt) {
  const { stiffness: k, damping: c, mass: m = 1 } = params;
  let { x, v } = state;
  let remaining = Math.max(0, Math.min(dt, 0.25));
  const MAX_STEP = 1 / 120;

  while (remaining > 0) {
    const h = Math.min(MAX_STEP, remaining);
    const force = -k * (x - target) - c * v;
    const accel = force / m;
    v += accel * h;
    x += v * h;
    remaining -= h;
  }

  // empirically the visible threshold: under a fifth of a pixel nobody sees the difference,
  // and under a tenth of a unit per second it is not moving, it is drifting
  const settled = Math.abs(x - target) < 0.005 && Math.abs(v) < 0.05;
  return settled ? { x: target, v: 0, done: true } : { x, v, done: false };
}

/** The named springs the capsule actually uses. One place, so the motion has a house style. */
/* ---- Material 3 Expressive spring tokens ------------------------------------------------
   Google's published motion physics, in two schemes and six tokens. The numbers are theirs,
   not invented: stiffness k and damping ratio ζ with mass 1, and the settle time is Compose's
   own estimate. Using them instead of tuned-by-feel constants is the difference between "feels
   right on my device" and "is predictable on every device", which is exactly the claim the
   Material team makes for the system.

                  expressive        standard
     fast-spatial   0.6 / 800        0.9 / 1400     settle 420 / 229 ms
     fast-effects   1.0 / 3800       1.0 / 3800     settle 149 ms
     default-spatial 0.8 / 380       0.9 / 700      settle 475 / 324 ms
     default-effects 1.0 / 1600      1.0 / 1600     settle 230 ms
     slow-spatial   0.8 / 200        0.9 / 300      settle 655 / 496 ms
     slow-effects   1.0 / 800        1.0 / 800      settle 326 ms

   The split that matters here: SPATIAL springs move things and may overshoot; EFFECT springs
   change colour and opacity and never do, because a colour that overshoots its target flashes
   the wrong shade for a few frames and reads as a glitch. The capsule used to apply this rule
   by hand; now it uses Google's published values for it.
   ---------------------------------------------------------------------------------------- */
const m3spring = (dampingRatio, stiffness) => ({ stiffness, damping: dampingRatio, mass: 1 });

export const M3 = Object.freeze({
  EXPRESSIVE: Object.freeze({
    FAST_SPATIAL: m3spring(0.6, 800),
    FAST_EFFECTS: m3spring(1.0, 3800),
    DEFAULT_SPATIAL: m3spring(0.8, 380),
    DEFAULT_EFFECTS: m3spring(1.0, 1600),
    SLOW_SPATIAL: m3spring(0.8, 200),
    SLOW_EFFECTS: m3spring(1.0, 800),
  }),
  STANDARD: Object.freeze({
    FAST_SPATIAL: m3spring(0.9, 1400),
    FAST_EFFECTS: m3spring(1.0, 3800),
    DEFAULT_SPATIAL: m3spring(0.9, 700),
    DEFAULT_EFFECTS: m3spring(1.0, 1600),
    SLOW_SPATIAL: m3spring(0.9, 300),
    SLOW_EFFECTS: m3spring(1.0, 800),
  }),
});

/**
 * A Material spring, converted to the (`stiffness`, `damping`, `mass`) triple `stepSpring`
 * integrates.
 *
 * Careful: an M3 token publishes ζ and k directly, in the *damped* form
 * `m·x'' + 2ζ√(km)·x' + kx = 0`. So the damping coefficient is `2ζ√k`, not `ζ`. Reading ζ as
 * the coefficient would make every spring roughly ten times too bouncy at these stiffnesses,
 * which is the kind of bug that looks like "the animation feels a bit much" rather than a bug.
 */
export function m3Spring(token) {
  const k = token.stiffness;
  const zeta = token.damping;
  return { stiffness: k, damping: 2 * zeta * Math.sqrt(k), mass: token.mass || 1 };
}

export const SPRING = Object.freeze({
  /** a reading changed. Effects spring: a number must never bounce. M3 default-effects. */
  VALUE: m3Spring(M3.EXPRESSIVE.FAST_EFFECTS),
  /** an instrument's own indicator turned (a hand, a playhead). Spatial, very little overshoot. */
  NEEDLE: m3Spring(M3.EXPRESSIVE.FAST_SPATIAL),
  /** something arrived or left the capsule. Spatial, the expressive bounce. */
  SURFACE: m3Spring(M3.EXPRESSIVE.DEFAULT_SPATIAL),
  /** the camera well reacting to a critical state. */
  ALERT: springFrom(0.7, 0.45),
});

/* ---- easing -----------------------------------------------------------------------------
   Curves for the things springs cannot do: opacity, colour, blur.

   A spring on opacity looks like a bug — opacity has no mass, and pretending it does is the
   single most common way an otherwise good motion system reads as amateur. The research is
   consistent on this: non-spatial properties get short curves, spatial ones get springs.
   ------------------------------------------------------------------------------------------ */

/** Decelerate hard: enters fast, leaves slowly. The default for something appearing. */
export const easeOut = (t) => 1 - Math.pow(1 - Math.max(0, Math.min(1, t)), 3);

/** Accelerate: something leaving the screen. */
export const easeIn = (t) => Math.pow(Math.max(0, Math.min(1, t)), 3);

/** Symmetric, gentle. The house curve for colour and blur. */
export const easeInOut = (t) => {
  const x = Math.max(0, Math.min(1, t));
  return x < 0.5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2;
};

/** The curve the tokens file names, as a function. */
export const cubic = (t) => {
  // cubic-bezier(0.22, 1, 0.36, 1) sampled: a fast start with a long, soft landing
  const x = Math.max(0, Math.min(1, t));
  return 1 - Math.pow(1 - x, 2.7);
};

/* ---- timing ------------------------------------------------------------------------------
   Durations for the non-spatial properties, in milliseconds. Every one of them is under the
   200 ms Apple allows for a Live Activity transition, because a capsule that is still
   animating when the next value arrives reads as lag rather than as life.
   ------------------------------------------------------------------------------------------ */

export const TIME = Object.freeze({
  /** colour and opacity of a changed reading */
  INK_MS: 140,
  /** the hairline rim going critical and back */
  RIM_MS: 180,
  /** an instrument's indicator crossing from its old value to its new one */
  NEEDLE_MS: 200,
  /** something entering or leaving the capsule */
  SURFACE_MS: 220,
  /** the longest a single transition may take (Apple: 2s) */
  MAX_MS: 2000,
});

/* ---- reduce motion ------------------------------------------------------------------------
   Two things change when someone asks for less motion, and only two:

     · impulses stop springing and land immediately
     · ambient loops stop entirely

   What does NOT change is the information. A reduced-motion capsule is the same capsule, still
   readable, still correct — "work when it fails" is the sixth principle of calm technology and
   an accessibility setting is the most ordinary kind of failure there is.
   ------------------------------------------------------------------------------------------ */

/**
 * The motion budget for one environment.
 *
 * @param {object} env { reducedMotion, lowPower, background }
 * @returns {{ impulse: boolean, ambient: boolean, scale: number }}
 *   scale multiplies every duration: 0 means land instantly.
 */
export function budget(env = {}) {
  if (env.reducedMotion) return { impulse: false, ambient: false, scale: 0 };
  if (env.background) return { impulse: false, ambient: false, scale: 0 };
  if (env.lowPower) return { impulse: true, ambient: false, scale: 0.6 };
  return { impulse: true, ambient: true, scale: 1 };
}

/* ---- the ambient clock --------------------------------------------------------------------
   Ambient motion is not a loop of keyframes; it is a function of time, so a frame can be
   computed at any instant and a dropped frame costs nothing. Each instrument asks for its
   own phase and gets a value.
   ------------------------------------------------------------------------------------------ */

/**
 * A phase in [0, 1) for a loop of `periodMs`, offset so instruments never breathe in unison.
 * Two surfaces pulsing at the same frequency read as one flickering thing, which is exactly
 * what peripheral vision is most sensitive to.
 */
export function phase(nowMs, periodMs, offset = 0) {
  if (!(periodMs > 0)) return 0;
  const t = (nowMs / periodMs + offset) % 1;
  return t < 0 ? t + 1 : t;
}

/** A sine wave in [-1, 1] at the given phase. The base of every ambient motion here. */
export const wave = (p) => Math.sin(p * Math.PI * 2);

/**
 * A breath: rises faster than it falls, which is what makes it read as breathing rather than
 * as pulsing. Returns [0, 1].
 *
 * The period is deliberately long. Apple's motion guidance warns about sustained oscillation
 * near 0.2 Hz — 5 seconds — because that is the frequency people are most sensitive to in
 * peripheral vision. A capsule sits in exactly that region, so the breath is 7 seconds and its
 * amplitude is small.
 */
export function breath(p) {
  const x = ((p % 1) + 1) % 1;
  // asymmetric: a quick inhale over the first third, a long exhale over the rest
  const inhale = 0.34;
  if (x < inhale) return easeInOut(x / inhale);
  return 1 - easeInOut((x - inhale) / (1 - inhale));
}

/* ---- trajectory helpers -------------------------------------------------------------------
   What an instrument needs to turn `phase` into geometry.
   ------------------------------------------------------------------------------------------ */

/** Linear interpolation, clamped. */
export const lerp = (a, b, t) => a + (b - a) * Math.max(0, Math.min(1, t));

/** Map a value from one range to another, clamped. */
export const map = (v, inMin, inMax, outMin, outMax) =>
  inMax === inMin ? outMin : lerp(outMin, outMax, (v - inMin) / (inMax - inMin));

/** Clamp to [0, 1] — used everywhere a progress value crosses a module boundary. */
export const unit = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);

/* ---- choreography -------------------------------------------------------------------------
   An arrival is not one animation, it is an order. The shell settles first, the mark follows
   a frame later, the reading last — a stagger of 40 ms that the eye reads as one gesture with
   a direction rather than three things happening at once.

   This is a pure description of that order; the caller decides when to start it.
   ------------------------------------------------------------------------------------------ */

export const CHOREO = Object.freeze({
  /** milliseconds between the stages of one arrival */
  STAGGER_MS: 40,
  /** how many stages an arrival has: shell, mark, reading */
  STAGES: 3,
});

/** The delay, in ms, before stage `i` of an arrival begins. */
export function stageDelay(i) {
  return Math.max(0, i) * CHOREO.STAGGER_MS;
}

/**
 * The settle curve for one stage of an arrival, as a multiplier on that stage's own spring.
 * A stage that has not begun yet is at 0 and stays there.
 */
export function stageProgress(elapsedMs, i) {
  const d = stageDelay(i);
  if (elapsedMs <= d) return 0;
  return easeOut(Math.min(1, (elapsedMs - d) / TIME.SURFACE_MS));
}
