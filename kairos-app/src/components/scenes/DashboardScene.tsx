import { useId, type CSSProperties } from 'react';
import { RoomScene } from './RoomScene';
import { clamp01, dustField, polar, r2, svgSafeId } from './sceneMath';

const C = { x: 100, y: 86 } as const;
const DUST = dustField(2207, 18, { x0: 6, y0: 6, x1: 194, y1: 166 });

export interface OrbitDatum {
  /** 0–1 share of the day's target reached. */
  value: number;
}

interface DashboardSceneProps {
  tasks: OrbitDatum;
  habits: OrbitDatum;
  focus: OrbitDatum;
}

/**
 * The day as an orrery. Three orbits — tasks (inner), habits (middle) and
 * focus (outer) — each lit as far as today's real progress, with its planet
 * parked exactly there and a moon circling it. Comets travel the tracks so the
 * system always feels alive; the sun brightens as the whole day fills up.
 */
export function DashboardScene({ tasks, habits, focus }: DashboardSceneProps) {
  const uid = svgSafeId(useId());
  const rings = [
    { key: 'tasks', r: 30, value: clamp01(tasks.value), size: 4.4, speed: 9 },
    { key: 'habits', r: 50, value: clamp01(habits.value), size: 4, speed: 14 },
    { key: 'focus', r: 70, value: clamp01(focus.value), size: 3.6, speed: 21 },
  ];
  const day = (rings[0].value + rings[1].value + rings[2].value) / 3;
  return (
    <RoomScene room="dashboard" mood={day >= 0.999 ? 'complete' : day > 0 ? 'running' : 'dawn'}>
      <defs>
        <radialGradient id={`${uid}-sun`}>
          <stop offset="0%" className="scene-stop--light" stopOpacity="1" />
          <stop offset="45%" className="scene-stop--accent" stopOpacity="0.9" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0" />
        </radialGradient>
        <radialGradient id={`${uid}-halo`}>
          <stop offset="0%" className="scene-stop--accent" stopOpacity="0.42" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0" />
        </radialGradient>
      </defs>
      <circle className="sd-halo" cx={C.x} cy={C.y} r={46 + day * 14} fill={`url(#${uid}-halo)`} />
      <g className="scene-dust">
        {DUST.map((dot) => <circle key={dot.key} className="scene-twinkle" cx={dot.x} cy={dot.y} r={dot.r} style={{ animationDelay: `${dot.delay}s` }} />)}
      </g>
      {rings.map((ring, index) => {
        const [px, py] = polar(C.x, C.y, ring.r, ring.value * 360);
        return (
          <g key={ring.key} className="sd-orbit" data-orbit={ring.key}>
            <circle className="scene-stroke scene-stroke--faint" cx={C.x} cy={C.y} r={ring.r} />
            <circle
              className="sd-arc"
              cx={C.x}
              cy={C.y}
              r={ring.r}
              pathLength={1}
              strokeDasharray={`${r2(Math.max(0.001, ring.value))} 1`}
              transform={`rotate(-90 ${C.x} ${C.y})`}
              style={{ animationDelay: `${0.2 + index * 0.15}s` }}
            />
            <g className="sd-comet" style={{ '--sd-speed': `${ring.speed}s`, animationDelay: `${-index * 2.3}s` } as CSSProperties}>
              <circle cx={C.x} cy={C.y - ring.r} r="1.1" className="sd-comet__dot" />
            </g>
            <g className="sd-planet" style={{ transformOrigin: `${px}px ${py}px` }}>
              <circle className="sd-planet__glow" cx={px} cy={py} r={ring.size * 2.2} />
              <circle className="sd-planet__body" cx={px} cy={py} r={ring.size} />
              <g className="sd-moon" style={{ transformOrigin: `${px}px ${py}px`, animationDelay: `${-index * 1.1}s` }}>
                <circle className="sd-moon__dot" cx={px} cy={py - ring.size - 3.2} r="1" />
              </g>
            </g>
          </g>
        );
      })}
      <circle className="sd-sun__corona" cx={C.x} cy={C.y} r="15" />
      <circle className="sd-sun" cx={C.x} cy={C.y} r={9 + day * 3} fill={`url(#${uid}-sun)`} />
    </RoomScene>
  );
}
