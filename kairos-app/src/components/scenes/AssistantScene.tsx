import { useId } from 'react';
import { RoomScene } from './RoomScene';
import { clamp01, dustField, polar, svgSafeId, type Point } from './sceneMath';

const C: Point = [100, 84];
const RINGS = [
  { r: 30, dash: '2 5', className: 'as-ring as-ring--1', particle: 0 },
  { r: 45, dash: '24 9 3 9', className: 'as-ring as-ring--2', particle: 140 },
  { r: 61, dash: '1 6', className: 'as-ring as-ring--3', particle: 250 },
] as const;
const SPOKES = Array.from({ length: 8 }, (_, index) => 22.5 + index * 45);
/** Seven days on the lower arc, read right to left: oldest lower-right, today lower-left. */
const BAR_ANGLES = [126, 144, 162, 180, 198, 216, 234];
const DUST = dustField(2207, 14, { x0: 6, y0: 6, x1: 194, y1: 166 });

interface AssistantSceneProps {
  /** True while the assistant is working on a question. */
  thinking: boolean;
  /** Seven values in 0..1: how full each of the last seven days was. */
  activity: number[];
  /** Increments when an answer arrives; each value sends one ripple. */
  pulseKey: number;
}

/**
 * The assistant's neural core. Rings turn at different speeds, spokes fire in
 * sequence, and the arc of seven bars is the user's real last week. While a
 * question is being answered the whole core speeds up; every answer sends one
 * ripple outwards.
 */
export function AssistantScene({ thinking, activity, pulseKey }: AssistantSceneProps) {
  const uid = svgSafeId(useId());
  const days = BAR_ANGLES.map((angle, index) => {
    const value = clamp01(activity[index] ?? 0);
    const [x1, y1] = polar(C[0], C[1], 66, angle);
    const [x2, y2] = polar(C[0], C[1], 69 + value * 11, angle);
    return { angle, x1, y1, x2, y2, value, today: index === BAR_ANGLES.length - 1 };
  });

  return (
    <RoomScene room="assistant" state={thinking ? 'active' : 'idle'}>
      <defs>
        <radialGradient id={`${uid}-glow`}>
          <stop offset="0%" className="scene-stop--accent" stopOpacity="0.62" />
          <stop offset="55%" className="scene-stop--accent" stopOpacity="0.14" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0" />
        </radialGradient>
        <radialGradient id={`${uid}-core`} cx="38%" cy="34%" r="70%">
          <stop offset="0%" className="scene-stop--light" />
          <stop offset="38%" className="scene-stop--hover" />
          <stop offset="100%" className="scene-stop--deep" />
        </radialGradient>
      </defs>
      <circle className="as-glow" cx={C[0]} cy={C[1]} r="74" fill={`url(#${uid}-glow)`} />
      <g className="scene-dust">
        {DUST.map((dot) => <circle key={dot.key} className="scene-twinkle" cx={dot.x} cy={dot.y} r={dot.r} style={{ animationDelay: `${dot.delay}s` }} />)}
      </g>
      {RINGS.map((ring) => {
        const [px, py] = polar(C[0], C[1], ring.r, ring.particle);
        return (
          <g key={ring.r} className={ring.className}>
            <circle className="as-ring__track" cx={C[0]} cy={C[1]} r={ring.r} strokeDasharray={ring.dash} />
            <circle className="as-ring__particle" cx={px} cy={py} r="2.1" />
          </g>
        );
      })}
      <g className="as-spokes">
        {SPOKES.map((angle, index) => {
          const [x1, y1] = polar(C[0], C[1], 20, angle);
          const [x2, y2] = polar(C[0], C[1], 45, angle);
          return (
            <g key={angle} className="as-spoke" style={{ animationDelay: `${index * 0.32}s` }}>
              <line x1={x1} y1={y1} x2={x2} y2={y2} />
              <circle cx={x2} cy={y2} r="1.6" />
            </g>
          );
        })}
      </g>
      <g className="as-week">
        {days.map((day, index) => (
          <line
            key={day.angle}
            className="as-bar"
            data-today={day.today}
            x1={day.x1}
            y1={day.y1}
            x2={day.x2}
            y2={day.y2}
            style={{ animationDelay: `${index * 0.18}s` }}
          />
        ))}
      </g>
      {pulseKey > 0 && <circle key={pulseKey} className="as-ripple" cx={C[0]} cy={C[1]} r="17" />}
      <g className="as-core">
        <circle cx={C[0]} cy={C[1]} r="16.5" fill={`url(#${uid}-core)`} />
        <circle className="as-core__shine" cx={C[0] - 5} cy={C[1] - 6} r="4.6" />
      </g>
    </RoomScene>
  );
}
