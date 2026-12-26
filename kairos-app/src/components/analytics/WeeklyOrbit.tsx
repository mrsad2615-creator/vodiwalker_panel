import { useState } from 'react';
import { m, useReducedMotion } from 'framer-motion';
import { useMotionLevel } from '@/lib/useAppearance';
import { ambientLoopsEnabled } from '@/lib/ambientRest';

export interface WeeklyOrbitPoint {
  key: string;
  label: string;
  focus: number;
  tasks: number;
  habits: number;
}

interface WeeklyOrbitProps {
  points: WeeklyOrbitPoint[];
  className?: string;
}

/** An abstract, data-scaled orbital map: a decorative second reading of the weekly ledger. */
export function WeeklyOrbit({ points, className = '' }: WeeklyOrbitProps) {
  const reduced = useReducedMotion();
  const motionLevel = useMotionLevel();
  // The 96 s ring rotation is a decorative loop: still unless loops are on (R29, lib/ambientRest).
  const animated = ambientLoopsEnabled() && !reduced && motionLevel !== 'standard';
  const focusMax = Math.max(1, ...points.map((point) => point.focus));
  const safePoints = points.slice(-7);
  const [selectedKey, setSelectedKey] = useState<string | null>(null);
  const selected = safePoints.find((point) => point.key === selectedKey) ?? safePoints.at(-1) ?? null;

  return (
    <section className={`weekly-orbit ${className}`.trim()} aria-label="نمای مداری روند هفتگی">
      <div className="weekly-orbit__frame">
        <div className="weekly-orbit__halo" aria-hidden="true" />
        <m.div
          className="weekly-orbit__rings"
          aria-hidden="true"
          animate={animated ? { rotate: 360 } : undefined}
          transition={animated ? { duration: 96, ease: 'linear', repeat: Infinity } : undefined}
        >
          <span className="weekly-orbit__ring weekly-orbit__ring--outer" />
          <span className="weekly-orbit__ring weekly-orbit__ring--inner" />
          <span className="weekly-orbit__satellite" />
        </m.div>
        <div className="weekly-orbit__core" aria-hidden="true">
          <span className="weekly-orbit__core-kicker">۷ روز</span>
          <span className="weekly-orbit__core-number">{safePoints.length}</span>
          <span className="weekly-orbit__core-label">نقطهٔ داده</span>
        </div>
        <div className="weekly-orbit__nodes" role="group" aria-label="انتخاب روز برای جزئیات">
          {safePoints.map((point, index) => {
            const angle = -90 + (360 / Math.max(1, safePoints.length)) * index;
            const radius = 43 + Math.round((point.focus / focusMax) * 10);
            const strength = Math.max(0.22, point.focus / focusMax);
            const isSelected = selected?.key === point.key;
            return (
              <button
                key={point.key}
                type="button"
                className="weekly-orbit__node"
                data-orbit-node="true"
                data-selected={isSelected ? 'true' : 'false'}
                aria-pressed={isSelected}
                aria-label={`${point.label}: ${point.focus} دقیقه تمرکز، ${point.tasks} وظیفه، ${point.habits} عادت`}
                onClick={() => setSelectedKey(point.key)}
                style={{
                  left: `${50 + Math.cos((angle * Math.PI) / 180) * radius}%`,
                  top: `${50 + Math.sin((angle * Math.PI) / 180) * radius}%`,
                  opacity: strength,
                  '--orbit-delay': `${index * 75}ms`,
                } as React.CSSProperties}
              >
                <span className="weekly-orbit__node-core" />
              </button>
            );
          })}
        </div>
      </div>
      {selected && (
        <div className="weekly-orbit__readout" aria-live="polite" aria-atomic="true">
          <span className="weekly-orbit__readout-day">{selected.label}</span>
          <span><b>{selected.focus}</b> دقیقه تمرکز</span>
          <span><b>{selected.tasks}</b> وظیفه</span>
          <span><b>{selected.habits}</b> عادت</span>
        </div>
      )}
      <div className="weekly-orbit__legend" aria-hidden="true">
        <span><i className="weekly-orbit__key weekly-orbit__key--focus" />تمرکز</span>
        <span><i className="weekly-orbit__key weekly-orbit__key--tasks" />وظیفه</span>
        <span><i className="weekly-orbit__key weekly-orbit__key--habits" />عادت</span>
      </div>
      <p className="sr-only">
        {safePoints.map((point) => `${point.label}: ${point.focus} دقیقه تمرکز، ${point.tasks} وظیفه، ${point.habits} عادت`).join('؛ ')}
      </p>
    </section>
  );
}
