import { useSyncExternalStore } from 'react';
import type { NavTab } from '@/types/domain';
import { r2, seeded } from '@/components/scenes/sceneMath';

/**
 * The shell's living, multi-layer backdrop (behind every room).
 *
 * Layers, back to front:
 *   1. three aurora fields — the room's signature, the user's accent and the
 *      signature's deep tone — drifting on slow, unrelated loops;
 *   2. three star-dust planes moving at different speeds (parallax depth);
 *   3. a light sweep that crosses the screen now and then;
 *   4. a one-shot bloom whenever you change rooms.
 *
 * Every layer is its own composited box animated with transform/opacity only,
 * so the GPU moves them without repainting. The colours follow the section
 * signature, which morphs between rooms (signature.css). Everything stops when
 * the app is in the background, holds still at the STANDARD motion level (the
 * battery governor's low-power level) and for the system's reduced motion.
 */

interface Star { x: number; y: number; r: number; o: number }

const PLANES = [
  { seed: 4111, count: 30, r: [0.16, 0.3], o: [0.18, 0.42] },
  { seed: 5227, count: 18, r: [0.26, 0.44], o: [0.26, 0.56] },
  { seed: 6343, count: 9, r: [0.42, 0.66], o: [0.4, 0.8] },
] as const;

/** Stars for one plane, drawn twice (0–200 and 200–400) so a −50% loop is seamless. */
function buildPlane(seed: number, count: number, r: readonly [number, number], o: readonly [number, number]): Star[] {
  const next = seeded(seed);
  const stars: Star[] = [];
  for (let index = 0; index < count; index += 1) {
    const star = {
      x: r2(2 + next() * 96),
      y: r2(2 + next() * 196),
      r: r2(r[0] + next() * (r[1] - r[0])),
      o: r2(o[0] + next() * (o[1] - o[0])),
    };
    stars.push(star, { ...star, y: r2(star.y + 200) });
  }
  return stars;
}

const STAR_PLANES = PLANES.map((plane) => buildPlane(plane.seed, plane.count, plane.r, plane.o));

function subscribeVisibility(onChange: () => void) {
  document.addEventListener('visibilitychange', onChange);
  return () => document.removeEventListener('visibilitychange', onChange);
}
const readVisible = () => document.visibilityState !== 'hidden';
const serverVisible = () => true;

export function LivingBackdrop({ section }: { section: NavTab }) {
  const live = useSyncExternalStore(subscribeVisibility, readVisible, serverVisible);
  return (
    <div className="living-backdrop" data-live={live ? 'true' : 'false'} data-backdrop-section={section} aria-hidden="true">
      <span className="living-backdrop__aurora living-backdrop__aurora--sig" />
      <span className="living-backdrop__aurora living-backdrop__aurora--accent" />
      <span className="living-backdrop__aurora living-backdrop__aurora--deep" />
      {STAR_PLANES.map((stars, plane) => (
        <span key={plane} className={`living-backdrop__plane living-backdrop__plane--${plane + 1}`}>
          <svg viewBox="0 0 100 400" preserveAspectRatio="none" focusable="false">
            {stars.map((star, index) => (
              <circle key={index} cx={star.x} cy={star.y} r={star.r} opacity={star.o} />
            ))}
          </svg>
        </span>
      ))}
      <span className="living-backdrop__sweep" />
      <span key={section} className="living-backdrop__bloom" />
      <span className="living-backdrop__vignette" />
    </div>
  );
}
