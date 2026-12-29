import type { CSSProperties, ReactNode } from 'react';
import type { PhosphorIcon } from '@/components/ui/icons';
import type { NavTab } from '@/types/domain';

/** Every room opens with one flagship hero. */
export type FlagshipSection = NavTab;

export interface FlagshipStat {
  label: string;
  value: ReactNode;
  /** `accent` highlights the one number that matters most in the room. */
  tone?: 'default' | 'accent';
}

interface FlagshipHeroProps {
  section: FlagshipSection;
  /** The room emblem. An abstract icon, not a character or mascot. */
  icon: PhosphorIcon;
  /** Uppercase Latin voice of the room. */
  eyebrow: string;
  title: ReactNode;
  meta?: ReactNode;
  /** Short trust/status pill next to the eyebrow (for example «محلی و خصوصی»). */
  badge?: ReactNode;
  /** Trailing control(s): one primary icon button keeps the hero compact. */
  action?: ReactNode;
  /** Two to four real numbers from local data. Never decorative placeholders. */
  stats?: FlagshipStat[];
  /**
   * The room's animated, data-driven artwork (see components/scenes). When set,
   * the numbers and the art share one instrument stage: numbers first (read
   * first in RTL), art beside them, so text never sits on top of graphics.
   */
  scene?: ReactNode;
  /** Section-specific command surface (search, mission strip, jump links…). */
  children?: ReactNode;
  className?: string;
}

/**
 * FlagshipHero is the shared opening surface of the flagship rooms.
 *
 * One rhythm for every upgraded section: emblem, eyebrow, title, one line of
 * context, an instrument stage (real numbers beside the room's living scene),
 * then the room's own command surface. Rooms are told apart by composition (the
 * scene's motif and motion) and by their decorative signature hue: the art,
 * glows and seams take the room's signature (signature.css), while every
 * control inside the hero keeps the user's single accent.
 */
export function FlagshipHero({
  section,
  icon: Icon,
  eyebrow,
  title,
  meta,
  badge,
  action,
  stats,
  scene,
  children,
  className = '',
}: FlagshipHeroProps) {
  const statList = stats && stats.length > 0 ? (
    <dl className="flagship-hero__stats" data-count={stats.length} style={{ '--fh-cols': stats.length } as CSSProperties}>
      {stats.map((stat) => (
        <div key={stat.label} className="flagship-hero__stat" data-tone={stat.tone ?? 'default'}>
          <dt>{stat.label}</dt>
          <dd>{stat.value}</dd>
        </div>
      ))}
    </dl>
  ) : null;
  return (
    <header className={`flagship-hero ${className}`} data-flagship={section} data-has-scene={scene ? 'true' : undefined}>
      {!scene && <Icon aria-hidden="true" className="flagship-hero__watermark" size={176} weight="thin" />}
      <div className="flagship-hero__top">
        <span className="flagship-hero__emblem" aria-hidden="true">
          <span className="flagship-hero__orbit" />
          <Icon size={24} weight="duotone" />
        </span>
        <div className="flagship-hero__copy">
          <div className="flagship-hero__eyebrow-row">
            <span className="eyebrow flagship-hero__eyebrow">{eyebrow}</span>
            {badge && <span className="flagship-hero__badge">{badge}</span>}
          </div>
          <h1 className="flagship-hero__title">{title}</h1>
        </div>
        {action && <div className="flagship-hero__action">{action}</div>}
      </div>
      {meta && <p className="flagship-hero__meta">{meta}</p>}
      {scene ? (
        <div className="flagship-stage" data-has-stats={statList ? 'true' : 'false'}>
          {statList}
          <div className="flagship-stage__art">{scene}</div>
        </div>
      ) : statList}
      {children && <div className="flagship-hero__body">{children}</div>}
    </header>
  );
}
