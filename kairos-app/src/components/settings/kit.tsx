import { useId, useRef, type KeyboardEvent, type ReactNode } from 'react';
import { Check, Minus, Plus, type PhosphorIcon } from '@/components/ui/icons';
import { NumericInput } from '@/components/ui/NumericInput';
import { settingRowId } from '@/features/settings/settingsIndex';
import { useDebouncedCallback, useSyncedDraft } from './hooks';
import { Switch, type SwitchProps } from './Switch';

/**
 * Settings kit — the only controls the settings room uses.
 *
 * One switch, one segmented choice, one stepper, one row and one section shell,
 * so every setting looks, sounds (to a screen reader) and saves the same way.
 * Geometry: every interactive target is at least 44×44 px; text is at least
 * 12 px. Colours come from tokens only, so the user's accent recolours it all.
 */

export type KitTone = 'neutral' | 'ok' | 'warn' | 'danger' | 'accent';

/* ---------------------------------------------------------------------------
   Category (R19): one purpose group, closed until the user opens it
   --------------------------------------------------------------------------- */

interface SettingsCategoryProps {
  /** Literal DOM id: the search and the tests address it. */
  id: string;
  icon: PhosphorIcon;
  title: string;
  /** The current values in one line, readable while the category is closed. */
  summary: ReactNode;
  /** Beside the title only when something needs the user (a stale backup, blocked reminders). */
  attention?: ReactNode;
  open: boolean;
  onToggle: (next: boolean) => void;
  /** True for a moment after this category saved something: the icon tile turns into a check. */
  saved?: boolean;
  /** `quiet` for the troubleshooting fold: the same behaviour with less visual weight. */
  tone?: 'default' | 'quiet';
  children: ReactNode;
}

/**
 * A settings category, closed by default (WAI-ARIA accordion pattern): the
 * heading holds one disclosure button whose name is its visible text — the
 * title first, then the attention pill and the summary — so speech input can
 * say the title (WCAG 2.5.3) and a screen reader hears the current state with
 * it. The region is named by the title alone. The panel is rendered only while
 * open, so the closed room stays short and cheap; edits still in flight are
 * flushed when a category closes (NumberTile, the name field).
 */
export function SettingsCategory({ id, icon: Icon, title, summary, attention, open, onToggle, saved = false, tone = 'default', children }: SettingsCategoryProps) {
  const titleId = `${id}-title`;
  const summaryId = `${id}-summary`;
  const panelId = `${id}-panel`;
  return (
    <section id={id} tabIndex={-1} aria-labelledby={titleId} className="flagship-panel settings-group kz-cat" data-open={open ? 'true' : 'false'} data-tone={tone}>
      <h2 className="kz-cat__heading">
        <button
          type="button"
          className="kz-cat__toggle"
          aria-expanded={open}
          aria-controls={panelId}
          onClick={() => onToggle(!open)}
        >
          <span className="kz-cat__icon" data-saved={saved || undefined} aria-hidden="true">
            {saved ? <Check size={19} weight="bold" /> : <Icon size={19} weight="duotone" />}
          </span>
          <span className="kz-cat__copy">
            {/* The spaces keep the words apart in the accessible name; flex and grid drop them from layout. */}
            <span className="kz-cat__title-line">
              <span id={titleId} className="kz-cat__title">{title}</span>
              {attention && <>{' '}<span className="kz-cat__attention">{attention}</span></>}
            </span>
            {' '}
            <span id={summaryId} className="kz-cat__summary">{summary}</span>
          </span>
          <span className="kz-cat__chevron" aria-hidden="true" />
        </button>
      </h2>
      <div id={panelId} className="kz-cat__panel" hidden={!open}>
        {open && children}
      </div>
    </section>
  );
}

/* ---------------------------------------------------------------------------
   Grouped list and rows
   --------------------------------------------------------------------------- */

export function SettingList({ label, footer, children }: { label?: string; footer?: ReactNode; children: ReactNode }) {
  const labelId = useId();
  return (
    <div className="kz-list-wrap">
      {label && <p id={labelId} className="kz-list__label">{label}</p>}
      <div className="kz-list" role={label ? 'group' : undefined} aria-labelledby={label ? labelId : undefined}>{children}</div>
      {footer && <p className="kz-list__footer">{footer}</p>}
    </div>
  );
}

interface SettingRowProps {
  /** SETTINGS_INDEX id: the row becomes the search landing point. */
  anchor?: string;
  icon?: PhosphorIcon;
  title: ReactNode;
  /** Status shown beside the title (keeps the hint full width). */
  badge?: ReactNode;
  hint?: ReactNode;
  hintId?: string;
  /** Trailing control: switch, button or status pill. */
  control?: ReactNode;
  /** Full-width content below the row's title line. */
  children?: ReactNode;
  /** Short inline notice under the hint (not an alert; never steals focus). */
  note?: ReactNode;
  noteTone?: KitTone;
  /** `stack` puts the control under the copy (wide controls). */
  layout?: 'inline' | 'stack';
}

export function SettingRow({ anchor, icon: Icon, title, badge, hint, hintId, control, children, note, noteTone = 'warn', layout = 'inline' }: SettingRowProps) {
  return (
    <div id={anchor ? settingRowId(anchor) : undefined} className="kz-row" data-layout={layout} data-setting-row={anchor}>
      <div className="kz-row__line">
        {Icon && <span className="kz-row__icon" aria-hidden="true"><Icon size={17} weight="duotone" /></span>}
        <div className="kz-row__copy">
          {badge ? (
            <span className="kz-row__title-line"><span className="kz-row__title">{title}</span>{badge}</span>
          ) : (
            <span className="kz-row__title">{title}</span>
          )}
          {hint && <span id={hintId} className="kz-row__hint">{hint}</span>}
          {note && <span className="kz-row__note" data-tone={noteTone}>{note}</span>}
        </div>
        {control && layout === 'inline' && <div className="kz-row__control">{control}</div>}
      </div>
      {control && layout === 'stack' && <div className="kz-row__stack">{control}</div>}
      {children && <div className="kz-row__body">{children}</div>}
    </div>
  );
}

/* ---------------------------------------------------------------------------
   Switch: lives in ./Switch so the Dashboard's sample-data card can use it
   without pulling this kit (and the settings search index) into its chunk.
   --------------------------------------------------------------------------- */

export { Switch };

interface SwitchRowProps extends Omit<SwitchProps, 'label' | 'describedBy'> {
  anchor?: string;
  icon?: PhosphorIcon;
  title: string;
  hint?: ReactNode;
  note?: ReactNode;
  noteTone?: KitTone;
}

/** A row whose whole meaning is one switch; the title is the switch's name. */
export function SwitchRow({ anchor, icon, title, hint, note, noteTone, ...control }: SwitchRowProps) {
  const hintId = useId();
  return (
    <SettingRow
      anchor={anchor}
      icon={icon}
      title={title}
      hint={hint}
      hintId={hintId}
      note={note}
      noteTone={noteTone}
      control={<Switch label={title} describedBy={hint ? hintId : undefined} {...control} />}
    />
  );
}

/* ---------------------------------------------------------------------------
   Segmented choice (radio group)
   --------------------------------------------------------------------------- */

export interface SegmentOption<T extends string> {
  id: T;
  label: string;
  hint?: string;
  icon?: PhosphorIcon;
}

interface SegmentedProps<T extends string> {
  label: string;
  options: readonly SegmentOption<T>[];
  value: T;
  onChange: (next: T) => void;
  /** Columns of the grid; defaults to the option count (max 4). */
  columns?: number;
  disabled?: boolean;
  /** Adds `data-<key>="<id>"` to each option (probes and styling hooks). */
  dataKey?: string;
}

/**
 * Exclusive choice with radio semantics: one tab stop, arrows move and select
 * (mirrored for right-to-left), Home/End jump to the ends.
 */
export function Segmented<T extends string>({ label, options, value, onChange, columns, disabled = false, dataKey }: SegmentedProps<T>) {
  const refs = useRef<Array<HTMLButtonElement | null>>([]);
  const current = Math.max(0, options.findIndex((option) => option.id === value));

  const move = (event: KeyboardEvent<HTMLDivElement>) => {
    const rtl = getComputedStyle(event.currentTarget).direction === 'rtl';
    const forward = rtl ? 'ArrowLeft' : 'ArrowRight';
    const back = rtl ? 'ArrowRight' : 'ArrowLeft';
    let next = -1;
    if (event.key === forward || event.key === 'ArrowDown') next = (current + 1) % options.length;
    else if (event.key === back || event.key === 'ArrowUp') next = (current - 1 + options.length) % options.length;
    else if (event.key === 'Home') next = 0;
    else if (event.key === 'End') next = options.length - 1;
    if (next < 0) return;
    event.preventDefault();
    onChange(options[next].id);
    refs.current[next]?.focus();
  };

  const cols = Math.min(columns ?? options.length, 4);
  return (
    <div
      role="radiogroup"
      aria-label={label}
      aria-disabled={disabled || undefined}
      className="kz-seg"
      data-cols={cols}
      data-rich={options.some((option) => option.hint) ? 'true' : undefined}
      onKeyDown={disabled ? undefined : move}
    >
      {options.map((option, index) => {
        const active = option.id === value;
        const Icon = option.icon;
        const data = dataKey ? { [`data-${dataKey}`]: option.id } : {};
        return (
          <button
            key={option.id}
            ref={(node) => { refs.current[index] = node; }}
            type="button"
            role="radio"
            aria-checked={active}
            tabIndex={index === current ? 0 : -1}
            disabled={disabled}
            onClick={() => { if (!active) onChange(option.id); }}
            className="kz-seg__option"
            {...data}
          >
            {Icon && <Icon size={17} weight={active ? 'fill' : 'duotone'} aria-hidden="true" className="kz-seg__icon" />}
            <span className="kz-seg__label">{option.label}</span>
            {option.hint && <span className="kz-seg__hint">{option.hint}</span>}
          </button>
        );
      })}
    </div>
  );
}

/* ---------------------------------------------------------------------------
   Stepper
   --------------------------------------------------------------------------- */

interface StepperProps {
  /** Exact accessible name of the number field. */
  label: string;
  value: number;
  min: number;
  max: number;
  step?: number;
  fallback?: number;
  onChange: (next: number) => void;
  disabled?: boolean;
  /** Unit, read with the allowed range (the tile shows it visibly). */
  unit?: string;
}

export function Stepper({ label, value, min, max, step = 1, fallback, onChange, disabled = false, unit }: StepperProps) {
  const rangeId = useId();
  const clamp = (next: number) => Math.max(min, Math.min(max, next));
  // Snap to the step grid when stepping from an off-grid typed value (47 → 50, not 52).
  const up = () => onChange(clamp(Math.floor(value / step) * step + step));
  const down = () => onChange(clamp(Math.ceil(value / step) * step - step));
  return (
    <div className="kz-stepper" data-disabled={disabled || undefined}>
      <button type="button" className="kz-stepper__btn" aria-label={`افزایش ${label}`} disabled={disabled || value >= max} onClick={up}>
        <Plus size={16} weight="bold" aria-hidden="true" />
      </button>
      <NumericInput
        ariaLabel={label}
        describedBy={rangeId}
        min={min}
        max={max}
        fallback={fallback}
        value={value}
        onChange={onChange}
        disabled={disabled}
        className="kz-stepper__input num-geo"
      />
      <button type="button" className="kz-stepper__btn" aria-label={`کاهش ${label}`} disabled={disabled || value <= min} onClick={down}>
        <Minus size={16} weight="bold" aria-hidden="true" />
      </button>
      <span id={rangeId} className="sr-only">{`از ${min.toLocaleString('fa-IR')} تا ${max.toLocaleString('fa-IR')}${unit ? ` ${unit}` : ''}`}</span>
    </div>
  );
}

/* ---------------------------------------------------------------------------
   Number tiles
   --------------------------------------------------------------------------- */

interface NumberTileProps extends Omit<StepperProps, 'onChange' | 'value'> {
  /** SETTINGS_INDEX id when the tile is itself a search landing point. */
  anchor?: string;
  /** Visible label; the stepper's accessible name must contain it. */
  title: string;
  /** Stored value. */
  value: number;
  /** Called with a clamped value once the user pauses (and on leaving the room). */
  onCommit: (value: number) => void;
  /** Pause before a commit, in ms. */
  delay?: number;
}

/**
 * A labelled stepper that saves itself: edits are local and instant, the store
 * is written once the user pauses, and an edit made just before leaving the
 * room is still saved (the pending commit is flushed on unmount).
 */
export function NumberTile({ anchor, title, unit, value, onCommit, delay = 450, min, max, ...stepper }: NumberTileProps) {
  const [draft, setDraft] = useSyncedDraft(value);
  const commit = useDebouncedCallback(onCommit, delay);
  return (
    <div id={anchor ? settingRowId(anchor) : undefined} data-setting-row={anchor} className="kz-tile">
      <span className="kz-tile__head" aria-hidden="true">
        <span className="kz-tile__label">{title}</span>
        {unit && <span className="kz-tile__unit">{unit}</span>}
      </span>
      <Stepper
        {...stepper}
        min={min}
        max={max}
        unit={unit}
        value={draft}
        onChange={(next) => {
          setDraft(next);
          commit(Math.max(min, Math.min(max, next)));
        }}
      />
    </div>
  );
}

/* ---------------------------------------------------------------------------
   Small pieces
   --------------------------------------------------------------------------- */

export function StatusPill({ tone = 'neutral', children }: { tone?: KitTone; children: ReactNode }) {
  return <span className="kz-pill" data-tone={tone}>{children}</span>;
}

/** Collapsed detail text: the page stays scannable, the fine print stays one tap away. */
export function MoreInfo({ summary, children }: { summary: string; children: ReactNode }) {
  return (
    <details className="kz-more">
      <summary>{summary}</summary>
      <div className="kz-more__body">{children}</div>
    </details>
  );
}
