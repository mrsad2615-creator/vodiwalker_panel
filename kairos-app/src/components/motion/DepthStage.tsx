import { useState, type PointerEvent, type ReactNode } from 'react';
import { m, useMotionValue, useReducedMotion, useSpring, useTransform } from 'framer-motion';
import { useMotionLevel } from '@/lib/useAppearance';
import { liveEffectsEnabled } from '@/lib/liveEffects';

interface DepthStageProps {
  children: ReactNode;
  className?: string;
  /** Maximum rotation in degrees. Deliberately small for readable interfaces. */
  intensity?: number;
  perspective?: number;
}

/**
 * A light, pointer-driven 3D stage for hero surfaces. Uses spring values rather
 * than React renders per pointer event; touch, standard motion and OS reduction
 * retain the exact same content as a flat, static surface.
 */
export function DepthStage({ children, className = '', intensity = 4, perspective = 1100 }: DepthStageProps) {
  const reduced = useReducedMotion();
  const level = useMotionLevel();
  const interactive = liveEffectsEnabled() && !reduced && level !== 'standard';
  const [active, setActive] = useState(false);
  const pointerX = useMotionValue(0);
  const pointerY = useMotionValue(0);
  const springX = useSpring(pointerX, { stiffness: 180, damping: 22, mass: 0.6 });
  const springY = useSpring(pointerY, { stiffness: 180, damping: 22, mass: 0.6 });
  const rotateX = useTransform(springY, [-1, 1], [intensity, -intensity]);
  const rotateY = useTransform(springX, [-1, 1], [-intensity, intensity]);
  const lightX = useTransform(springX, [-1, 1], ['8%', '92%']);
  const lightY = useTransform(springY, [-1, 1], ['8%', '92%']);

  const handlePointerMove = (event: PointerEvent<HTMLDivElement>) => {
    if (!interactive || (event.pointerType && event.pointerType !== 'mouse')) return;
    const rect = event.currentTarget.getBoundingClientRect();
    if (!rect.width || !rect.height) return;
    pointerX.set(Math.max(-1, Math.min(1, ((event.clientX - rect.left) / rect.width - 0.5) * 2)));
    pointerY.set(Math.max(-1, Math.min(1, ((event.clientY - rect.top) / rect.height - 0.5) * 2)));
    setActive(true);
  };

  const resetPointer = () => {
    pointerX.set(0);
    pointerY.set(0);
    setActive(false);
  };

  return (
    <m.div
      className={`depth-stage ${className}`.trim()}
      data-depth-stage="true"
      data-depth-mode={interactive ? 'interactive' : 'static'}
      data-depth-active={active ? 'true' : 'false'}
      onPointerMove={handlePointerMove}
      onPointerLeave={resetPointer}
      style={interactive ? { rotateX, rotateY, transformPerspective: perspective } : undefined}
    >
      {interactive && <m.span className="depth-stage__glare" aria-hidden="true" style={{ left: lightX, top: lightY }} />}
      <div className="depth-stage__content">{children}</div>
    </m.div>
  );
}
