import { useEffect, useRef, useState, useSyncExternalStore } from 'react';
import type { NavTab } from '@/types/domain';
import { createAuroraField, type AuroraField } from '@/lib/auroraField';

/**
 * The shell's living backdrop (behind every room).
 *
 * Back to front:
 *   1. the environment's atmosphere and its grain, painted once (static);
 *   2. the aurora field: the room's signature, the user's accent and the
 *      signature's deep tone drifting on slow, unrelated paths, plus the calm
 *      centre that keeps the reading column dark. One quarter-resolution canvas
 *      (lib/auroraField) — it replaced three will-change boxes, a vignette and
 *      two fixed pseudo-elements that the GPU blended on every scroll frame
 *      (R32: 8 layers and ~7.5 viewports of overdraw became 2 layers);
 *   3. a light sweep and a bloom that play once whenever you change rooms and
 *      then leave the tree (a finished, filled animation kept its layer alive).
 *
 * The star-dust planes stay gone: R13 rejected the "dots". The drift freezes
 * while the user scrolls or touches, rests after a while without interaction
 * and in the background (lib/liveMotion), and holds still at the STANDARD motion
 * level and for the system's reduced motion.
 */

function subscribeVisibility(onChange: () => void) {
  document.addEventListener('visibilitychange', onChange);
  return () => document.removeEventListener('visibilitychange', onChange);
}
const readVisible = () => document.visibilityState !== 'hidden';
const serverVisible = () => true;

/** A one-shot flourish: mounts with the room, removes itself when it has played. */
function OneShot({ className }: { className: string }) {
  const [done, setDone] = useState(false);
  if (done) return null;
  return <span className={className} onAnimationEnd={() => setDone(true)} />;
}

export function LivingBackdrop({ section }: { section: NavTab }) {
  const live = useSyncExternalStore(subscribeVisibility, readVisible, serverVisible);
  const hostRef = useRef<HTMLDivElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const fieldRef = useRef<AuroraField | null>(null);

  useEffect(() => {
    const host = hostRef.current;
    const canvas = canvasRef.current;
    if (!host || !canvas) return;
    const field = createAuroraField(canvas, host);
    fieldRef.current = field;
    if (!field) return;
    // The accent and environment live on <html>; follow them without a render.
    let pending = 0;
    const observer = new MutationObserver(() => {
      if (pending) return;
      pending = requestAnimationFrame(() => { pending = 0; field.recolor(); });
    });
    observer.observe(document.documentElement, { attributes: true, attributeFilter: ['style', 'data-bg', 'data-theme'] });
    return () => {
      observer.disconnect();
      if (pending) cancelAnimationFrame(pending);
      field.dispose();
      fieldRef.current = null;
    };
  }, []);

  useEffect(() => { fieldRef.current?.recolor(); }, [section]);

  return (
    <div ref={hostRef} className="living-backdrop" data-live={live ? 'true' : 'false'} data-backdrop-section={section} data-sig={section} aria-hidden="true">
      <span className="living-backdrop__grain" />
      <canvas ref={canvasRef} className="living-backdrop__field" data-fields="3" />
      <OneShot key={`sweep-${section}`} className="living-backdrop__sweep" />
      <OneShot key={section} className="living-backdrop__bloom" />
    </div>
  );
}
