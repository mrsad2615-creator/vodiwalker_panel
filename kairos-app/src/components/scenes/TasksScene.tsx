import { useId, type CSSProperties } from 'react';
import { RoomScene } from './RoomScene';
import { clamp01, dustField, r2, svgSafeId } from './sceneMath';

const PRISM = { x: 96, y: 86 } as const;
const DUST = dustField(3307, 12, { x0: 6, y0: 8, x1: 194, y1: 164 });
const LANES = [
  { key: 'high', y: 40 },
  { key: 'medium', y: 86 },
  { key: 'low', y: 132 },
] as const;

interface TasksSceneProps {
  /** Open tasks by priority. */
  high: number;
  medium: number;
  low: number;
  /** Share of all tasks completed, 0–1. */
  rate: number;
}

/** Beam width for a lane: grows with the count, but logarithmically so one busy lane cannot swallow the board. */
const beam = (count: number) => (count <= 0 ? 0.6 : r2(Math.min(9, 1.6 + Math.log2(count + 1) * 2.1)));

/**
 * Work as light through a prism. Three beams enter from the open queue — high,
 * medium and low priority, each as wide as its real count — and pulses of
 * light travel along them into the prism. What leaves on the other side is a
 * single beam as bright and wide as the share of work already done.
 */
export function TasksScene({ high, medium, low, rate }: TasksSceneProps) {
  const uid = svgSafeId(useId());
  const counts = { high, medium, low };
  const done = clamp01(rate);
  const outWidth = r2(1 + done * 9);
  return (
    <RoomScene room="tasks" mood={high + medium + low === 0 ? 'clear' : 'flowing'}>
      <defs>
        <linearGradient id={`${uid}-out`} x1="96" y1="0" x2="0" y2="0" gradientUnits="userSpaceOnUse">
          <stop offset="0%" className="scene-stop--light" stopOpacity="0.95" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0" />
        </linearGradient>
        <linearGradient id={`${uid}-in`} x1="200" y1="0" x2="100" y2="0" gradientUnits="userSpaceOnUse">
          <stop offset="0%" className="scene-stop--accent" stopOpacity="0" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0.75" />
        </linearGradient>
        <linearGradient id={`${uid}-face`} x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" className="scene-stop--light" stopOpacity="0.5" />
          <stop offset="100%" className="scene-stop--deep" stopOpacity="0.2" />
        </linearGradient>
      </defs>
      <g className="scene-dust">
        {DUST.map((dot) => <circle key={dot.key} className="scene-twinkle" cx={dot.x} cy={dot.y} r={dot.r} style={{ animationDelay: `${dot.delay}s` }} />)}
      </g>
      {LANES.map((lane, index) => {
        const count = counts[lane.key];
        const width = beam(count);
        const dx = PRISM.x + 10 - 196;
        const dy = PRISM.y - lane.y;
        return (
          <g key={lane.key} className="st-lane" data-lane={lane.key} data-empty={count === 0 ? 'true' : 'false'}>
            <line className="st-beam" x1="196" y1={lane.y} x2={PRISM.x + 10} y2={PRISM.y} stroke={`url(#${uid}-in)`} strokeWidth={width} />
            {count > 0 && [0, 1, 2].map((pulse) => (
              <circle
                key={pulse}
                className="st-pulse"
                cx="196"
                cy={lane.y}
                r={r2(0.9 + width * 0.16)}
                style={{ '--dx': `${r2(dx)}px`, '--dy': `${r2(dy)}px`, animationDelay: `${-(pulse * 1.15 + index * 0.4)}s` } as CSSProperties}
              />
            ))}
          </g>
        );
      })}
      <line className="st-out" x1={PRISM.x - 12} y1={PRISM.y} x2="4" y2={PRISM.y} stroke={`url(#${uid}-out)`} strokeWidth={outWidth} />
      {done > 0 && [0, 1].map((pulse) => (
        <circle key={pulse} className="st-out-pulse" cx={PRISM.x - 12} cy={PRISM.y} r={r2(1 + done * 1.6)} style={{ animationDelay: `${-pulse * 1.4}s` }} />
      ))}
      <g className="st-prism">
        <polygon className="st-prism__glass" points={`${PRISM.x},${PRISM.y - 26} ${PRISM.x + 22},${PRISM.y + 17} ${PRISM.x - 22},${PRISM.y + 17}`} fill={`url(#${uid}-face)`} />
        <polygon className="st-prism__edge" points={`${PRISM.x},${PRISM.y - 26} ${PRISM.x + 22},${PRISM.y + 17} ${PRISM.x - 22},${PRISM.y + 17}`} />
        <line className="st-prism__facet" x1={PRISM.x} y1={PRISM.y - 26} x2={PRISM.x + 3} y2={PRISM.y + 17} />
      </g>
      <circle className="st-core" cx={PRISM.x} cy={PRISM.y + 2} r={r2(2.4 + done * 2.6)} />
    </RoomScene>
  );
}
