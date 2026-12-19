import { useId } from 'react';
import { RoomScene } from './RoomScene';
import { r2, svgSafeId } from './sceneMath';

const BASE = 128;
const TOP = 30;
const X0 = 14;
const X1 = 186;

interface AnalyticsSceneProps {
  /** Daily values, oldest first; the last one is today. Up to 14. */
  series: number[];
}

/** Smooth path through points (Catmull-Rom converted to cubic Béziers). */
function smooth(points: Array<[number, number]>): string {
  if (points.length < 2) return '';
  let d = `M${points[0][0]} ${points[0][1]}`;
  for (let index = 0; index < points.length - 1; index += 1) {
    const p0 = points[index - 1] ?? points[index];
    const p1 = points[index];
    const p2 = points[index + 1];
    const p3 = points[index + 2] ?? p2;
    const c1x = r2(p1[0] + (p2[0] - p0[0]) / 6);
    const c1y = r2(p1[1] + (p2[1] - p0[1]) / 6);
    const c2x = r2(p2[0] - (p3[0] - p1[0]) / 6);
    const c2y = r2(p2[1] - (p3[1] - p1[1]) / 6);
    d += `C${c1x} ${c1y} ${c2x} ${c2y} ${p2[0]} ${p2[1]}`;
  }
  return d;
}

/**
 * A signal spectrum. Each bar is one real day (today at the reading start),
 * mirrored faintly below the baseline like a reflection; a smoothed trend line
 * floats above the bars and a scanning cursor sweeps the board, reading it.
 */
export function AnalyticsScene({ series }: AnalyticsSceneProps) {
  const uid = svgSafeId(useId());
  const values = series.slice(-14);
  const list = values.length ? values : new Array<number>(14).fill(0);
  const max = Math.max(1, ...list);
  const step = (X1 - X0) / list.length;
  const barW = r2(Math.max(3, step * 0.56));
  // RTL: newest (today) on the right.
  const bars = list.map((value, index) => {
    const h = r2(Math.max(2, (value / max) * (BASE - TOP)));
    const x = r2(X1 - (list.length - index) * step + (step - barW) / 2);
    return { x, h, value, today: index === list.length - 1, index };
  });
  const line = smooth(bars.map((bar) => [r2(bar.x + barW / 2), r2(BASE - bar.h - 8)] as [number, number]));
  return (
    <RoomScene room="analytics" mood={list.some((value) => value > 0) ? 'reading' : 'quiet'}>
      <defs>
        <linearGradient id={`${uid}-bar`} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" className="scene-stop--light" stopOpacity="0.95" />
          <stop offset="100%" className="scene-stop--deep" stopOpacity="0.35" />
        </linearGradient>
        <linearGradient id={`${uid}-reflect`} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" className="scene-stop--accent" stopOpacity="0.28" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0" />
        </linearGradient>
        <linearGradient id={`${uid}-cursor`} x1="0" y1="0" x2="1" y2="0">
          <stop offset="0%" className="scene-stop--accent" stopOpacity="0" />
          <stop offset="50%" className="scene-stop--light" stopOpacity="0.55" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0" />
        </linearGradient>
      </defs>
      {[TOP, 62, 95].map((y) => <line key={y} className="scene-stroke scene-stroke--faint" x1={X0} y1={y} x2={X1} y2={y} />)}
      {bars.map((bar) => (
        <g key={bar.index} className="sa-bar" data-today={bar.today ? 'true' : undefined} style={{ transformOrigin: `${bar.x}px ${BASE}px`, animationDelay: `${0.1 + bar.index * 0.05}s` }}>
          <rect className="sa-bar__fill" x={bar.x} y={BASE - bar.h} width={barW} height={bar.h} rx={r2(barW / 2.4)} fill={`url(#${uid}-bar)`} />
          <rect className="sa-bar__reflect" x={bar.x} y={BASE + 3} width={barW} height={r2(bar.h * 0.32)} rx={r2(barW / 2.4)} fill={`url(#${uid}-reflect)`} />
        </g>
      ))}
      <line className="sa-base" x1={X0} y1={BASE + 1.5} x2={X1} y2={BASE + 1.5} />
      {line && <path className="sa-trend" d={line} pathLength={1} />}
      <g className="sa-cursor">
        <rect x={X0 - 8} y={TOP - 10} width="16" height={BASE - TOP + 24} fill={`url(#${uid}-cursor)`} />
      </g>
    </RoomScene>
  );
}
