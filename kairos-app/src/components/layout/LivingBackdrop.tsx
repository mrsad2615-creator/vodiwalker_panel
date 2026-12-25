import { useSyncExternalStore } from 'react';
import type { NavTab } from '@/types/domain';

/**
 * The shell's living, multi-layer backdrop (behind every room).
 *
 * Layers, back to front:
 *   1. three aurora fields — the room's signature, the user's accent and the
 *      signature's deep tone — drifting on slow, unrelated loops;
 *   2. a light sweep and a bloom that play once whenever you change rooms
 *      (the sweep used to cross the screen every 13 s forever);
 *   3. a vignette that keeps the reading column calm.
 *
 * The star-dust planes are gone: R13 rejected the "dots" (with the hero dot
 * lattice) and they came back with the R14 restore; they were also the
 * heaviest layers (three 2×-viewport textures scrolling forever).
 *
 * Every layer is its own composited box animated with transform/opacity only.
 * The colours follow the section signature (signature.css). The drift rests
 * after a few seconds without interaction and in the background
 * (lib/ambientRest), holds still at the STANDARD motion level and for the
 * system's reduced motion.
 */

function subscribeVisibility(onChange: () => void) {
  document.addEventListener('visibilitychange', onChange);
  return () => document.removeEventListener('visibilitychange', onChange);
}
const readVisible = () => document.visibilityState !== 'hidden';
const serverVisible = () => true;

export function LivingBackdrop({ section }: { section: NavTab }) {
  const live = useSyncExternalStore(subscribeVisibility, readVisible, serverVisible);
  return (
    <div className="living-backdrop" data-live={live ? 'true' : 'false'} data-backdrop-section={section} data-sig={section} aria-hidden="true">
      <span className="living-backdrop__aurora living-backdrop__aurora--sig" />
      <span className="living-backdrop__aurora living-backdrop__aurora--accent" />
      <span className="living-backdrop__aurora living-backdrop__aurora--deep" />
      <span key={`sweep-${section}`} className="living-backdrop__sweep" />
      <span key={section} className="living-backdrop__bloom" />
      <span className="living-backdrop__vignette" />
    </div>
  );
}
