import { useId, type CSSProperties } from 'react';
import { RoomScene } from './RoomScene';
import { clamp01, dustField, r2, svgSafeId } from './sceneMath';

const AXIS = 86;
const AMP = 34;
const X0 = 22;
const X1 = 178;
const DUST = dustField(4409, 12, { x0: 6, y0: 8, x1: 194, y1: 164 });

interface HabitsSceneProps {
  /** Completion share per day, oldest first, newest (today) last. Up to 14 days. */
  days: number[];
}

/**
 * Habits as a turning double helix. Every rung is one recent day — today at
 * the leading end — lit as strongly as that day's habits were kept, and the
 * strands carry a light wherever a day was fully done. The whole strand turns
 * slowly (each rung flips through its own phase), like a living chain.
 */
export function HabitsScene({ days }: HabitsSceneProps) {
  const uid = svgSafeId(useId());
  const list = days.slice(-14);
  const count = Math.max(1, list.length);
  const step = count > 1 ? (X1 - X0) / (count - 1) : 0;
  const strong = list.filter((value) => value >= 0.999).length;
  // RTL: the newest day sits at the reading start (right side).
  const rungs = list.map((value, index) => {
    const x = r2(X1 - (count - 1 - index) * step);
    const phase = (index / Math.max(1, count - 1)) * Math.PI * 2.2;
    const lift = r2(Math.sin(phase) * AMP);
    return { x, lift, value: clamp01(value), today: index === count - 1, index };
  });
  return (
    <RoomScene room="habits" mood={strong >= Math.ceil(count * 0.7) ? 'thriving' : 'growing'}>
      <defs>
        <linearGradient id={`${uid}-rung`} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" className="scene-stop--light" stopOpacity="0.9" />
          <stop offset="50%" className="scene-stop--accent" stopOpacity="0.35" />
          <stop offset="100%" className="scene-stop--light" stopOpacity="0.9" />
        </linearGradient>
      </defs>
      <g className="scene-dust">
        {DUST.map((dot) => <circle key={dot.key} className="scene-twinkle" cx={dot.x} cy={dot.y} r={dot.r} style={{ animationDelay: `${dot.delay}s` }} />)}
      </g>
      <line className="scene-stroke scene-stroke--dash" x1={X0 - 10} y1={AXIS} x2={X1 + 10} y2={AXIS} />
      {rungs.map((rung) => (
        <g
          key={rung.index}
          className="sh-rung"
          data-today={rung.today ? 'true' : undefined}
          data-full={rung.value >= 0.999 ? 'true' : undefined}
          style={{ transformOrigin: `${rung.x}px ${AXIS}px`, animationDelay: `${-(rung.index * 0.42)}s`, '--rung': rung.value } as CSSProperties}
        >
          <line className="sh-bar" x1={rung.x} y1={AXIS - rung.lift} x2={rung.x} y2={AXIS + rung.lift} stroke={`url(#${uid}-rung)`} />
          <circle className="sh-node sh-node--a" cx={rung.x} cy={AXIS - rung.lift} r={r2(1.4 + rung.value * 2.4)} />
          <circle className="sh-node sh-node--b" cx={rung.x} cy={AXIS + rung.lift} r={r2(1.2 + rung.value * 2)} />
          {rung.today && <circle className="sh-today" cx={rung.x} cy={AXIS - rung.lift} r="7" />}
        </g>
      ))}
    </RoomScene>
  );
}
