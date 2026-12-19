import { describe, expect, it } from 'vitest';
import { MAP_H, MAP_W, buildKnowledgeMap } from '@/features/knowledge/knowledgeMap';

const note = (index: number, tags: string[], pinned = false) => ({
  id: `note-${index}`,
  title: `یادداشت ${index}`,
  tags,
  pinned,
  content: 'واژه '.repeat(index * 5),
});

describe('knowledge map layout', () => {
  it('is deterministic and keeps every star and label inside the map', () => {
    const notes = [note(1, ['ایده']), note(2, ['ایده', 'کار']), note(3, ['کار']), note(4, []), note(5, ['مطالعه'], true)];
    const layout = buildKnowledgeMap(notes);
    expect(buildKnowledgeMap(notes)).toEqual(layout);
    expect(layout.stars).toHaveLength(5);
    for (const point of [...layout.stars, ...layout.clusters]) {
      expect(point.x).toBeGreaterThanOrEqual(0);
      expect(point.x).toBeLessThanOrEqual(MAP_W);
      expect(point.y).toBeGreaterThanOrEqual(0);
      expect(point.y).toBeLessThanOrEqual(MAP_H);
    }
    expect(layout.stars.find((star) => star.id === 'note-5')).toMatchObject({ pinned: true, size: 12 });
  });

  it('groups each note under its most common tag, largest constellation first, untagged last', () => {
    const notes = [note(1, ['ایده']), note(2, ['ایده', 'کار']), note(3, ['ایده']), note(4, ['کار']), note(5, [])];
    const { clusters, stars } = buildKnowledgeMap(notes);
    expect(clusters.map(({ tag, count }) => [tag, count])).toEqual([['ایده', 3], ['کار', 1], [null, 1]]);
    // note-2 has both tags; it joins the larger constellation.
    expect(stars.find((star) => star.id === 'note-2')?.cluster).toBe(0);
    expect(clusters[0].path.startsWith('M')).toBe(true);
    expect(clusters[1].path).toBe('');
  });

  it('keeps at most seven named constellations and folds the rest into the open sky', () => {
    const notes = Array.from({ length: 9 }, (_, index) => note(index, [`برچسب${index}`]));
    const { clusters } = buildKnowledgeMap(notes);
    expect(clusters.filter((cluster) => cluster.tag !== null)).toHaveLength(7);
    expect(clusters.at(-1)).toMatchObject({ tag: null, count: 2 });
  });

  it('draws only the newest notes and reports the rest as hidden', () => {
    const notes = Array.from({ length: 12 }, (_, index) => note(index, ['ایده']));
    const layout = buildKnowledgeMap(notes, 10);
    expect(layout.stars).toHaveLength(10);
    expect(layout.hidden).toBe(2);
    expect(buildKnowledgeMap([])).toEqual({ stars: [], clusters: [], hidden: 0 });
  });
});
