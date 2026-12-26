import { useCallback, useEffect, useId, useMemo, useRef, useState, type CSSProperties, type KeyboardEvent, type PointerEvent } from 'react';
import { useReducedMotion } from 'framer-motion';
import type { Goal, Habit, HabitLog } from '@/types/domain';
import {
  beadAngle, buildHabitField, chipStateText, clampPercent, DAY_STATE_LABEL, FIELD_RANGES, orbitRadius, scheduleText, todayProgressText,
  type HabitFieldData, type HabitFieldRange, type HabitOrbit,
} from '@/lib/habitField';
import { CATEGORY_META } from '@/lib/format';
import { formatJalaaliShort, getPersianWeekdayIndex, PERSIAN_WEEKDAYS_FULL } from '@/lib/date';
import { fa, faPercent } from '@/lib/persianDigits';
import { useMotionLevel } from '@/lib/useAppearance';
import { useSceneLive } from '@/components/scenes/RoomScene';
import { Check, Minus, Plus, RotateCcw, X } from '@/components/ui/icons';
import { hueOf, oklchLinear, wrapHue } from '@/components/gl/palette';
import { createHabitFieldRenderer, type BeadKind, type HabitFieldPalette, type HabitFieldRenderer } from '@/components/gl/habitFieldRenderer';
import { afterNextPaint, attachHostedRenderer, releaseRenderer } from '@/components/gl/glKeeper';
import { liveEffectsEnabled } from '@/lib/liveEffects';
// One empty list for every render: a fresh [] default would rebuild the field
// (and re-upload it to the GPU) on each render of a caller that passes no goals.
const NO_GOALS: Goal[] = [];


export { selectOrbitHabits, type HabitPulse } from '@/lib/habitField';

/**
 * «میدان ریتم عادت‌ها»: each habit an orbit around the day, in real 3D (R23).
 *
 * «امروز» lights each orbit as far as today really got (partial stays
 * partial; weekly targets show the week) around a core that counts today's
 * scheduled habits done. «۱۴ روز» and «۳۰ روز» put one bead per day on every
 * orbit, so done, partial, missed, unlogged and rest days read apart. Tap an
 * orbit (or its chip) for the habit's card and today's log controls — the same
 * conflict-safe handler the day command uses; a past day opens the day command.
 * Real WebGL where available, the same picture as SVG where not, and a table
 * for screen readers. Frames run only while something moves; nothing loops.
 */

export type HabitDayAction = 'completed' | 'step_up' | 'step_down' | 'missed' | 'unlogged';

export interface HabitConstellationProps {
  /** Active habits. */
  habits: Habit[];
  logs: HabitLog[];
  goals?: Goal[];
  todayKey: string;
  accent?: string;
  /** Opens the habit's full detail view. */
  onSelect: (habitId: string) => void;
  /** The room's conflict-safe day handler (HabitsPage.handleSetDayHabit). */
  onSetDay?: (habit: Habit, dateKey: string, action: HabitDayAction) => void | Promise<void>;
  /** Opens the day command for a date. */
  onPickDate?: (dateKey: string) => void;
}

const RANGE_KEY = 'kairos.habitField.range';
const RANGES: HabitFieldRange[] = ['today', 'd14', 'd30'];

function readRange(): HabitFieldRange {
  try {
    const value = localStorage.getItem(RANGE_KEY);
    return value === 'today' || value === 'd14' || value === 'd30' ? value : 'today';
  } catch {
    return 'today';
  }
}

/** Orbit hues: spread by the golden angle from Home's habit hue, one fixed legible lightness. */
export function orbitHue(accentHue: number, index: number): number {
  return wrapHue(accentHue + 140 + index * 137.508);
}

function dayLabel(dateKey: string, todayKey: string): string {
  if (dateKey === todayKey) return 'امروز';
  return `${PERSIAN_WEEKDAYS_FULL[getPersianWeekdayIndex(dateKey)]} ${fa(formatJalaaliShort(dateKey))}`;
}

function beadKind(state: HabitOrbit['days'][number]['state']): BeadKind {
  if (state === 'done' || state === 'partial' || state === 'missed' || state === 'unlogged' || state === 'open' || state === 'rest') return state;
  return 'none';
}

function consistencyLabel(range: HabitFieldRange): string {
  return range === 'd30' ? 'پایداری ۳۰ روز' : 'پایداری ۱۴ روز';
}

export function HabitConstellation(props: HabitConstellationProps) {
  // The room mounts this before its habits load: the field (and its canvas) mounts only once
  // there is something to draw, so the renderer is created with a canvas in place.
  if (props.habits.length === 0) return <EmptyHabitField />;
  return <HabitFieldPanel {...props} />;
}

function EmptyHabitField() {
  const uid = useId().replace(/[^a-zA-Z0-9_-]/g, '');
  return (
    <section className="hf flagship-panel" aria-labelledby={`${uid}-title`} data-empty="true">
      <div className="hf__head">
        <h2 id={`${uid}-title`} className="hf__title">میدان ریتم عادت‌ها</h2>
      </div>
      <p className="hf__empty">هنوز عادتی در میدان نیست؛ یک عادت کوچک می‌تواند آغاز ریتم تازه باشد.</p>
    </section>
  );
}

function HabitFieldPanel({ habits, logs, goals = NO_GOALS, todayKey, accent, onSelect, onSetDay, onPickDate }: HabitConstellationProps) {
  const uid = useId().replace(/[^a-zA-Z0-9_-]/g, '');
  const [range, setRange] = useState<HabitFieldRange>(readRange);
  const [pickedId, setSelectedId] = useState<string | null>(null);
  const [pickedDay, setSelectedDay] = useState<number | null>(null);
  // R28: no live effects → the static SVG picture, no WebGL context at all.
  const [glState, setGlState] = useState<'pending' | 'webgl' | 'svg'>(() => (liveEffectsEnabled() ? 'pending' : 'svg'));
  const [attached, setAttached] = useState(0);
  const [orbited, setOrbited] = useState(false);
  const [announcement, setAnnouncement] = useState('');
  // The canvas lives in this host, created by glKeeper, so it can move to the next mount of the scene.
  const canvasHostRef = useRef<HTMLDivElement>(null);
  const viewportRef = useRef<HTMLDivElement>(null);
  const tipRef = useRef<HTMLDivElement>(null);
  const coreRef = useRef<HTMLDivElement>(null);
  const rendererRef = useRef<HabitFieldRenderer | null>(null);
  const live = useSceneLive(viewportRef);
  const motionLevel = useMotionLevel();
  const systemReduced = useReducedMotion();
  const reduced = motionLevel === 'standard' || systemReduced === true;
  // Read when a renderer is built (after the first paint): its buffer is sized for this setting once.
  const reducedRef = useRef(reduced);
  useEffect(() => {
    reducedRef.current = reduced;
  }, [reduced]);

  const field = useMemo<HabitFieldData>(() => buildHabitField(habits, logs, todayKey, range), [habits, logs, todayKey, range]);
  const hue = useMemo(() => hueOf(accent), [accent]);
  const beadsMode = range !== 'today';
  // Derived, not synced: a habit that left the field (archived, deleted) takes its card with
  // it, because a stale id or day simply selects nothing.
  const selected = pickedId ? field.orbits.find((orbit) => orbit.habit.id === pickedId) ?? null : null;
  const selectedDay = selected ? pickedDay : null;
  const selectedIndex = selected ? field.orbits.indexOf(selected) : -1;
  const day = beadsMode && selected && selectedDay !== null ? selected.days[selectedDay] ?? null : null;


  const palette = useMemo<HabitFieldPalette>(() => ({
    core: oklchLinear(0.94, 0.05, hue + 140),
    danger: oklchLinear(0.66, 0.2, 28),
    idle: oklchLinear(0.72, 0.02, hue),
    floor: oklchLinear(0.5, 0.08, hue + 140),
  }), [hue]);

  const coreShare = beadsMode ? field.window.share ?? 0 : field.today.scheduled ? field.today.done / field.today.scheduled : 0;

  const selectionRef = useRef<{ id: string | null; day: number | null }>({ id: null, day: null });
  useEffect(() => {
    selectionRef.current = { id: selected ? selected.habit.id : null, day: beadsMode ? selectedDay : null };
  }, [selected, selectedDay, beadsMode]);

  const placeOverlays = useCallback(() => {
    const renderer = rendererRef.current;
    if (!renderer) return;
    const core = coreRef.current;
    if (core) {
      const point = renderer.project({ core: true });
      if (point) {
        core.style.opacity = '';
        core.style.transform = `translate(${Math.round(point.x)}px, ${Math.round(point.y)}px) translate(-50%, -50%)`;
        // The label may use most of the innermost orbit's width and wraps (balanced) inside it.
        const room = renderer.coreRoom();
        const value = room ? `${Math.max(64, Math.round(room * 0.84))}px` : '';
        if (core.style.getPropertyValue('--hf-core-room') !== value) core.style.setProperty('--hf-core-room', value);
      } else core.style.opacity = '0';
    }
    const tip = tipRef.current;
    if (!tip) return;
    const { id, day: d } = selectionRef.current;
    const point = id ? renderer.project({ id, day: d ?? undefined }) : null;
    if (!point) {
      tip.style.opacity = '0';
      return;
    }
    tip.style.opacity = '1';
    tip.style.transform = `translate(${Math.round(point.x)}px, ${Math.round(point.y)}px) translate(-50%, calc(-100% - 8px))`;
  }, []);

  useEffect(() => {
    const host = canvasHostRef.current;
    if (!host || !liveEffectsEnabled()) return undefined;
    let renderer: HabitFieldRenderer | null = null;
    let canvas: HTMLCanvasElement | null = null;
    let observer: ResizeObserver | null = null;
    // Built after the room has painted (glKeeper.afterNextPaint): a tap paints at
    // once. Handed back when the room was only hidden: no new context per visit.
    const cancel = afterNextPaint(() => {
      try {
        const callbacks = { onLost: () => setGlState('svg'), onFrame: placeOverlays };
        // R26: a hidden room gets its parked renderer back; a room mounted again after it was
        // evicted gets its scene's spare (same context, no shader compile); otherwise a new one.
        const hosted = attachHostedRenderer(host, 'habit-field', 'hf__gl', (target) => createHabitFieldRenderer(target, { ...callbacks, reducedMotion: reducedRef.current }));
        canvas = hosted.canvas;
        renderer = hosted.renderer;
        if (hosted.adopted) renderer?.rebind(callbacks);
      } catch {
        renderer = null;
      }
      rendererRef.current = renderer;
      setGlState(renderer ? 'webgl' : 'svg');
      // Every attach (first build or a room shown again) re-feeds the renderer below.
      setAttached((count) => count + 1);
      const attachedRenderer = renderer;
      const observed = canvas;
      if (attachedRenderer && observed && typeof ResizeObserver !== 'undefined') {
        observer = new ResizeObserver((entries) => {
          // The entry carries the new size: no layout read in the callback.
          const box = entries[entries.length - 1]?.contentRect;
          attachedRenderer.resize(box ? { width: box.width, height: box.height } : undefined);
        });
        observer.observe(observed);
      }
    });
    return () => {
      cancel();
      observer?.disconnect();
      if (canvas) releaseRenderer(canvas, renderer);
      rendererRef.current = null;
    };
  }, [placeOverlays]);

  useEffect(() => {
    if (glState !== 'svg' || !coreRef.current) return;
    coreRef.current.style.transform = '';
    coreRef.current.style.opacity = '';
  }, [glState]);

  useEffect(() => {
    rendererRef.current?.setReducedMotion(reduced);
  }, [reduced, glState, attached]);

  useEffect(() => {
    rendererRef.current?.setVisible(live);
  }, [live, glState, attached]);

  useEffect(() => {
    const renderer = rendererRef.current;
    if (!renderer || glState !== 'webgl') return;
    renderer.update({
      mode: beadsMode ? 'beads' : 'today',
      orbits: field.orbits.map((orbit, index) => {
        const h = orbitHue(hue, index);
        return {
          id: orbit.habit.id,
          color: oklchLinear(0.8, 0.12, h),
          arc: orbit.today.arc,
          missedToday: orbit.today.state === 'missed',
          resting: !orbit.today.scheduled,
          beads: orbit.days.map((d) => ({ kind: beadKind(d.state), ratio: d.ratio })),
        };
      }),
      coreShare,
      selectedId: selected ? selected.habit.id : null,
      selectedDay: beadsMode ? selectedDay : null,
      palette,
    });
    placeOverlays();
  }, [field, beadsMode, hue, coreShare, selected, selectedDay, palette, glState, attached, placeOverlays]);

  // ── Selection ──────────────────────────────────────────────────────────
  const selectHabit = (id: string | null, dayIndex: number | null = null) => {
    const orbit = id ? field.orbits.find((row) => row.habit.id === id) : undefined;
    if (!orbit) {
      setSelectedId(null);
      setSelectedDay(null);
      return;
    }
    setSelectedId(orbit.habit.id);
    const dIndex = beadsMode && dayIndex !== null && orbit.days[dayIndex] ? dayIndex : null;
    setSelectedDay(dIndex);
    if (dIndex !== null) {
      const d = orbit.days[dIndex];
      setAnnouncement(`${orbit.habit.name}، ${dayLabel(d.dateKey, todayKey)}: ${DAY_STATE_LABEL[d.state]}`);
    } else {
      setAnnouncement(`${orbit.habit.name}، امروز: ${todayProgressText(orbit)}`);
    }
  };

  const chooseRange = (next: HabitFieldRange) => {
    if (next === range) return;
    setRange(next);
    setSelectedDay(null);
    try { localStorage.setItem(RANGE_KEY, next); } catch { /* private mode: the choice lasts this visit */ }
  };

  const drag = useRef<{ id: number; x: number; y: number; moved: boolean } | null>(null);
  const onPointerDown = (event: PointerEvent<HTMLDivElement>) => {
    if (event.button !== 0) return;
    drag.current = { id: event.pointerId, x: event.clientX, y: event.clientY, moved: false };
  };
  const onPointerMove = (event: PointerEvent<HTMLDivElement>) => {
    const state = drag.current;
    if (!state || state.id !== event.pointerId) return;
    const dx = event.clientX - state.x;
    const dy = event.clientY - state.y;
    if (!state.moved && Math.hypot(dx, dy) < 6) return;
    if (!state.moved) {
      state.moved = true;
      try { event.currentTarget.setPointerCapture(event.pointerId); } catch { /* capture is a nicety */ }
    }
    state.x = event.clientX;
    state.y = event.clientY;
    if (rendererRef.current && glState === 'webgl') {
      rendererRef.current.orbit(dx, dy);
      setOrbited(true);
    }
  };
  const onPointerUp = (event: PointerEvent<HTMLDivElement>) => {
    const state = drag.current;
    drag.current = null;
    if (!state || state.moved) return;
    const pickFromPicture = (): { id?: string; day?: number; core?: boolean } | null => {
      const node = (event.target as Element).closest?.('[data-day-index], [data-habit-id]');
      const id = node?.closest('[data-habit-id]')?.getAttribute('data-habit-id') ?? undefined;
      const dayAttr = node?.getAttribute('data-day-index');
      return id ? { id, day: dayAttr != null ? Number(dayAttr) : undefined } : null;
    };
    const pick = glState === 'webgl' ? rendererRef.current?.pick(event.clientX, event.clientY) ?? null : pickFromPicture();
    if (!pick || pick.core || !pick.id) {
      selectHabit(null);
      return;
    }
    if (selected?.habit.id === pick.id && (!beadsMode || pick.day === undefined || pick.day === selectedDay)) {
      selectHabit(null);
      return;
    }
    selectHabit(pick.id, pick.day ?? null);
  };

  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    const n = field.orbits.length;
    if (!n) return;
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      const next = selectedIndex === -1 ? 0 : (selectedIndex + (event.key === 'ArrowDown' ? 1 : n - 1)) % n;
      selectHabit(field.orbits[next].habit.id, beadsMode ? selectedDay : null);
      return;
    }
    if (beadsMode && ['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) {
      event.preventDefault();
      const orbit = selected ?? field.orbits[0];
      const last = orbit.days.length - 1;
      const current = selectedDay ?? last;
      // RTL: leftwards is forward in time (as on Home's stage).
      const moves: Record<string, number> = { ArrowLeft: current + 1, ArrowRight: current - 1, Home: 0, End: last };
      const target = selectedDay === null && (event.key === 'ArrowLeft' || event.key === 'ArrowRight') ? last : moves[event.key];
      selectHabit(orbit.habit.id, Math.max(0, Math.min(last, target)));
      return;
    }
    if (event.key === 'Escape') {
      if (selectedDay !== null) setSelectedDay(null);
      else selectHabit(null);
    }
  };

  const resetView = () => {
    rendererRef.current?.resetOrbit();
    setOrbited(false);
  };

  const coreBig = beadsMode
    ? field.window.share === null ? '—' : `${faPercent(field.window.share)}٪`
    : field.today.scheduled ? `${fa(field.today.done)} از ${fa(field.today.scheduled)}` : '—';
  const coreSmall = beadsMode ? consistencyLabel(range) : field.today.scheduled ? 'امروز انجام شد' : 'امروز برنامه‌ای نیست';
  const totals = field.orbits.reduce((sum, orbit) => ({
    done: sum.done + orbit.counts.done,
    partial: sum.partial + orbit.counts.partial,
    missed: sum.missed + orbit.counts.missed,
    unlogged: sum.unlogged + orbit.counts.unlogged,
  }), { done: 0, partial: 0, missed: 0, unlogged: 0 });
  const tipText = selected ? (day ? `${dayLabel(day.dateKey, todayKey)}: ${DAY_STATE_LABEL[day.state]}` : selected.habit.name) : '';

  return (
    <section className="hf flagship-panel" aria-labelledby={`${uid}-title`} data-renderer={glState} data-range={range}>
      <div className="hf__head">
        <h2 id={`${uid}-title`} className="hf__title">میدان ریتم عادت‌ها</h2>
        <div className="hf__ranges" role="group" aria-label="بازهٔ میدان">
          {RANGES.map((value) => (
            <button key={value} type="button" className="hf-chip" aria-pressed={range === value} onClick={() => chooseRange(value)}>
              {FIELD_RANGES[value].label}
            </button>
          ))}
        </div>
      </div>

      <div
        ref={viewportRef}
        className="hf__viewport"
        data-live={live ? 'true' : 'false'}
        tabIndex={0}
        role="group"
        aria-roledescription="میدان سه‌بعدی"
        aria-label={beadsMode
          ? `${FIELD_RANGES[range].label} اخیر، هر عادت یک مدار؛ با بالا و پایین عادت و با چپ و راست روز را انتخاب کن`
          : 'مدارهای امروز، هر عادت یک مدار؛ با کلیدهای بالا و پایین عادت را انتخاب کن'}
        aria-describedby={`${uid}-status`}
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={onPointerUp}
        onPointerCancel={() => { drag.current = null; }}
        onKeyDown={onKeyDown}
      >
        <div ref={canvasHostRef} className="hf__canvas" aria-hidden="true" hidden={glState === 'svg'} />
        {glState === 'svg' && <HabitFieldFallback field={field} hue={hue} selectedId={selected ? selected.habit.id : null} selectedDay={beadsMode ? selectedDay : null} />}
        <div ref={coreRef} className="hf__core" aria-hidden="true" hidden={glState === 'pending'}>
          <b>{coreBig}</b>
          <span>{coreSmall}</span>
        </div>
        <div ref={tipRef} className="hf__tip" aria-hidden="true" hidden={glState !== 'webgl' || !tipText}>{tipText}</div>
        {orbited && glState === 'webgl' && (
          <button type="button" className="hf__reset" onClick={resetView} onPointerDown={(event) => event.stopPropagation()} onPointerUp={(event) => event.stopPropagation()}>
            <RotateCcw size={16} aria-hidden="true" />
            <span>زاویهٔ اول</span>
          </button>
        )}
      </div>

      {beadsMode && (
        <ul className="hf__key" aria-label="راهنمای مهره‌ها">
          <li><i data-key="done" aria-hidden="true" />{DAY_STATE_LABEL.done}</li>
          <li><i data-key="partial" aria-hidden="true" />{DAY_STATE_LABEL.partial}</li>
          <li><i data-key="missed" aria-hidden="true" />{DAY_STATE_LABEL.missed}</li>
          <li><i data-key="unlogged" aria-hidden="true" />{DAY_STATE_LABEL.unlogged}</li>
          <li><i data-key="rest" aria-hidden="true" />استراحت</li>
        </ul>
      )}

      <div className="hf__legend" role="group" aria-label="عادت‌های میدان">
        {field.orbits.map((orbit, index) => (
          <button
            key={orbit.habit.id}
            type="button"
            className="hf-legend"
            data-state={orbit.today.week ? 'week' : orbit.today.state}
            aria-pressed={selected?.habit.id === orbit.habit.id}
            onClick={() => selectHabit(selected?.habit.id === orbit.habit.id ? null : orbit.habit.id)}
            style={{ '--hf-c': `oklch(0.8 0.12 ${orbitHue(hue, index).toFixed(1)})` } as CSSProperties}
          >
            <span className="hf-legend__dot" aria-hidden="true" />
            <span className="hf-legend__name">{orbit.habit.name}</span>
            <span className="hf-legend__state">{chipStateText(orbit)}</span>
            <span className="sr-only">، زنجیره {fa(orbit.currentStreak)} روز، {consistencyLabel(range)} {fa(clampPercent(orbit.consistency * 100))} درصد</span>
          </button>
        ))}
      </div>
      {field.total > field.orbits.length && (
        <p className="hf__note">{fa(field.orbits.length)} عادت از {fa(field.total)} عادت فعال روی میدان است: آن‌هایی که بیشتر به توجه نیاز دارند و زنجیره‌هایی که ارزش نگه‌داشتن دارند.</p>
      )}

      <div className="hf__detail">
        {selected ? (
          <HabitCard
            uid={uid}
            orbit={selected}
            index={selectedIndex}
            hue={hue}
            range={range}
            day={day}
            goals={goals}
            todayKey={todayKey}
            onClose={() => selectHabit(null)}
            onSelect={onSelect}
            onSetDay={onSetDay}
            onPickDate={onPickDate}
          />
        ) : (
          <p className="hf__summary">
            {beadsMode
              ? `مهره‌های ${FIELD_RANGES[range].label} اخیر روی این مدارها: انجام شد ${fa(totals.done)}، نیمه ${fa(totals.partial)}، انجام نشد ${fa(totals.missed)}، ثبت نشده ${fa(totals.unlogged)}.`
              : field.today.scheduled
                ? `امروز ${fa(field.today.done)} از ${fa(field.today.scheduled)} عادت برنامه‌دار انجام شده است.`
                : 'امروز عادت روزانه‌ای برنامه ندارد.'}
            {' '}یک مدار یا یکی از عادت‌ها را برای جزئیات و ثبت امروز انتخاب کن.
          </p>
        )}
      </div>

      <p id={`${uid}-status`} className="sr-only" aria-live="polite">{announcement}</p>

      <table className="sr-only">
        <caption>میدان ریتم عادت‌ها، {FIELD_RANGES[range].label}</caption>
        <thead>
          <tr>
            <th scope="col">عادت</th>
            <th scope="col">امروز</th>
            <th scope="col">زنجیره</th>
            <th scope="col">{consistencyLabel(range)}</th>
            {beadsMode && <><th scope="col">{DAY_STATE_LABEL.done}</th><th scope="col">{DAY_STATE_LABEL.partial}</th><th scope="col">{DAY_STATE_LABEL.missed}</th><th scope="col">{DAY_STATE_LABEL.unlogged}</th></>}
          </tr>
        </thead>
        <tbody>
          {field.orbits.map((orbit) => (
            <tr key={orbit.habit.id}>
              <th scope="row">{orbit.habit.name}</th>
              <td>{todayProgressText(orbit)}</td>
              <td>{fa(orbit.currentStreak)} روز</td>
              <td>{orbit.judged ? `${fa(orbit.completed)} از ${fa(orbit.judged)}` : '—'}</td>
              {beadsMode && <><td>{fa(orbit.counts.done)}</td><td>{fa(orbit.counts.partial)}</td><td>{fa(orbit.counts.missed)}</td><td>{fa(orbit.counts.unlogged)}</td></>}
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

interface HabitCardProps {
  uid: string;
  orbit: HabitOrbit;
  index: number;
  hue: number;
  range: HabitFieldRange;
  day: HabitOrbit['days'][number] | null;
  goals: Goal[];
  todayKey: string;
  onClose: () => void;
  onSelect: (habitId: string) => void;
  onSetDay?: HabitConstellationProps['onSetDay'];
  onPickDate?: (dateKey: string) => void;
}

function HabitCard({ uid, orbit, index, hue, range, day, goals, todayKey, onClose, onSelect, onSetDay, onPickDate }: HabitCardProps) {
  const { habit, today } = orbit;
  const goal = habit.goalId ? goals.find((row) => row.id === habit.goalId) : undefined;
  const quantitative = habit.trackingMode === 'quantitative';
  const logged = today.log !== null;
  const set = (action: HabitDayAction) => { void onSetDay?.(habit, todayKey, action); };
  const notStarted = habit.startDate > todayKey;
  const pastDay = day && day.dateKey !== todayKey && day.state !== 'before' && day.state !== 'future';
  const weekly = habit.scheduleType === 'weekly_target';
  return (
    <article className="hf-card" aria-labelledby={`${uid}-card`} style={{ '--hf-c': `oklch(0.8 0.12 ${orbitHue(hue, index).toFixed(1)})` } as CSSProperties}>
      <div className="hf-card__top">
        <span className="hf-legend__dot" aria-hidden="true" />
        <h3 id={`${uid}-card`} className="hf-card__title">{habit.name}</h3>
        <button type="button" className="hf-card__close" onClick={onClose}>
          <X size={16} weight="bold" aria-hidden="true" />
          <span className="sr-only">بستن کارت</span>
        </button>
      </div>
      <p className="hf-card__line">
        {scheduleText(habit)}
        {habit.category ? `، ${CATEGORY_META[habit.category].label}` : ''}
        {goal ? `، برای هدف «${goal.title}»` : ''}
      </p>
      <dl className="hf-card__facts">
        <div><dt>امروز</dt><dd data-state={today.state}>{todayProgressText(orbit)}</dd></div>
        <div><dt>زنجیره</dt><dd>{fa(orbit.currentStreak)} روز{orbit.bestStreak > orbit.currentStreak ? `، بهترین ${fa(orbit.bestStreak)}` : ''}</dd></div>
        <div>
          <dt>{consistencyLabel(range)}</dt>
          <dd>{orbit.judged ? `${faPercent(orbit.consistency)}٪، ${fa(orbit.completed)} از ${fa(orbit.judged)} ${weekly ? 'هفته' : 'روز'}` : '—'}</dd>
        </div>
      </dl>

      {day && day.dateKey !== todayKey && (
        <p className="hf-card__day" data-state={day.state}>
          {dayLabel(day.dateKey, todayKey)}: {DAY_STATE_LABEL[day.state]}
          {day.state === 'partial' ? ` (${faPercent(day.ratio)}٪)` : ''}
          {pastDay && onPickDate && (
            <button type="button" className="hf-link" onClick={() => onPickDate(day.dateKey)}>ثبت این روز</button>
          )}
        </p>
      )}

      {notStarted ? (
        <p className="hf-card__note">از {fa(formatJalaaliShort(habit.startDate))} شروع می‌شود.</p>
      ) : !today.scheduled ? (
        <p className="hf-card__note">امروز برای این عادت برنامه‌ای نیست؛ روز استراحت.</p>
      ) : onSetDay ? (
        <div className="hf-card__log" role="group" aria-label={`ثبت امروز برای ${habit.name}`}>
          {quantitative ? (
            <>
              <button type="button" className="pf-btn hf-step" onClick={() => set('step_down')} disabled={!logged || (today.log?.value ?? 0) <= 0}>
                <Minus size={16} aria-hidden="true" />
                <span className="sr-only">کمتر</span>
              </button>
              <span className="hf-card__value">{fa(today.log?.value ?? 0)} از {fa(habit.targetValue)} {habit.unit}</span>
              <button type="button" className="pf-btn hf-step" onClick={() => set('step_up')} disabled={today.state === 'done'}>
                <Plus size={16} aria-hidden="true" />
                <span className="sr-only">بیشتر</span>
              </button>
              <button type="button" className="pf-btn" aria-pressed={today.state === 'done'} onClick={() => { if (today.state !== 'done') set('completed'); }}>
                <Check size={16} aria-hidden="true" />
                <span>کامل</span>
              </button>
            </>
          ) : (
            <button type="button" className="pf-btn pf-btn--primary" aria-pressed={today.state === 'done'} onClick={() => { if (today.state !== 'done') set('completed'); }}>
              <Check size={16} aria-hidden="true" />
              <span>انجام شد</span>
            </button>
          )}
          <button type="button" className="pf-btn" aria-pressed={today.state === 'missed'} onClick={() => { if (today.state !== 'missed') set('missed'); }}>امروز نه</button>
          {logged && <button type="button" className="pf-btn" onClick={() => set('unlogged')}>پاک کردن ثبت</button>}
        </div>
      ) : null}

      <div className="hf-card__actions">
        <button type="button" className="hf-link" onClick={() => onSelect(habit.id)}>نمایش جزئیات عادت</button>
      </div>
    </article>
  );
}

/* ---------------------------------------------------------------------------
   The no-WebGL picture: the same orbits as tilted SVG ellipses, arcs for today
   and beads for the ranges, in the same colours, revealed once where motion is
   welcome. Decorative for assistive tech: the chips, card and table carry it.
   --------------------------------------------------------------------------- */
const CX = 160;
const CY = 106;
const K = 72;
const TILT = 0.62;

function ellipsePoint(r: number, angle: number): [number, number] {
  return [CX + Math.cos(angle) * r * K, CY + Math.sin(angle) * r * K * TILT];
}

function arcPath(r: number, progress: number): string {
  const steps = Math.max(2, Math.ceil(progress * 72));
  const pts: string[] = [];
  for (let i = 0; i <= steps; i++) {
    const [x, y] = ellipsePoint(r, -Math.PI / 2 + (i / steps) * progress * Math.PI * 2);
    pts.push(`${i === 0 ? 'M' : 'L'}${x.toFixed(1)},${y.toFixed(1)}`);
  }
  return pts.join(' ');
}

function HabitFieldFallback({ field, hue, selectedId, selectedDay }: { field: HabitFieldData; hue: number; selectedId: string | null; selectedDay: number | null }) {
  const n = field.orbits.length;
  return (
    <svg className="hf-fallback" viewBox="0 0 320 210" aria-hidden="true" focusable="false">
      <ellipse className="hf-fallback__pool" cx={CX} cy={CY} rx="150" ry="94" />
      {field.orbits.map((orbit, index) => {
        const r = orbitRadius(index, n);
        const color = `oklch(0.8 0.12 ${orbitHue(hue, index).toFixed(1)})`;
        const dim = selectedId !== null && selectedId !== orbit.habit.id;
        const arc = Math.min(1, orbit.today.arc);
        const end = ellipsePoint(r, -Math.PI / 2 + arc * Math.PI * 2);
        const start = ellipsePoint(r, -Math.PI / 2);
        return (
          <g key={orbit.habit.id} data-habit-id={orbit.habit.id} className="hf-fallback__orbit" data-dim={dim ? 'true' : undefined} data-selected={selectedId === orbit.habit.id ? 'true' : undefined} style={{ '--hf-c': color, animationDelay: `${index * 70}ms` } as CSSProperties}>
            <ellipse className="hf-fallback__track" data-rest={!orbit.today.scheduled ? 'true' : undefined} cx={CX} cy={CY} rx={(r * K).toFixed(1)} ry={(r * K * TILT).toFixed(1)} />
            <ellipse className="hf-fallback__hit" cx={CX} cy={CY} rx={(r * K).toFixed(1)} ry={(r * K * TILT).toFixed(1)} />
            {field.range === 'today' && arc > 0.002 && (
              <>
                <path className="hf-fallback__arc" d={arcPath(r, arc)} pathLength={1} />
                <circle className="hf-fallback__planet" cx={end[0].toFixed(1)} cy={end[1].toFixed(1)} r="3.6" />
              </>
            )}
            {field.range === 'today' && orbit.today.state === 'missed' && <circle className="hf-fallback__bead" data-kind="missed" cx={start[0].toFixed(1)} cy={start[1].toFixed(1)} r="2.6" />}
            {field.range !== 'today' && orbit.days.map((d, i) => {
              const kind = beadKind(d.state);
              if (kind === 'none') return null;
              const [x, y] = ellipsePoint(r, beadAngle(i, orbit.days.length));
              const big = orbit.days.length > 20 ? 2.6 : 3.2;
              const size = kind === 'done' ? big : kind === 'partial' ? big : kind === 'missed' ? big * 0.78 : kind === 'rest' ? big * 0.42 : big * 0.9;
              return (
                <circle
                  key={d.dateKey}
                  className="hf-fallback__bead"
                  data-kind={kind}
                  data-day-index={i}
                  data-selected={selectedId === orbit.habit.id && selectedDay === i ? 'true' : undefined}
                  cx={x.toFixed(1)}
                  cy={y.toFixed(1)}
                  r={size.toFixed(2)}
                  style={kind === 'partial' ? ({ '--fill': `${Math.round(d.ratio * 100)}%` } as CSSProperties) : undefined}
                />
              );
            })}
          </g>
        );
      })}
      <circle className="hf-fallback__core" cx={CX} cy={CY} r="11" />
    </svg>
  );
}
