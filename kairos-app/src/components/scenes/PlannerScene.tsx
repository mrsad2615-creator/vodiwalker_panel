import { useId } from 'react';
import { RoomScene } from './RoomScene';
import { clamp01, cubicAngle, cubicPoint, dustField, r2, svgSafeId, type Point } from './sceneMath';

export type TrajectoryNode = 'done' | 'planned' | 'overflow';

const SEG_A: [Point, Point, Point, Point] = [[16, 156], [40, 104], [92, 138], [104, 92]];
const SEG_B: [Point, Point, Point, Point] = [[104, 92], [116, 46], [140, 34], [178, 26]];
const PATH = 'M16 156C40 104 92 138 104 92C116 46 140 34 178 26';
const TARGET: Point = [178, 26];
const MAX_NODES = 10;
const DUST = dustField(9157, 16, { x0: 6, y0: 6, x1: 194, y1: 166 });

function pointAt(t: number): Point {
  const s = clamp01(t);
  return s < 0.5 ? cubicPoint(...SEG_A, s * 2) : cubicPoint(...SEG_B, (s - 0.5) * 2);
}

function angleAt(t: number): number {
  const s = clamp01(t);
  return s < 0.5 ? cubicAngle(...SEG_A, s * 2) : cubicAngle(...SEG_B, (s - 0.5) * 2);
}

interface PlannerSceneProps {
  /** The selected day's tasks in plan order. */
  nodes: TrajectoryNode[];
  /** Share of the day's tasks already done, 0..1. */
  progress: number;
}

/**
 * The day as a flight path. Every task of the selected day is a node on the
 * trajectory (done = lit, planned = pulsing ring, did not fit = dashed), the
 * travelled part of the path is lit up to the real progress, and a comet sits
 * exactly there. The target at the end is the finished day.
 */
export function PlannerScene({ nodes, progress }: PlannerSceneProps) {
  const uid = svgSafeId(useId());
  const share = clamp01(progress);
  const shown = nodes.slice(0, MAX_NODES);
  const placed = shown.map((state, index) => {
    const [x, y] = pointAt(0.1 + ((index + 0.5) / shown.length) * 0.78);
    return { state, x, y, key: `${index}-${state}` };
  });
  const cometT = 0.04 + share * 0.9;
  const [cx, cy] = pointAt(cometT);
  const heading = (angleAt(cometT) * Math.PI) / 180;
  const tail = { x: r2(cx - Math.cos(heading) * 20), y: r2(cy - Math.sin(heading) * 20) };

  return (
    <RoomScene room="planner" mood={share >= 1 && shown.length > 0 ? 'complete' : 'running'}>
      <defs>
        <linearGradient id={`${uid}-tail`} gradientUnits="userSpaceOnUse" x1={tail.x} y1={tail.y} x2={cx} y2={cy}>
          <stop offset="0%" className="scene-stop--accent" stopOpacity="0" />
          <stop offset="100%" className="scene-stop--light" stopOpacity="0.95" />
        </linearGradient>
        <radialGradient id={`${uid}-glow`}>
          <stop offset="0%" className="scene-stop--accent" stopOpacity="0.55" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0" />
        </radialGradient>
      </defs>
      <circle className="ps-glow" cx={TARGET[0]} cy={TARGET[1]} r="40" fill={`url(#${uid}-glow)`} />
      <circle className="ps-glow ps-glow--low" cx="38" cy="140" r="44" fill={`url(#${uid}-glow)`} />
      <g className="scene-dust">
        {DUST.map((dot) => <circle key={dot.key} className="scene-twinkle" cx={dot.x} cy={dot.y} r={dot.r} style={{ animationDelay: `${dot.delay}s` }} />)}
      </g>
      <path className="ps-track" d={PATH} />
      <path className="ps-progress" d={PATH} pathLength={1} strokeDasharray="1 1" strokeDashoffset={r2(1 - cometT)} />
      <g className="ps-target">
        <circle className="ps-target__ring ps-target__ring--3" cx={TARGET[0]} cy={TARGET[1]} r="13" />
        <circle className="ps-target__ring ps-target__ring--2" cx={TARGET[0]} cy={TARGET[1]} r="8.5" />
        <circle className="ps-target__core" cx={TARGET[0]} cy={TARGET[1]} r="4" />
      </g>
      {placed.map((node, index) => (
        <circle
          key={node.key}
          className="ps-node"
          data-state={node.state}
          cx={node.x}
          cy={node.y}
          r={node.state === 'done' ? 3.6 : 3.3}
          style={{ animationDelay: `${0.35 + index * 0.08}s` }}
        />
      ))}
      <g className="ps-comet">
        <line className="ps-comet__tail" x1={tail.x} y1={tail.y} x2={cx} y2={cy} stroke={`url(#${uid}-tail)`} />
        <circle className="ps-comet__halo" cx={cx} cy={cy} r="9" />
        <circle className="ps-comet__head" cx={cx} cy={cy} r="4.2" />
      </g>
    </RoomScene>
  );
}
