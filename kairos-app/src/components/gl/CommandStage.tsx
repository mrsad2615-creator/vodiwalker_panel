import { useCallback, useEffect, useId, useMemo, useRef, useState, type CSSProperties, type KeyboardEvent, type PointerEvent } from 'react';
import { useReducedMotion } from 'framer-motion';
import type { NavTab } from '@/types/domain';
import {
  buildStageData, METRIC_ORDER, metricValue, STAGE_METRICS, STAGE_RANGES,
  type StageData, type StageDay, type StageMetric, type StageRange, type StageSources,
} from '@/lib/stageModel';
import { formatJalaaliShort, PERSIAN_WEEKDAYS_FULL, getPersianWeekdayIndex, getTodayKey } from '@/lib/date';
import { fa, faPercent } from '@/lib/persianDigits';
import { oklchToHex } from '@/lib/theme';
import { useMotionLevel } from '@/lib/useAppearance';
import { useSceneLive } from '@/components/scenes/RoomScene';
import { MOODS } from '@/lib/journal';
import { RotateCcw } from '@/components/ui/icons';
import { hexToLinear } from './glMath';
import { hueOf, wrapHue as wrap } from './palette';
import { createStageRenderer, type StagePalette, type StagePick, type StageRenderer } from './stageRenderer';
import { acquireRenderer, afterNextPaint, releaseRenderer } from './glKeeper';

/**
 * Home's command stage: the day and the recent weeks as a lit 3D scene.
 *
 * Real WebGL where the device has it (on-demand frames, no idle loop), the same
 * picture as a static SVG where it does not, and the numbers as a table for
 * screen readers either way. Drag to look around, tap or use the arrow keys to
 * pick a day; the card below explains exactly what that day held.
 */

const RANGE_KEY = 'kairos.stage.range';
const RANGES: StageRange[] = ['today', 'week', 'month'];

function readRange(fallback: StageRange = 'today'): StageRange {
  try {
    const value = localStorage.getItem(RANGE_KEY);
    return value === 'today' || value === 'week' || value === 'month' ? value : fallback;
  } catch {
    return fallback;
  }
}

/** One palette for GL and CSS: accent-relative hues at a fixed, legible lightness. */
export function stageHues(accentHue: number): Record<StageMetric, number> {
  return { tasks: wrap(accentHue), habits: wrap(accentHue + 140), focus: wrap(accentHue - 130) };
}

function paletteFor(accentHue: number): StagePalette {
  const hues = stageHues(accentHue);
  const lin = (l: number, c: number, h: number) => hexToLinear(oklchToHex({ l, c, h }));
  return {
    tasks: lin(0.78, 0.13, hues.tasks),
    habits: lin(0.8, 0.12, hues.habits),
    focus: lin(0.78, 0.12, hues.focus),
    core: lin(0.92, 0.05, hues.tasks),
    floor: lin(0.5, 0.08, hues.tasks),
  };
}

function dayLabel(dateKey: string, todayKey: string): string {
  if (dateKey === todayKey) return 'امروز';
  return `${PERSIAN_WEEKDAYS_FULL[getPersianWeekdayIndex(dateKey)]} ${formatJalaaliShort(dateKey).replace(/\d+/g, (d) => fa(d))}`;
}

function metricLine(day: StageDay, metric: StageMetric, data: StageData): string {
  const { value, of } = metricValue(day, metric);
  if (metric === 'tasks') return `${fa(value)} کار انجام شد${of ? ` از ${fa(of)} برنامه` : ''}؛ هدف روزانه ${fa(data.goals.tasks)}`;
  if (metric === 'habits') return day.habitsScheduled ? `${fa(value)} از ${fa(day.habitsScheduled)} عادت برنامه‌دار` : 'عادتی برای این روز برنامه نداشت';
  return `${fa(value)} دقیقه تمرکز از هدف ${fa(data.goals.focus)}`;
}

export type StageLevel = 'compact' | 'detailed' | 'cinematic';

export interface CommandStageProps {
  sources: StageSources;
  /** The user's accent hex; the three metric hues are derived from it. */
  accent?: string;
  /**
   * How much of the stage unfolds (Home's board level): compact keeps a short
   * stage and reveals the explanation only for a selection; cinematic gives the
   * scene the most room; detailed sits between with everything spelled out.
   */
  level?: StageLevel;
  onOpenRoom?: (tab: NavTab) => void;
  onOpenJournal?: (dateKey: string) => void;
  /**
   * The view the user chose for the hero (personal Home, R32). Changing it
   * switches the stage there and remembers it like a chip tap would.
   */
  defaultRange?: StageRange;
  /**
   * Home's first screen (R32): the legend already carries today's numbers, so
   * the explanation lines appear only for a picked orbit or day.
   */
  quiet?: boolean;
}

export function CommandStage({ sources, accent, level = 'detailed', onOpenRoom, onOpenJournal, defaultRange, quiet = false }: CommandStageProps) {
  const uid = useId().replace(/[^a-zA-Z0-9_-]/g, '');
  const todayKey = getTodayKey();
  // The last chip tap is remembered; the personal Home's hero view opens the
  // stage when nothing is remembered yet (a new device, a restored backup).
  const [range, setRange] = useState<StageRange>(() => readRange(defaultRange));
  const [selected, setSelected] = useState<number | null>(null);
  // Changing the hero view in «چیدمان من» switches the stage there at once,
  // like a chip tap (adjusted during render, so no frame shows the old view).
  const [rangeFor, setRangeFor] = useState(defaultRange);
  if (rangeFor !== defaultRange) {
    setRangeFor(defaultRange);
    if (defaultRange) {
      setRange(defaultRange);
      setSelected(null);
    }
  }
  const firstDefault = useRef(true);
  useEffect(() => {
    if (firstDefault.current) {
      firstDefault.current = false;
      return;
    }
    if (!defaultRange) return;
    try { localStorage.setItem(RANGE_KEY, defaultRange); } catch { /* private mode */ }
  }, [defaultRange]);
  const [metric, setMetric] = useState<StageMetric | null>(null);
  const [glState, setGlState] = useState<'pending' | 'webgl' | 'svg'>('pending');
  const [attached, setAttached] = useState(0);
  const [orbited, setOrbited] = useState(false);
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const viewportRef = useRef<HTMLDivElement>(null);
  const tipRef = useRef<HTMLDivElement>(null);
  const rendererRef = useRef<StageRenderer | null>(null);
  const live = useSceneLive(viewportRef);
  const motionLevel = useMotionLevel();
  const systemReduced = useReducedMotion();
  const reduced = motionLevel === 'standard' || systemReduced === true;
  // Read when the renderer is built (after the first paint): its buffer is sized for this setting once.
  const reducedRef = useRef(reduced);
  useEffect(() => {
    reducedRef.current = reduced;
  }, [reduced]);

  const data = useMemo(() => buildStageData(range, sources, todayKey), [range, sources, todayKey]);
  // One mote of light per thing finished today (a session counts once).
  const counts = useMemo(() => ({
    tasks: data.today.tasksDone,
    habits: data.today.habitsDone,
    focus: sources.focusSessions.filter((session) => session.dateKey === todayKey).length,
  }), [data.today.tasksDone, data.today.habitsDone, sources.focusSessions, todayKey]);
  const hue = useMemo(() => hueOf(accent), [accent]);
  const hues = stageHues(hue);
  const palette = useMemo(() => paletteFor(hue), [hue]);
  const terrain = range !== 'today';
  const focusDay = terrain && selected !== null ? data.days[selected] ?? data.today : data.today;

  const selectionRef = useRef<{ selected: number | null; metric: StageMetric | null; terrain: boolean }>({ selected, metric, terrain });
  useEffect(() => {
    selectionRef.current = { selected, metric, terrain };
  }, [selected, metric, terrain]);

  const placeTip = useCallback(() => {
    const tip = tipRef.current;
    const renderer = rendererRef.current;
    if (!tip || !renderer) return;
    const { selected: index, metric: m, terrain: isTerrain } = selectionRef.current;
    const target: StagePick | null = isTerrain ? (index !== null ? { index, metric: m ?? undefined } : null) : m ? { metric: m } : null;
    const point = target ? renderer.project(target) : null;
    if (!point) {
      tip.style.opacity = '0';
      return;
    }
    tip.style.opacity = '1';
    tip.style.transform = `translate(${Math.round(point.x)}px, ${Math.round(point.y)}px) translate(-50%, calc(-100% - 10px))`;
  }, []);

  // Create the renderer once; fall back to SVG when WebGL is missing or lost.
  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return undefined;
    let renderer: StageRenderer | null = null;
    let observer: ResizeObserver | null = null;
    // Built after the room has painted (glKeeper.afterNextPaint): a tap paints at
    // once. Handed back when the room was only hidden: no new context per visit.
    const cancel = afterNextPaint(() => {
      try {
        renderer = acquireRenderer(canvas, () => createStageRenderer(canvas, { onLost: () => setGlState('svg'), onFrame: placeTip, reducedMotion: reducedRef.current }));
      } catch {
        renderer = null;
      }
      rendererRef.current = renderer;
      setGlState(renderer ? 'webgl' : 'svg');
      // Every attach (first build or a room shown again) re-feeds the renderer below.
      setAttached((count) => count + 1);
      const attachedRenderer = renderer;
      if (attachedRenderer && typeof ResizeObserver !== 'undefined') {
        observer = new ResizeObserver((entries) => {
          // The entry carries the new size: no layout read in the callback.
          const box = entries[entries.length - 1]?.contentRect;
          attachedRenderer.resize(box ? { width: box.width, height: box.height } : undefined);
        });
        observer.observe(canvas);
      }
    });
    return () => {
      cancel();
      observer?.disconnect();
      releaseRenderer(canvas, renderer);
      rendererRef.current = null;
    };
  }, [placeTip]);

  useEffect(() => {
    rendererRef.current?.setReducedMotion(reduced);
  }, [reduced, glState, attached]);

  useEffect(() => {
    rendererRef.current?.setVisible(live);
  }, [live, glState, attached]);

  // The level decides whether the bar floats over the sky (--stage-lift); the
  // box may keep its size across a level change, so the renderer re-reads it here.
  useEffect(() => {
    if (glState === 'webgl') rendererRef.current?.resize();
  }, [level, glState, attached]);

  useEffect(() => {
    const renderer = rendererRef.current;
    if (!renderer || glState !== 'webgl') return;
    renderer.update({
      range,
      columns: data.days.map((day, index) => ({ ratio: day.ratio, isToday: day.dateKey === todayKey, isBest: index === data.bestIndex && data.days.length > 1 })),
      today: data.today.ratio,
      counts,
      selected: terrain ? selected : null,
      selectedMetric: metric,
      palette,
    });
    placeTip();
  }, [data, counts, range, selected, metric, palette, glState, attached, terrain, todayKey, placeTip]);

  const chooseRange = (next: StageRange) => {
    if (next === range) return;
    setRange(next);
    setSelected(null);
    setOrbited(false);
    try { localStorage.setItem(RANGE_KEY, next); } catch { /* private mode: the choice lasts this visit */ }
  };

  const toggleMetric = (next: StageMetric) => setMetric((current) => (current === next ? null : next));

  // ── Pointer: drag to look around, tap to pick. ─────────────────────────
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
    let pick: StagePick | null = null;
    if (glState === 'webgl') pick = rendererRef.current?.pick(event.clientX, event.clientY) ?? null;
    else {
      const node = (event.target as Element).closest?.('[data-stage-index], [data-stage-metric]');
      const index = node?.getAttribute('data-stage-index');
      const m = node?.getAttribute('data-stage-metric') as StageMetric | null | undefined;
      pick = { index: index != null ? Number(index) : undefined, metric: m ?? undefined };
    }
    if (!pick || (pick.index === undefined && !pick.metric)) {
      setSelected(null);
      setMetric(null);
      return;
    }
    if (terrain && pick.index !== undefined) {
      setSelected((current) => (current === pick!.index && !pick!.metric ? null : pick!.index!));
      setMetric(pick.metric ?? null);
    } else if (pick.metric) toggleMetric(pick.metric);
  };

  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    const n = data.days.length;
    if (terrain) {
      const current = selected ?? n - 1;
      // RTL: leftwards is forward in time.
      const moves: Record<string, number> = { ArrowLeft: current + 1, ArrowRight: current - 1, Home: 0, End: n - 1 };
      if (event.key in moves) {
        event.preventDefault();
        setSelected(Math.max(0, Math.min(n - 1, selected === null && (event.key === 'ArrowLeft' || event.key === 'ArrowRight') ? n - 1 : moves[event.key])));
        return;
      }
    }
    if (event.key === 'ArrowUp' || event.key === 'ArrowDown') {
      event.preventDefault();
      const index = metric ? METRIC_ORDER.indexOf(metric) : -1;
      const next = event.key === 'ArrowDown' ? (index + 1) % 3 : (index + 2) % 3;
      setMetric(METRIC_ORDER[index === -1 ? 0 : next]);
      if (terrain && selected === null) setSelected(n - 1);
    } else if (event.key === 'Escape') {
      setSelected(null);
      setMetric(null);
    }
  };

  const resetView = () => {
    rendererRef.current?.resetOrbit();
    setOrbited(false);
  };

  const mood = focusDay.mood ? MOODS.find((row) => row.value === focusDay.mood) : null;
  const tipText = terrain
    ? selected !== null
      ? metric
        ? `${fa(metricValue(focusDay, metric).value)} ${STAGE_METRICS[metric].unit}`
        : dayLabel(focusDay.dateKey, todayKey)
      : ''
    : metric
      ? `${faPercent(focusDay.ratio[metric])}٪`
      : '';
  const rangeDays = STAGE_RANGES[range].days;
  const habitShare = data.totals.habitsScheduled ? data.totals.habitsDone / data.totals.habitsScheduled : null;

  return (
    <section
      className="cmd-stage"
      aria-labelledby={`${uid}-title`}
      data-range={range}
      data-renderer={glState}
      data-level={level}
      data-quiet={quiet ? 'true' : undefined}
      style={{ '--m-tasks-h': hues.tasks, '--m-habits-h': hues.habits, '--m-focus-h': hues.focus } as CSSProperties}
    >
      <div className="cmd-stage__bar">
        <h2 id={`${uid}-title`} className="cmd-stage__title">صحنهٔ روز</h2>
        <div className="cmd-stage__ranges" role="group" aria-label="بازهٔ نمودار">
          {RANGES.map((value) => (
            <button key={value} type="button" className="cmd-chip" aria-pressed={range === value} onClick={() => chooseRange(value)}>
              {STAGE_RANGES[value].label}
            </button>
          ))}
        </div>
      </div>

      <div
        ref={viewportRef}
        className="cmd-stage__viewport"
        data-live={live ? 'true' : 'false'}
        tabIndex={0}
        role="group"
        aria-roledescription="نمودار سه‌بعدی"
        aria-label={terrain ? `${fa(rangeDays)} روز اخیر؛ با کلیدهای جهت روز را انتخاب کن` : 'سه مدار امروز؛ با کلیدهای بالا و پایین مدار را انتخاب کن'}
        aria-describedby={`${uid}-detail`}
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={onPointerUp}
        onPointerCancel={() => { drag.current = null; }}
        onKeyDown={onKeyDown}
      >
        <canvas ref={canvasRef} className="cmd-stage__canvas" aria-hidden="true" hidden={glState === 'svg'} />
        {glState === 'svg' && <StageFallback data={data} range={range} selected={terrain ? selected : null} metric={metric} todayKey={todayKey} />}
        <div ref={tipRef} className="cmd-stage__tip" aria-hidden="true" hidden={glState !== 'webgl' || !tipText}>{tipText}</div>
        {orbited && glState === 'webgl' && (
          <button type="button" className="cmd-stage__reset" onClick={resetView} onPointerDown={(event) => event.stopPropagation()} onPointerUp={(event) => event.stopPropagation()}>
            <RotateCcw size={16} aria-hidden="true" />
            <span>زاویهٔ اول</span>
          </button>
        )}
      </div>

      <div className="cmd-stage__legend" role="group" aria-label="معیارها">
        {METRIC_ORDER.map((m) => {
          const { value } = metricValue(focusDay, m);
          const goal = m === 'tasks' ? data.goals.tasks : m === 'focus' ? data.goals.focus : focusDay.habitsScheduled;
          return (
            <button key={m} type="button" className="cmd-legend" data-metric={m} aria-pressed={metric === m} onClick={() => toggleMetric(m)}>
              <span className="cmd-legend__dot" aria-hidden="true" />
              <span className="cmd-legend__label">{STAGE_METRICS[m].label}</span>
              <span className="cmd-legend__value">
                {fa(value)}
                {goal ? <span className="cmd-legend__of"> / {fa(goal)}</span> : null}
              </span>
            </button>
          );
        })}
      </div>

      {/* Quiet (Home's command center): today's numbers already sit in the legend, so the
          card waits for a pick; the 7/30-day summary still shows. */}
      <div id={`${uid}-detail`} className="cmd-stage__detail" aria-live="polite" hidden={quiet && !terrain && metric === null && selected === null}>
        <div className="cmd-detail__head">
          <strong>{dayLabel(focusDay.dateKey, todayKey)}</strong>
          {mood && <span className="cmd-detail__mood">حال: {mood.label}</span>}
          {focusDay.goalsMet > 0 && <span className="cmd-detail__met">{fa(focusDay.goalsMet)} هدف از ۳</span>}
        </div>
        {metric ? (
          <p className="cmd-detail__line">{metricLine(focusDay, metric, data)}</p>
        ) : (quiet || level === 'compact') && (!terrain || selected === null) ? null : (
          <ul className="cmd-detail__lines">
            {METRIC_ORDER.map((m) => <li key={m} data-metric={m}>{metricLine(focusDay, m, data)}</li>)}
          </ul>
        )}
        <div className="cmd-detail__actions">
          {terrain && selected === null && (
            <span className="cmd-detail__range">
              {fa(rangeDays)} روز: {fa(data.totals.tasksDone)} کار، {habitShare === null ? 'بدون عادت برنامه‌دار' : `${faPercent(habitShare)}٪ عادت`}، {fa(data.totals.focusMinutes)} دقیقه تمرکز
            </span>
          )}
          {metric && onOpenRoom && (
            <button type="button" className="cmd-link" onClick={() => onOpenRoom(metric === 'tasks' ? 'tasks' : metric === 'habits' ? 'habits' : 'focus')}>
              رفتن به {metric === 'tasks' ? 'کارها' : metric === 'habits' ? 'عادت‌ها' : 'تمرکز'}
            </button>
          )}
          {onOpenJournal && (
            <button type="button" className="cmd-link" onClick={() => onOpenJournal(focusDay.dateKey)}>
              {focusDay.dateKey === todayKey ? 'امروز' : 'این روز'} در ژورنال{focusDay.moments ? ` (${fa(focusDay.moments)} لحظه)` : ''}
            </button>
          )}
        </div>
      </div>

      <table className="sr-only">
        <caption>داده‌های صحنهٔ روز، {STAGE_RANGES[range].label}</caption>
        <thead>
          <tr><th scope="col">روز</th><th scope="col">کار انجام‌شده</th><th scope="col">عادت انجام‌شده</th><th scope="col">دقیقهٔ تمرکز</th></tr>
        </thead>
        <tbody>
          {data.days.map((day) => (
            <tr key={day.dateKey}>
              <th scope="row">{dayLabel(day.dateKey, todayKey)}</th>
              <td>{fa(day.tasksDone)}</td>
              <td>{day.habitsScheduled ? `${fa(day.habitsDone)} از ${fa(day.habitsScheduled)}` : '—'}</td>
              <td>{fa(day.focusMinutes)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

/* ---------------------------------------------------------------------------
   The no-WebGL picture: the same scene as static SVG (orbits or an oblique
   terrain), coloured by the same hues, with a one-time reveal where motion is
   welcome. Decorative for assistive tech — the table above carries the data.
   --------------------------------------------------------------------------- */
function StageFallback({ data, range, selected, metric, todayKey }: { data: StageData; range: StageRange; selected: number | null; metric: StageMetric | null; todayKey: string }) {
  if (range === 'today') {
    const radii: Record<StageMetric, number> = { tasks: 36, habits: 56, focus: 76 };
    return (
      <svg className="cmd-fallback" viewBox="0 0 320 190" aria-hidden="true" focusable="false">
        <ellipse className="cmd-fallback__pool" cx="160" cy="98" rx="140" ry="70" />
        {METRIC_ORDER.map((m) => {
          const r = radii[m];
          const value = Math.min(1, data.today.ratio[m]);
          const angle = -Math.PI / 2 + value * Math.PI * 2;
          return (
            <g key={m} data-metric={m} data-stage-metric={m} data-dim={metric !== null && metric !== m ? 'true' : undefined} className="cmd-fallback__ring">
              <circle className="cmd-fallback__track" cx="160" cy="95" r={r} />
              {value > 0 && <circle className="cmd-fallback__arc" cx="160" cy="95" r={r} pathLength={1} strokeDasharray={`${value.toFixed(3)} 1`} transform="rotate(-90 160 95)" />}
              {value > 0 && <circle className="cmd-fallback__planet" cx={(160 + Math.cos(angle) * r).toFixed(2)} cy={(95 + Math.sin(angle) * r).toFixed(2)} r="4.5" />}
              <circle className="cmd-fallback__hit" cx="160" cy="95" r={r} />
            </g>
          );
        })}
        <circle className="cmd-fallback__core" cx="160" cy="95" r="13" />
      </svg>
    );
  }
  const n = data.days.length;
  const left = 22;
  const right = 300;
  const step = (right - left) / n;
  const w = Math.max(2.5, step * 0.62);
  const rows: Array<{ m: StageMetric; dx: number; dy: number }> = [
    { m: 'focus', dx: 16, dy: -34 },
    { m: 'habits', dx: 8, dy: -17 },
    { m: 'tasks', dx: 0, dy: 0 },
  ];
  const base = 168;
  const maxH = 92;
  return (
    <svg className="cmd-fallback" viewBox="0 0 320 190" aria-hidden="true" focusable="false">
      <ellipse className="cmd-fallback__pool" cx="160" cy="150" rx="150" ry="40" />
      {rows.map(({ m, dx, dy }) => (
        <g key={m} data-metric={m} data-dim={metric !== null && metric !== m ? 'true' : undefined}>
          <line className="cmd-fallback__base" x1={left + dx - 4} x2={right + dx + 4} y1={base + dy} y2={base + dy} />
          {data.days.map((day, i) => {
            const x = right - (i + 0.5) * step + dx;
            const h = Math.max(1.5, Math.min(1.5, day.ratio[m]) * maxH * 0.66);
            return (
              <rect
                key={day.dateKey}
                className="cmd-fallback__bar"
                data-today={day.dateKey === todayKey ? 'true' : undefined}
                data-selected={selected === i ? 'true' : undefined}
                data-stage-index={i}
                data-stage-metric={m}
                x={(x - w / 2).toFixed(2)}
                y={(base + dy - h).toFixed(2)}
                width={w.toFixed(2)}
                height={h.toFixed(2)}
                rx={Math.min(2, w / 3).toFixed(2)}
                style={{ animationDelay: `${((n - 1 - i) * (n > 14 ? 12 : 35)).toFixed(0)}ms` }}
              />
            );
          })}
        </g>
      ))}
    </svg>
  );
}
