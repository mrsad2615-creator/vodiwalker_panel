import { useId, type CSSProperties } from 'react';
import { RoomScene } from './RoomScene';
import { clamp01, r2, seeded, svgSafeId } from './sceneMath';

const CENTER = { x: 100, y: 96 } as const;
const ANCHORS = [
  { x: 36, y: 46 },
  { x: 164, y: 46 },
  { x: 40, y: 140 },
  { x: 160, y: 140 },
] as const;

interface MotivationSceneProps {
  /** Relative weight of each of the four lesson categories (from the saved lessons), any scale. */
  weights: number[];
  /** Category of the lesson on screen, 0–3. */
  active: number;
}

/**
 * The agora: many voices, one beam. Four clusters of points — the four lesson
 * themes, each as large as your interest in it — send their light inward to a
 * single beacon, and the beacon rises as a beam. The theme of today's lesson
 * burns brightest. Abstract points only; no figures.
 */
export function MotivationScene({ weights, active }: MotivationSceneProps) {
  const uid = svgSafeId(useId());
  const total = weights.reduce((sum, value) => sum + Math.max(0, value), 0);
  const clusters = ANCHORS.map((anchor, index) => {
    const share = total > 0 ? clamp01(Math.max(0, weights[index] ?? 0) / total) : 0.25;
    const count = 4 + Math.round(share * 10);
    const next = seeded(7001 + index * 131);
    const dots = Array.from({ length: count }, (_, dot) => {
      const angle = next() * Math.PI * 2;
      const dist = 3 + next() * (8 + share * 10);
      return { key: dot, x: r2(anchor.x + Math.cos(angle) * dist), y: r2(anchor.y + Math.sin(angle) * dist), r: r2(0.8 + next() * 1.2) };
    });
    return { index, anchor, share, dots, active: index === active };
  });
  return (
    <RoomScene room="motivation" mood="gathering">
      <defs>
        <linearGradient id={`${uid}-beam`} x1="0" y1="1" x2="0" y2="0">
          <stop offset="0%" className="scene-stop--light" stopOpacity="0.85" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0" />
        </linearGradient>
        <radialGradient id={`${uid}-glow`}>
          <stop offset="0%" className="scene-stop--accent" stopOpacity="0.5" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0" />
        </radialGradient>
      </defs>
      <rect className="sm-beam" x={CENTER.x - 5} y="0" width="10" height={CENTER.y} fill={`url(#${uid}-beam)`} style={{ transformOrigin: `${CENTER.x}px ${CENTER.y}px` }} />
      {[0, 1, 2].map((spark) => (
        <circle key={spark} className="sm-spark" cx={CENTER.x} cy={CENTER.y - 6} r="1.3" style={{ animationDelay: `${-spark * 0.9}s` }} />
      ))}
      {clusters.map((cluster) => (
        <g key={cluster.index} className="sm-cluster" data-active={cluster.active ? 'true' : undefined}>
          <line className="sm-thread" x1={cluster.anchor.x} y1={cluster.anchor.y} x2={CENTER.x} y2={CENTER.y} pathLength={1} />
          <circle
            className="sm-runner"
            cx={cluster.anchor.x}
            cy={cluster.anchor.y}
            r="1.4"
            style={{ '--dx': `${r2(CENTER.x - cluster.anchor.x)}px`, '--dy': `${r2(CENTER.y - cluster.anchor.y)}px`, animationDelay: `${-cluster.index * 0.7}s` } as CSSProperties}
          />
          <circle className="sm-aura" cx={cluster.anchor.x} cy={cluster.anchor.y} r={r2(10 + cluster.share * 16)} fill={`url(#${uid}-glow)`} />
          {cluster.dots.map((dot) => (
            <circle key={dot.key} className="sm-voice" cx={dot.x} cy={dot.y} r={dot.r} style={{ animationDelay: `${(dot.key * 0.37) % 3}s` }} />
          ))}
        </g>
      ))}
      <circle className="sm-beacon__halo" cx={CENTER.x} cy={CENTER.y} r="13" fill={`url(#${uid}-glow)`} style={{ transformOrigin: `${CENTER.x}px ${CENTER.y}px` }} />
      <circle className="sm-beacon" cx={CENTER.x} cy={CENTER.y} r="4.2" />
    </RoomScene>
  );
}
