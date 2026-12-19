import { useId, type CSSProperties } from 'react';
import { RoomScene } from './RoomScene';
import { clamp01, dustField, polar, r2, svgSafeId } from './sceneMath';

const C = { x: 100, y: 86 } as const;
const DUST = dustField(5501, 16, { x0: 6, y0: 6, x1: 194, y1: 166 });
const MOTES = [
  { r: 40, size: 1.3, speed: 11 },
  { r: 52, size: 1, speed: 17 },
  { r: 46, size: 0.9, speed: 23 },
  { r: 58, size: 1.2, speed: 29 },
];

interface FocusSceneProps {
  /** A session is running right now. */
  running: boolean;
  /** Share of the current session elapsed, 0–1 (0 when idle). */
  session: number;
  /** Today's focus minutes against the daily goal, 0–1. */
  today: number;
}

/**
 * A breathing nebula. Idle, its rings breathe at a calm four-second rhythm
 * you can breathe along with; once a session runs, the nebula tightens and the
 * inner arc fills with the session while the outer arc holds today's total
 * against the goal. Motes orbit at different speeds for depth.
 */
export function FocusScene({ running, session, today }: FocusSceneProps) {
  const uid = svgSafeId(useId());
  const s = clamp01(session);
  const t = clamp01(today);
  const [hx, hy] = polar(C.x, C.y, 62, s * 360);
  return (
    <RoomScene room="focus" state={running ? 'active' : 'idle'} mood={running ? 'deep' : 'calm'}>
      <defs>
        <radialGradient id={`${uid}-core`}>
          <stop offset="0%" className="scene-stop--light" stopOpacity="0.95" />
          <stop offset="40%" className="scene-stop--accent" stopOpacity="0.55" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0" />
        </radialGradient>
      </defs>
      <g className="scene-dust">
        {DUST.map((dot) => <circle key={dot.key} className="scene-twinkle" cx={dot.x} cy={dot.y} r={dot.r} style={{ animationDelay: `${dot.delay}s` }} />)}
      </g>
      {[0, 1, 2].map((ring) => (
        <circle
          key={ring}
          className="sf-breath"
          cx={C.x}
          cy={C.y}
          r={22 + ring * 9}
          style={{ transformOrigin: `${C.x}px ${C.y}px`, animationDelay: `${ring * 0.55}s` }}
        />
      ))}
      <circle className="scene-stroke scene-stroke--faint" cx={C.x} cy={C.y} r="62" />
      <circle className="scene-stroke scene-stroke--faint" cx={C.x} cy={C.y} r="74" />
      <circle className="sf-today" cx={C.x} cy={C.y} r="74" pathLength={1} strokeDasharray={`${r2(Math.max(0.001, t))} 1`} transform={`rotate(-90 ${C.x} ${C.y})`} />
      {s > 0 && (
        <>
          <circle className="sf-session" cx={C.x} cy={C.y} r="62" pathLength={1} strokeDasharray={`${r2(s)} 1`} transform={`rotate(-90 ${C.x} ${C.y})`} />
          <circle className="sf-head" cx={hx} cy={hy} r="3.2" />
        </>
      )}
      {MOTES.map((mote, index) => (
        <g key={index} className="sf-mote" style={{ '--sf-speed': `${mote.speed}s`, transformOrigin: `${C.x}px ${C.y}px`, animationDelay: `${-index * 3.1}s` } as CSSProperties}>
          <circle cx={C.x} cy={C.y - mote.r} r={mote.size} />
        </g>
      ))}
      <circle className="sf-core" cx={C.x} cy={C.y} r="18" fill={`url(#${uid}-core)`} style={{ transformOrigin: `${C.x}px ${C.y}px` }} />
    </RoomScene>
  );
}
