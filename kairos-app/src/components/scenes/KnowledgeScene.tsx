import { useId, useMemo } from 'react';
import type { KnowledgeNote } from '@/types/domain';
import { RoomScene } from './RoomScene';
import { distance, dustField, hashString, polar, r2, svgSafeId, type Point } from './sceneMath';

type StarSource = Pick<KnowledgeNote, 'id' | 'title' | 'tags' | 'pinned' | 'content'>;

export interface ConstellationStar {
  id: string;
  title: string;
  x: number;
  y: number;
  size: number;
  pinned: boolean;
  /** Seconds; spreads the twinkle. */
  delay: number;
  tags: string[];
}

export interface ConstellationLink {
  key: string;
  from: number;
  to: number;
}

export interface ConstellationLayout {
  center: Point;
  inner: number;
  outer: number;
  maxStars: number;
  maxLinks: number;
}

const HERO_LAYOUT: ConstellationLayout = { center: [100, 88], inner: 18, outer: 68, maxStars: 30, maxLinks: 34 };

function countWords(text: string): number {
  const trimmed = text.trim();
  return trimmed ? trimmed.split(/\s+/u).length : 0;
}

/**
 * Notes become stars. A note's place is fixed by its id (it never jumps when you
 * edit it), its brightness by its length, pinned notes get a halo, and two notes
 * that share a tag are joined to their nearest earlier neighbour: the tags
 * literally draw the constellations of what you know.
 */
export function buildConstellation(notes: StarSource[], layout: ConstellationLayout = HERO_LAYOUT) {
  const { center, inner, outer } = layout;
  const stars: ConstellationStar[] = notes.slice(0, layout.maxStars).map((note) => {
    const hash = hashString(note.id);
    const angle = hash % 360;
    const radius = inner + (((hash >>> 9) % 1000) / 1000) * (outer - inner);
    const [x, y] = polar(center[0], center[1], radius, angle);
    const size = note.pinned ? 3.3 : r2(1.35 + Math.min(1.5, Math.log10(1 + countWords(note.content)) / 2));
    return { id: note.id, title: note.title, x, y, size, pinned: note.pinned, delay: r2((hash % 4000) / 1000), tags: note.tags };
  });
  const links: ConstellationLink[] = [];
  for (let index = 1; index < stars.length && links.length < layout.maxLinks; index += 1) {
    let best = -1;
    let bestDistance = Number.POSITIVE_INFINITY;
    for (let other = 0; other < index; other += 1) {
      if (!stars[index].tags.some((tag) => stars[other].tags.includes(tag))) continue;
      const gap = distance([stars[index].x, stars[index].y], [stars[other].x, stars[other].y]);
      if (gap < bestDistance) {
        bestDistance = gap;
        best = other;
      }
    }
    if (best >= 0) links.push({ key: `${stars[best].id}~${stars[index].id}`, from: best, to: index });
  }
  return { stars, links };
}

/** An empty vault still shows its shape: a faint ring of seven waiting stars. */
const GHOST_STARS: Point[] = [[66, 68], [84, 48], [112, 52], [130, 74], [120, 106], [92, 118], [70, 98]];

function tickPath(cx: number, cy: number, radius: number, count: number, major: number): string {
  let d = '';
  for (let index = 0; index < count; index += 1) {
    const angle = (index / count) * 360;
    const inner = index % major === 0 ? radius - 7 : radius - 3.5;
    const [x1, y1] = polar(cx, cy, inner, angle);
    const [x2, y2] = polar(cx, cy, radius, angle);
    d += `M${x1} ${y1}L${x2} ${y2}`;
  }
  return d;
}

const [CX, CY] = HERO_LAYOUT.center;
const DIAL_TICKS = tickPath(CX, CY, 80, 72, 6);
const DUST = dustField(4111, 18, { x0: 4, y0: 4, x1: 196, y1: 168 });

export function KnowledgeScene({ notes }: { notes: StarSource[] }) {
  const uid = svgSafeId(useId());
  const { stars, links } = useMemo(() => buildConstellation(notes), [notes]);
  const empty = stars.length === 0;

  return (
    <RoomScene room="knowledge" mood={empty ? 'empty' : 'stars'}>
      <defs>
        <radialGradient id={`${uid}-nebula`}>
          <stop offset="0%" className="scene-stop--accent" stopOpacity="0.5" />
          <stop offset="60%" className="scene-stop--accent" stopOpacity="0.12" />
          <stop offset="100%" className="scene-stop--accent" stopOpacity="0" />
        </radialGradient>
      </defs>
      <circle className="ks-nebula" cx={CX} cy={CY} r="78" fill={`url(#${uid}-nebula)`} />
      <g className="ks-dial">
        <circle className="scene-stroke scene-stroke--faint" cx={CX} cy={CY} r="80" />
        <path className="scene-stroke scene-stroke--tick" d={DIAL_TICKS} />
      </g>
      <g className="ks-dial ks-dial--inner">
        <circle className="scene-stroke scene-stroke--dash" cx={CX} cy={CY} r="58" />
        <circle className="scene-stroke scene-stroke--faint" cx={CX} cy={CY} r="36" />
      </g>
      <g className="scene-dust">
        {DUST.map((dot) => <circle key={dot.key} className="scene-twinkle" cx={dot.x} cy={dot.y} r={dot.r} style={{ animationDelay: `${dot.delay}s` }} />)}
      </g>
      <g className="ks-sky">
        {empty ? (
          <>
            <polygon className="ks-link ks-link--ghost" points={GHOST_STARS.map(([x, y]) => `${x},${y}`).join(' ')} />
            {GHOST_STARS.map(([x, y], index) => (
              <circle key={`${x}-${y}`} className="ks-star ks-star--ghost" cx={x} cy={y} r="2" style={{ animationDelay: `${index * 0.55}s` }} />
            ))}
          </>
        ) : (
          <>
            {links.map((link, index) => (
              <line
                key={link.key}
                className="ks-link"
                pathLength={1}
                x1={stars[link.from].x}
                y1={stars[link.from].y}
                x2={stars[link.to].x}
                y2={stars[link.to].y}
                style={{ animationDelay: `${0.25 + index * 0.05}s` }}
              />
            ))}
            {stars.map((star) => (
              <g key={star.id} className="ks-star-group" data-pinned={star.pinned}>
                {star.pinned && <circle className="ks-halo" cx={star.x} cy={star.y} r={star.size + 3.8} />}
                <circle className="ks-star" cx={star.x} cy={star.y} r={star.size} style={{ animationDelay: `${star.delay}s` }} />
              </g>
            ))}
          </>
        )}
      </g>
      <circle className="ks-keystone" cx={CX} cy={CY} r="4.4" />
      <circle className="ks-keystone__ring" cx={CX} cy={CY} r="9" />
    </RoomScene>
  );
}
