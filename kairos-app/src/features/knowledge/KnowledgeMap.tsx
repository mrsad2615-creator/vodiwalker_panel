import { useMemo, type CSSProperties } from 'react';
import type { KnowledgeNote } from '@/types/domain';
import { Numeric } from '@/components/ui/Numeric';
import { Graph } from '@/components/ui/icons';
import { buildKnowledgeMap, MAP_H, MAP_W } from './knowledgeMap';

interface KnowledgeMapProps {
  notes: KnowledgeNote[];
  selectedId: string | null;
  onOpen: (note: KnowledgeNote) => void;
}

const pct = (value: number, total: number) => `${Math.round((value / total) * 10000) / 100}%`;

/**
 * The vault as a sky: one star per note, constellations by shared tag. Stars are
 * real buttons (named after the note), so the map is a second way to navigate,
 * not decoration. The list view stays the primary, linear interface.
 */
export function KnowledgeMap({ notes, selectedId, onOpen }: KnowledgeMapProps) {
  const layout = useMemo(() => buildKnowledgeMap(notes), [notes]);
  const byId = useMemo(() => new Map(notes.map((note) => [note.id, note])), [notes]);

  return (
    <section className="flagship-panel vault-map" aria-label="نقشهٔ دانش">
      <div className="flagship-panel__head">
        <span className="flagship-panel__icon" aria-hidden="true"><Graph size={19} weight="duotone" /></span>
        <div className="flagship-panel__heading">
          <h2 className="flagship-panel__title">نقشهٔ دانش</h2>
          <p className="flagship-panel__meta">هر ستاره یک یادداشت است؛ یادداشت‌های هم‌برچسب یک صورت فلکی می‌سازند.</p>
        </div>
      </div>
      <div className="vault-map__board" style={{ aspectRatio: `${MAP_W} / ${MAP_H}` }}>
        <svg className="vault-map__sky" viewBox={`0 0 ${MAP_W} ${MAP_H}`} aria-hidden="true" focusable="false">
          <ellipse className="vault-map__orbit" cx={MAP_W / 2} cy={MAP_H / 2} rx="128" ry="92" />
          <ellipse className="vault-map__orbit vault-map__orbit--inner" cx={MAP_W / 2} cy={MAP_H / 2} rx="74" ry="53" />
          <circle className="vault-map__heart" cx={MAP_W / 2} cy={MAP_H / 2} r="3.2" />
          {layout.clusters.map((cluster, index) => cluster.path && (
            <path key={`${cluster.tag ?? 'untagged'}-${index}`} className="vault-map__line" d={cluster.path} pathLength={1} style={{ animationDelay: `${0.2 + index * 0.12}s` }} />
          ))}
        </svg>
        {layout.clusters.map((cluster, index) => (
          <span
            key={`label-${cluster.tag ?? 'untagged'}-${index}`}
            className="vault-map__cluster"
            data-untagged={cluster.tag === null}
            style={{ left: pct(Math.min(MAP_W - 34, Math.max(34, cluster.x)), MAP_W), top: pct(Math.min(MAP_H - 12, Math.max(12, cluster.y)), MAP_H) }}
            aria-hidden="true"
          >
            {cluster.tag === null ? 'بی‌برچسب' : `#${cluster.tag}`}
            <Numeric value={cluster.count} className="vault-map__cluster-count" />
          </span>
        ))}
        {layout.stars.map((star) => {
          const note = byId.get(star.id);
          if (!note) return null;
          return (
            <button
              key={star.id}
              type="button"
              className="vault-map__star"
              data-pinned={star.pinned}
              data-selected={star.id === selectedId}
              style={{ left: pct(star.x, MAP_W), top: pct(star.y, MAP_H), '--star-size': `${star.size}px`, '--star-delay': `${star.delay}s` } as CSSProperties}
              aria-label={`باز کردن ${star.title}`}
              onClick={() => onOpen(note)}
            >
              <span className="vault-map__dot" aria-hidden="true" />
            </button>
          );
        })}
      </div>
      <ul className="vault-map__legend" aria-label="راهنمای نقشه">
        <li><span className="vault-map__key" aria-hidden="true" />یادداشت</li>
        <li><span className="vault-map__key vault-map__key--pinned" aria-hidden="true" />سنجاق‌شده</li>
        <li><span className="vault-map__key vault-map__key--line" aria-hidden="true" />برچسب مشترک</li>
        {layout.hidden > 0 && <li className="vault-map__more"><Numeric value={layout.hidden} /> یادداشت قدیمی‌تر فقط در فهرست</li>}
      </ul>
    </section>
  );
}
