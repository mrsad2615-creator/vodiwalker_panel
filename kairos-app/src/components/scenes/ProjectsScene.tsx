import { useId } from 'react';
import { RoomScene } from './RoomScene';
import { clamp01, r2, svgSafeId } from './sceneMath';

const GROUND = 152;
const MAX_H = 112;
/** A far skyline behind the towers (x, width, height): pure depth, no data. */
const FAR_CITY: ReadonlyArray<readonly [number, number, number]> = [
  [8, 14, 30], [24, 10, 46], [36, 16, 24], [54, 12, 38], [68, 18, 28], [88, 10, 52],
  [100, 16, 34], [118, 12, 44], [132, 18, 26], [152, 12, 40], [166, 16, 30], [184, 10, 22],
];

export interface Tower {
  /** 0–1 share built (real project progress). */
  progress: number;
  /** True when the project is past its due date or forecast late. */
  late?: boolean;
}

interface ProjectsSceneProps {
  towers: Tower[];
}

/**
 * Projects as a skyline under construction. Each active project is a tower:
 * the built part is lit glass with windows, the rest is a blueprint outline of
 * what is still to come. A searchlight sweeps the sky, and the tallest
 * finished tower carries a beacon. Late projects blink a warning light.
 */
export function ProjectsScene({ towers }: ProjectsSceneProps) {
  const uid = svgSafeId(useId());
  const list = towers.slice(0, 6);
  const shown = list.length ? list : [{ progress: 0 }, { progress: 0 }, { progress: 0 }];
  const slot = 156 / shown.length;
  const width = r2(Math.min(24, slot * 0.58));
  const heights = [0.82, 1, 0.68, 0.9, 0.74, 0.96];
  const placed = shown.map((tower, index) => {
    const full = r2(MAX_H * heights[index % heights.length]);
    const built = r2(full * clamp01(tower.progress));
    // RTL: the first project stands at the reading start (right).
    const x = r2(178 - slot * (index + 0.5) - width / 2);
    return { ...tower, x, full, built, index };
  });
  const tallest = placed.reduce((best, tower) => (tower.built > best.built ? tower : best), placed[0]);
  return (
    <RoomScene room="projects" mood={list.length ? 'building' : 'empty'}>
      <defs>
        <linearGradient id={`${uid}-glass`} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" className="scene-stop--light" stopOpacity="0.85" />
          <stop offset="100%" className="scene-stop--deep" stopOpacity="0.55" />
        </linearGradient>
        <linearGradient id={`${uid}-beam`} x1="0" y1="1" x2="0" y2="0">
          <stop offset="0%" className="scene-stop--accent" stopOpacity="0.32" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0" />
        </linearGradient>
      </defs>
      <g className="sp-grid">
        {[40, 72, 104, 136].map((y) => <line key={y} className="scene-stroke scene-stroke--faint" x1="8" y1={y} x2="192" y2={y} />)}
        {[40, 80, 120, 160].map((x) => <line key={x} className="scene-stroke scene-stroke--faint" x1={x} y1="20" x2={x} y2={GROUND} />)}
      </g>
      <g className="sp-city">
        {FAR_CITY.map(([x, w, h]) => <rect key={x} x={x} y={GROUND - h} width={w} height={h} rx="1" />)}
      </g>
      <g className="sp-searchlight" style={{ transformOrigin: `100px ${GROUND}px` }}>
        <polygon points={`100,${GROUND} 84,8 116,8`} fill={`url(#${uid}-beam)`} />
      </g>
      {placed.map((tower) => (
        <g key={tower.index} className="sp-tower" data-late={tower.late ? 'true' : undefined} style={{ animationDelay: `${0.15 + tower.index * 0.12}s` }}>
          <rect className="sp-blueprint" x={tower.x} y={GROUND - tower.full} width={width} height={tower.full} rx="1.5" />
          {tower.built > 0 && (
            <rect className="sp-built" x={tower.x} y={GROUND - tower.built} width={width} height={tower.built} rx="1.5" fill={`url(#${uid}-glass)`} />
          )}
          {Array.from({ length: Math.floor(tower.built / 12) }, (_, row) => (
            <g key={row} className="sp-windows" style={{ animationDelay: `${(tower.index * 0.7 + row * 0.45) % 4}s` }}>
              <rect x={r2(tower.x + width * 0.2)} y={GROUND - 9 - row * 12} width={r2(width * 0.22)} height="4" rx="0.8" />
              <rect x={r2(tower.x + width * 0.58)} y={GROUND - 9 - row * 12} width={r2(width * 0.22)} height="4" rx="0.8" />
            </g>
          ))}
          {tower.late && <circle className="sp-warning" cx={r2(tower.x + width / 2)} cy={GROUND - tower.full - 5} r="2.2" />}
        </g>
      ))}
      {tallest && tallest.built > 0 && (
        <g className="sp-beacon">
          <circle className="sp-beacon__halo" cx={r2(tallest.x + width / 2)} cy={GROUND - tallest.built - 4} r="6" />
          <circle className="sp-beacon__core" cx={r2(tallest.x + width / 2)} cy={GROUND - tallest.built - 4} r="2" />
        </g>
      )}
      <line className="sp-ground" x1="6" y1={GROUND} x2="194" y2={GROUND} />
    </RoomScene>
  );
}
