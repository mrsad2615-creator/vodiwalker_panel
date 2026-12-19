import type { KnowledgeNote } from '@/types/domain';
import { hashString, r2 } from '@/components/scenes/sceneMath';

type MapSource = Pick<KnowledgeNote, 'id' | 'title' | 'tags' | 'pinned' | 'content'>;

export const MAP_W = 320;
export const MAP_H = 248;
const CX = MAP_W / 2;
const CY = MAP_H / 2;
/** Ellipse radii of the outer orbit; clusters live between INNER and 1. */
const RX = 128;
const RY = 92;
const INNER = 0.28;
const MAX_CLUSTERS = 7;

export interface MapStar {
  id: string;
  title: string;
  x: number;
  y: number;
  /** Dot diameter in px. */
  size: number;
  pinned: boolean;
  delay: number;
  cluster: number;
}

export interface MapCluster {
  /** null = notes without a tag (or beyond the seven largest tags). */
  tag: string | null;
  count: number;
  x: number;
  y: number;
  /** Polyline through the cluster's stars, in angle order. */
  path: string;
}

export interface KnowledgeMapLayout {
  stars: MapStar[];
  clusters: MapCluster[];
  /** Notes that did not fit on the map (only the newest are drawn). */
  hidden: number;
}

function countWords(text: string): number {
  const trimmed = text.trim();
  return trimmed ? trimmed.split(/\s+/u).length : 0;
}

function point(angle: number, radius: number): [number, number] {
  const radians = ((angle - 90) * Math.PI) / 180;
  return [r2(CX + Math.cos(radians) * RX * radius), r2(CY + Math.sin(radians) * RY * radius)];
}

/**
 * Lays the vault out as a sky. Every note is a star; notes are grouped by their
 * most common tag into constellations, one sector of the sky each (largest
 * first, clockwise from the top), and each constellation is drawn as a line
 * through its stars. Positions are derived from ids, so a note keeps its place
 * between visits. Pure and deterministic.
 */
export function buildKnowledgeMap(notes: MapSource[], maxStars = 48): KnowledgeMapLayout {
  const picked = notes.slice(0, maxStars);
  const frequency = new Map<string, number>();
  for (const note of picked) for (const tag of new Set(note.tags)) frequency.set(tag, (frequency.get(tag) ?? 0) + 1);
  const primary = (note: MapSource): string | null => {
    if (!note.tags.length) return null;
    return [...note.tags].sort((a, b) => (frequency.get(b) ?? 0) - (frequency.get(a) ?? 0) || a.localeCompare(b, 'fa'))[0];
  };

  const groups = new Map<string | null, MapSource[]>();
  for (const note of picked) {
    const tag = primary(note);
    groups.set(tag, [...(groups.get(tag) ?? []), note]);
  }
  const ordered = [...groups.entries()].sort((a, b) => {
    if (a[0] === null) return 1;
    if (b[0] === null) return -1;
    return b[1].length - a[1].length || a[0].localeCompare(b[0], 'fa');
  });
  // Keep at most seven named constellations; the rest join the untagged sky.
  const named = ordered.filter(([tag]) => tag !== null).slice(0, MAX_CLUSTERS);
  const rest = ordered.filter(([tag]) => tag === null || !named.some(([kept]) => kept === tag)).flatMap(([, members]) => members);
  const sectors: Array<[string | null, MapSource[]]> = rest.length ? [...named, [null, rest]] : named;

  const span = 360 / Math.max(1, sectors.length);
  const stars: MapStar[] = [];
  const clusters: MapCluster[] = sectors.map(([tag, members], index) => {
    const centre = index * span;
    const placed = members.map((note) => {
      const hash = hashString(note.id);
      const angle = centre + (((hash % 1000) / 1000) - 0.5) * span * (sectors.length === 1 ? 0.9 : 0.68);
      const radius = INNER + (((hash >>> 10) % 1000) / 1000) * (0.94 - INNER);
      const [x, y] = point(angle, radius);
      const size = note.pinned ? 12 : r2(6 + Math.min(4, Math.log10(1 + countWords(note.content)) * 2));
      return { star: { id: note.id, title: note.title, x, y, size, pinned: note.pinned, delay: r2((hash % 3000) / 1000), cluster: index }, angle };
    }).sort((a, b) => a.angle - b.angle);
    stars.push(...placed.map((item) => item.star));
    const [lx, ly] = point(centre, 1.12);
    return {
      tag,
      count: members.length,
      x: lx,
      y: ly,
      path: placed.length > 1 ? placed.map(({ star }, step) => `${step ? 'L' : 'M'}${star.x} ${star.y}`).join('') : '',
    };
  });

  return { stars, clusters, hidden: Math.max(0, notes.length - picked.length) };
}
