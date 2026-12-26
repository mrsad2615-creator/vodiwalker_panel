import { useCallback, useEffect, useId, useMemo, useRef, useState, type CSSProperties, type KeyboardEvent, type PointerEvent } from 'react';
import { useReducedMotion } from 'framer-motion';
import type { EisenhowerQuadrant, Goal, Task } from '@/types/domain';
import { BAND_META, explainAssessment, rankTasks, type PriorityAssessment } from '@/lib/priorityModel';
import {
  buildTaskField, canMoveToTomorrow, QUADRANT_FIELD, QUADRANTS, tomorrowOf,
  type FieldTask, type TaskFieldData,
} from '@/lib/taskField';
import { fa } from '@/lib/persianDigits';
import { useMotionLevel } from '@/lib/useAppearance';
import { useSceneLive } from '@/components/scenes/RoomScene';
import { ArrowLeftRight, Calendar, Check, RotateCcw, Timer, X } from '@/components/ui/icons';
import { hueOf, oklchLinear } from '@/components/gl/palette';
import { createTaskFieldRenderer, type TaskFieldPalette, type TaskFieldRenderer } from '@/components/gl/taskFieldRenderer';
import { afterNextPaint, attachHostedRenderer, releaseRenderer } from '@/components/gl/glKeeper';
import { liveEffectsEnabled } from '@/lib/liveEffects';
// One empty list for every render: a fresh [] default would rebuild the field
// (and re-upload it to the GPU) on each render of a caller that passes no goals.
const NO_GOALS: Goal[] = [];


/**
 * «نقشهٔ چهار ناحیه»: every open task the room shows, standing on the
 * Eisenhower field as a lit 3D pillar (R23).
 *
 * The quadrant is the user's; inside it a task stands nearer the urgent edge
 * the nearer its deadline and nearer the important edge the higher its
 * priority; its height is the explainable priority score. Real WebGL where the
 * device has it (frames only while something moves), the same picture as SVG
 * where it does not, and the numbers in a table for screen readers either way.
 * Tap a quadrant to fly there and list all its tasks; tap a task for its
 * reasons and actions. Nothing changes a task unless the user asks.
 */

export interface TaskConstellationProps {
  /** The tasks the room shows (its filters applied). */
  tasks: Task[];
  /** Every task: dependencies and scores need the whole list (as the priority field does). */
  allTasks?: Task[];
  /** The priority field's verdicts, when the room has them already (else computed here). */
  assessments?: Map<string, PriorityAssessment>;
  goals?: Goal[];
  todayKey: string;
  capacityMinutes?: number;
  /** The user's accent; the quadrant colours are derived from it. */
  accent?: string;
  onOpenTask: (taskId: string) => void;
  onComplete?: (task: Task) => void;
  onFocus?: (task: Task) => void;
  onReschedule?: (task: Task, dueDate: string) => void;
  onMoveQuadrant?: (task: Task, quadrant: EisenhowerQuadrant) => void;
}

/** Quadrant hues: the do-now rose, the plan accent, the delegate amber, the drop slate. */
export function quadrantHues(accentHue: number): Record<EisenhowerQuadrant, { l: number; c: number; h: number }> {
  return {
    q1: { l: 0.76, c: 0.12, h: 8 },
    q2: { l: 0.78, c: 0.13, h: accentHue },
    q3: { l: 0.82, c: 0.12, h: 75 },
    q4: { l: 0.72, c: 0.035, h: accentHue },
  };
}

function paletteFor(accentHue: number): TaskFieldPalette {
  const q = quadrantHues(accentHue);
  const lin = (o: { l: number; c: number; h: number }) => oklchLinear(o.l, o.c, o.h);
  return {
    q1: lin(q.q1), q2: lin(q.q2), q3: lin(q.q3), q4: lin(q.q4),
    danger: oklchLinear(0.66, 0.2, 28),
    today: oklchLinear(0.92, 0.04, accentHue),
    core: oklchLinear(0.94, 0.04, accentHue),
    floor: oklchLinear(0.5, 0.08, accentHue),
    line: oklchLinear(0.72, 0.05, accentHue),
  };
}

const GRID: Record<EisenhowerQuadrant, { row: number; col: number }> = {
  // col 1 is the right-hand (urgent) column: Persian reading starts there.
  q1: { row: 0, col: 1 },
  q2: { row: 0, col: 0 },
  q3: { row: 1, col: 1 },
  q4: { row: 1, col: 0 },
};
const AT = (row: number, col: number) => QUADRANTS.find((q) => GRID[q].row === row && GRID[q].col === col)!;
const QUEUE_PREVIEW = 6;

function statusText(row: FieldTask): string {
  const parts: string[] = [];
  if (row.blocked) parts.push(`در انتظار ${row.blockers.slice(0, 2).map((task) => `«${task.title}»`).join(' و ')}`);
  if (row.inProgress) parts.push('در حال انجام');
  if (row.subtasks) parts.push(`${fa(row.subtasks.done)} از ${fa(row.subtasks.total)} زیرکار`);
  return parts.join('، ') || '—';
}

function quadrantLabel(q: EisenhowerQuadrant): string {
  return `ناحیهٔ ${fa(QUADRANT_FIELD[q].index)}: ${QUADRANT_FIELD[q].action}`;
}

export function TaskConstellation({
  tasks, allTasks, assessments: given, goals = NO_GOALS, todayKey, capacityMinutes = 240, accent,
  onOpenTask, onComplete, onFocus, onReschedule, onMoveQuadrant,
}: TaskConstellationProps) {
  const uid = useId().replace(/[^a-zA-Z0-9_-]/g, '');
  const [selectedQ, setSelectedQ] = useState<EisenhowerQuadrant | null>(null);
  const [pickedId, setSelectedId] = useState<string | null>(null);
  const [moveOpen, setMoveOpen] = useState(false);
  const [showAll, setShowAll] = useState(false);
  // R28: no live effects → the static SVG picture, no WebGL context at all.
  const [glState, setGlState] = useState<'pending' | 'webgl' | 'svg'>(() => (liveEffectsEnabled() ? 'pending' : 'svg'));
  const [attached, setAttached] = useState(0);
  const [orbited, setOrbited] = useState(false);
  const [announcement, setAnnouncement] = useState('');
  // The canvas lives in this host, created by glKeeper, so it can move to the next mount of the scene.
  const canvasHostRef = useRef<HTMLDivElement>(null);
  const viewportRef = useRef<HTMLDivElement>(null);
  const tipRef = useRef<HTMLDivElement>(null);
  const labelRefs = useRef<Partial<Record<EisenhowerQuadrant, HTMLSpanElement | null>>>({});
  const rendererRef = useRef<TaskFieldRenderer | null>(null);
  const live = useSceneLive(viewportRef);
  const motionLevel = useMotionLevel();
  const systemReduced = useReducedMotion();
  const reduced = motionLevel === 'standard' || systemReduced === true;
  // Read when a renderer is built (after the first paint): its buffer is sized for this setting once.
  const reducedRef = useRef(reduced);
  useEffect(() => {
    reducedRef.current = reduced;
  }, [reduced]);

  const universe = allTasks ?? tasks;
  const assessments = useMemo(() => {
    if (given) return given;
    const ranked = rankTasks(universe, { todayKey, goals, capacityMinutes });
    return new Map<string, PriorityAssessment>(ranked.map((row) => [row.task.id, row]));
  }, [given, universe, todayKey, goals, capacityMinutes]);
  const field = useMemo<TaskFieldData>(() => buildTaskField(tasks, assessments, todayKey), [tasks, assessments, todayKey]);
  const hue = useMemo(() => hueOf(accent), [accent]);
  const palette = useMemo(() => paletteFor(hue), [hue]);
  // Derived, not synced: a task that left the map (done, archived, filtered out) takes its
  // card with it, because a stale id simply selects nothing.
  const selected = pickedId ? field.byId.get(pickedId) ?? null : null;

  const selectionRef = useRef<{ selectedId: string | null }>({ selectedId: null });
  useEffect(() => {
    selectionRef.current = { selectedId: selected ? selected.id : null };
  }, [selected]);

  const placeOverlays = useCallback(() => {
    const renderer = rendererRef.current;
    const viewport = viewportRef.current;
    if (!renderer || !viewport) return;
    const width = viewport.clientWidth;
    const height = viewport.clientHeight;
    // Read every size first, then write: one layout read per frame, never interleaved.
    const sizes = QUADRANTS.map((q) => {
      const label = labelRefs.current[q];
      return label ? { w: label.offsetWidth, h: label.offsetHeight } : null;
    });
    QUADRANTS.forEach((q, index) => {
      const label = labelRefs.current[q];
      const size = sizes[index];
      if (!label || !size) return;
      const point = renderer.project({ quadrant: q });
      // A quadrant the camera has turned away from loses its label rather than showing half of it.
      if (!point || point.x < 0 || point.x > width) {
        label.style.opacity = '0';
        return;
      }
      const x = Math.max(size.w / 2 + 6, Math.min(width - size.w / 2 - 6, point.x));
      const y = Math.max(size.h / 2 + 6, Math.min(height - size.h / 2 - 6, point.y));
      label.style.opacity = '';
      label.style.transform = `translate(${Math.round(x)}px, ${Math.round(y)}px) translate(-50%, -50%)`;
    });
    const tip = tipRef.current;
    if (!tip) return;
    const id = selectionRef.current.selectedId;
    const point = id ? renderer.project({ id }) : null;
    if (!point) {
      tip.style.opacity = '0';
      return;
    }
    tip.style.opacity = '1';
    tip.style.transform = `translate(${Math.round(point.x)}px, ${Math.round(point.y)}px) translate(-50%, calc(-100% - 8px))`;
  }, []);

  // Create the renderer once; fall back to SVG when WebGL is missing or lost.
  useEffect(() => {
    const host = canvasHostRef.current;
    if (!host || !liveEffectsEnabled()) return undefined;
    let renderer: TaskFieldRenderer | null = null;
    let canvas: HTMLCanvasElement | null = null;
    let observer: ResizeObserver | null = null;
    // Built after the room has painted (glKeeper.afterNextPaint): a tap paints at
    // once. Handed back when the room was only hidden: no new context per visit.
    const cancel = afterNextPaint(() => {
      try {
        const callbacks = { onLost: () => setGlState('svg'), onFrame: placeOverlays };
        // R26: a hidden room gets its parked renderer back; a room mounted again after it was
        // evicted gets its scene's spare (same context, no shader compile); otherwise a new one.
        const hosted = attachHostedRenderer(host, 'task-field', 'tf__gl', (target) => createTaskFieldRenderer(target, { ...callbacks, reducedMotion: reducedRef.current }));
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

  // Labels placed by the GL camera keep no stale position in the SVG picture.
  useEffect(() => {
    if (glState !== 'svg') return;
    for (const q of QUADRANTS) {
      const label = labelRefs.current[q];
      if (label) { label.style.transform = ''; label.style.opacity = ''; }
    }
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
    const drawnIds = new Set(field.drawn.map((row) => row.id));
    renderer.update({
      pillars: field.drawn.map((row) => ({
        id: row.id,
        quadrant: row.quadrant,
        x: row.x,
        z: row.z,
        height: row.height,
        fill: row.subtasks ? row.subtasks.done / row.subtasks.total : null,
        overdue: row.due.kind === 'overdue',
        dueToday: row.due.kind === 'today',
        blocked: row.blocked,
        inProgress: row.inProgress,
        blockers: row.blockers.map((task) => task.id).filter((id) => drawnIds.has(id)),
      })),
      footprint: field.footprint,
      selectedQuadrant: selectedQ,
      selectedId: selected ? selected.id : null,
      palette,
    });
    placeOverlays();
  }, [field, selectedQ, selected, palette, glState, attached, placeOverlays]);

  // ── Selection ──────────────────────────────────────────────────────────
  const announceQuadrant = (q: EisenhowerQuadrant | null) => {
    if (!q) { setAnnouncement(`همهٔ ناحیه‌ها: ${fa(field.tasks.length)} کار باز`); return; }
    setAnnouncement(`${quadrantLabel(q)}، ${QUADRANT_FIELD[q].note}: ${fa(field.quadrants[q].count)} کار`);
  };
  const selectQuadrant = (q: EisenhowerQuadrant | null) => {
    setSelectedQ(q);
    setSelectedId(null);
    setMoveOpen(false);
    setShowAll(false);
    announceQuadrant(q);
  };
  const toggleQuadrant = (q: EisenhowerQuadrant) => selectQuadrant(selectedQ === q && !selected ? null : q);
  const selectTask = (id: string | null) => {
    const row = id ? field.byId.get(id) : undefined;
    setMoveOpen(false);
    if (!row) { setSelectedId(null); return; }
    setSelectedId(row.id);
    setSelectedQ(row.quadrant);
    setAnnouncement(`«${row.task.title}»، امتیاز ${fa(row.assessment.score)}، ${row.due.label}`);
  };
  const clearAll = () => {
    setSelectedId(null);
    setSelectedQ(null);
    setMoveOpen(false);
    announceQuadrant(null);
  };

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
    const pickFromPicture = (): { id?: string; quadrant?: EisenhowerQuadrant } | null => {
      const node = (event.target as Element).closest?.('[data-task-id], [data-quadrant]');
      const id = node?.getAttribute('data-task-id') ?? undefined;
      const q = (node?.getAttribute('data-quadrant') ?? undefined) as EisenhowerQuadrant | undefined;
      return id || q ? { id, quadrant: q } : null;
    };
    const pick = glState === 'webgl' ? rendererRef.current?.pick(event.clientX, event.clientY) ?? null : pickFromPicture();
    if (!pick) { clearAll(); return; }
    if (pick.id) {
      if (selected?.id === pick.id) { setSelectedId(null); setMoveOpen(false); announceQuadrant(selectedQ); }
      else selectTask(pick.id);
    } else if (pick.quadrant) toggleQuadrant(pick.quadrant);
  };

  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    const at = selectedQ ? GRID[selectedQ] : null;
    const moves: Record<string, [number, number]> = {
      ArrowLeft: [at?.row ?? 0, 0],
      ArrowRight: [at?.row ?? 0, 1],
      ArrowUp: [0, at?.col ?? 1],
      ArrowDown: [1, at?.col ?? 1],
    };
    if (event.key in moves) {
      event.preventDefault();
      const [row, col] = at ? moves[event.key] : [0, 1];
      selectQuadrant(AT(row, col));
    } else if ((event.key === 'Enter' || event.key === ' ') && selectedQ && !selected) {
      event.preventDefault();
      const top = field.tasks.find((row) => row.quadrant === selectedQ);
      if (top) selectTask(top.id);
    } else if (event.key === 'Escape') {
      if (selected) { setSelectedId(null); setMoveOpen(false); announceQuadrant(selectedQ); }
      else if (selectedQ) selectQuadrant(null);
    }
  };

  const resetView = () => {
    rendererRef.current?.resetOrbit();
    setOrbited(false);
  };

  const queue = selectedQ ? field.tasks.filter((row) => row.quadrant === selectedQ) : field.tasks.slice(0, 4);
  const queueShown = selectedQ && !showAll ? queue.slice(0, QUEUE_PREVIEW) : queue;
  const blockedCount = field.tasks.filter((row) => row.blocked).length;
  const qHues = quadrantHues(hue);
  const offField = field.tasks.length - field.drawn.length;

  return (
    <section
      className="tf flagship-panel"
      aria-labelledby={`${uid}-title`}
      data-renderer={glState}
      data-selected-q={selectedQ ?? undefined}
      style={Object.fromEntries(QUADRANTS.map((q) => [`--tf-${q}`, `oklch(${qHues[q].l} ${qHues[q].c} ${qHues[q].h.toFixed(1)})`])) as CSSProperties}
    >
      <div className="tf__head">
        <h2 id={`${uid}-title`} className="tf__title">نقشهٔ چهار ناحیه</h2>
        <p className="tf__meta">
          {fa(field.tasks.length)} کار باز
          {field.overdue > 0 && <span className="tf__meta-flag" data-kind="overdue">، {fa(field.overdue)} گذشته از موعد</span>}
          {blockedCount > 0 && <span>، {fa(blockedCount)} منتظر کار دیگر</span>}
        </p>
      </div>

      <div
        ref={viewportRef}
        className="tf__viewport"
        data-live={live ? 'true' : 'false'}
        tabIndex={0}
        role="group"
        aria-roledescription="نقشهٔ سه‌بعدی"
        aria-label="نقشهٔ کارها؛ با کلیدهای جهت بین چهار ناحیه برو، Enter کار اول ناحیه را باز می‌کند"
        aria-describedby={`${uid}-status`}
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={onPointerUp}
        onPointerCancel={() => { drag.current = null; }}
        onKeyDown={onKeyDown}
      >
        <div ref={canvasHostRef} className="tf__canvas" aria-hidden="true" hidden={glState === 'svg'} />
        {glState === 'svg' && <TaskFieldFallback field={field} selectedQ={selectedQ} selectedId={selected ? selected.id : null} />}
        {QUADRANTS.map((q) => (
          <span
            key={q}
            ref={(node) => { labelRefs.current[q] = node; }}
            className="tf__qlabel"
            data-q={q}
            data-dim={selectedQ && selectedQ !== q ? 'true' : undefined}
            aria-hidden="true"
            hidden={glState === 'pending'}
          >
            <b>{fa(QUADRANT_FIELD[q].index)}</b>
            {QUADRANT_FIELD[q].action}
          </span>
        ))}
        <div ref={tipRef} className="tf__tip" aria-hidden="true" hidden={glState !== 'webgl' || !selected}>{selected?.task.title}</div>
        {orbited && glState === 'webgl' && (
          <button type="button" className="tf__reset" onClick={resetView} onPointerDown={(event) => event.stopPropagation()} onPointerUp={(event) => event.stopPropagation()}>
            <RotateCcw size={16} aria-hidden="true" />
            <span>زاویهٔ اول</span>
          </button>
        )}
      </div>

      <ul className="tf__key" aria-label="راهنمای نقشه">
        <li><i data-key="height" aria-hidden="true" />ارتفاع: امتیاز اولویت</li>
        <li><i data-key="axes" aria-hidden="true" />راست‌تر فوری‌تر، دورتر مهم‌تر</li>
        <li><i data-key="overdue" aria-hidden="true" />حلقهٔ قرمز: گذشته از موعد</li>
        <li><i data-key="today" aria-hidden="true" />حلقهٔ روشن: موعد امروز</li>
        <li><i data-key="glass" aria-hidden="true" />شیشه‌ای: منتظر کار دیگر یا زیرکار باز</li>
      </ul>

      <div className="tf__quads" role="group" aria-label="چهار ناحیه">
        {QUADRANTS.map((q) => {
          const summary = field.quadrants[q];
          return (
            <button key={q} type="button" className="tf-quad" data-q={q} aria-pressed={selectedQ === q} onClick={() => toggleQuadrant(q)}>
              <span className="tf-quad__dot" aria-hidden="true" />
              <span className="tf-quad__name">{QUADRANT_FIELD[q].action}</span>
              <span className="tf-quad__count">{fa(summary.count)}</span>
              <span className="tf-quad__note">
                {QUADRANT_FIELD[q].note}
                {/* The comma stays with the words before it; the count and its word never part. */}
                {summary.overdue > 0 && <>، <span className="tf-quad__flag">{fa(summary.overdue)} گذشته</span></>}
                {summary.overdue === 0 && summary.dueToday > 0 && <>، <span className="tf-quad__flag" data-kind="today">{fa(summary.dueToday)} امروز</span></>}
              </span>
              <span className="sr-only">، ناحیهٔ {fa(QUADRANT_FIELD[q].index)} از ۴</span>
            </button>
          );
        })}
      </div>

      <div className="tf__detail">
        {selected ? (
          <TaskCard
            uid={uid}
            row={selected}
            field={field}
            todayKey={todayKey}
            moveOpen={moveOpen}
            onToggleMove={() => setMoveOpen((value) => !value)}
            onClose={() => { setSelectedId(null); setMoveOpen(false); announceQuadrant(selectedQ); }}
            onSelectTask={selectTask}
            onOpenTask={onOpenTask}
            onComplete={onComplete}
            onFocus={onFocus}
            onReschedule={onReschedule}
            onMoveQuadrant={onMoveQuadrant ? (task, q) => {
              onMoveQuadrant(task, q);
              setMoveOpen(false);
              setSelectedQ(q);
              setAnnouncement(`«${task.title}» به ${quadrantLabel(q)} رفت`);
            } : undefined}
          />
        ) : (
          <div className="tf-queue">
            <div className="tf-queue__head">
              <h3 className="tf-queue__title">{selectedQ ? quadrantLabel(selectedQ) : 'بلندترین ستون‌ها'}</h3>
              <span className="tf-queue__note">{selectedQ ? QUADRANT_FIELD[selectedQ].note : 'بیشترین امتیاز اولویت در هر چهار ناحیه'}</span>
            </div>
            {queueShown.length ? (
              <ul className="tf-queue__list">
                {queueShown.map((row) => (
                  <li key={row.id}>
                    <button type="button" className="tf-row" data-q={row.quadrant} onClick={() => selectTask(row.id)}>
                      <span className="tf-row__bar" aria-hidden="true"><i style={{ height: `${Math.max(6, Math.round(row.height * 100))}%` }} /></span>
                      <span className="tf-row__title">{row.task.title}</span>
                      <span className="tf-row__meta">
                        <span data-kind={row.due.kind}>{row.due.label}</span>
                        {row.inProgress && <span>، در حال انجام</span>}
                        {row.blocked && <span data-kind="blocked">، منتظر کار دیگر</span>}
                        {row.subtasks && <span>{`، زیرکار ${fa(row.subtasks.done)} از ${fa(row.subtasks.total)}`}</span>}
                        {!selectedQ && <span>{`، ناحیهٔ ${fa(QUADRANT_FIELD[row.quadrant].index)}`}</span>}
                      </span>
                      <span className="tf-row__score"><span className="sr-only">امتیاز </span>{fa(row.assessment.score)}</span>
                    </button>
                  </li>
                ))}
              </ul>
            ) : (
              <p className="tf-queue__empty">این ناحیه آرام است؛ می‌توانی ظرفیتش را به کار مهم‌تری بدهی.</p>
            )}
            {selectedQ && queue.length > QUEUE_PREVIEW && (
              <button type="button" className="tf-more" aria-expanded={showAll} onClick={() => setShowAll((value) => !value)}>
                {showAll ? 'نمایش کمتر' : `نمایش همهٔ ${fa(queue.length)} کار این ناحیه`}
              </button>
            )}
            {offField > 0 && <p className="tf-queue__note">{fa(field.drawn.length)} کار با بیشترین امتیاز روی نقشه است؛ هر {fa(field.tasks.length)} کار در فهرست و جدول هست.</p>}
          </div>
        )}
      </div>

      <p id={`${uid}-status`} className="sr-only" aria-live="polite">{announcement}</p>

      <table className="sr-only">
        <caption>کارهای باز روی نقشهٔ چهار ناحیه</caption>
        <thead>
          <tr><th scope="col">کار</th><th scope="col">ناحیه</th><th scope="col">امتیاز اولویت</th><th scope="col">موعد</th><th scope="col">وضعیت</th></tr>
        </thead>
        <tbody>
          {field.tasks.map((row) => (
            <tr key={row.id}>
              <th scope="row">{row.task.title}</th>
              <td>{quadrantLabel(row.quadrant)}</td>
              <td>{fa(row.assessment.score)}</td>
              <td>{row.due.label}</td>
              <td>{statusText(row)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

interface TaskCardProps {
  uid: string;
  row: FieldTask;
  field: TaskFieldData;
  todayKey: string;
  moveOpen: boolean;
  onToggleMove: () => void;
  onClose: () => void;
  onSelectTask: (id: string) => void;
  onOpenTask: (taskId: string) => void;
  onComplete?: (task: Task) => void;
  onFocus?: (task: Task) => void;
  onReschedule?: (task: Task, dueDate: string) => void;
  onMoveQuadrant?: (task: Task, quadrant: EisenhowerQuadrant) => void;
}

function TaskCard({ uid, row, field, todayKey, moveOpen, onToggleMove, onClose, onSelectTask, onOpenTask, onComplete, onFocus, onReschedule, onMoveQuadrant }: TaskCardProps) {
  const { task, assessment } = row;
  const blockerOnMap = row.blockers.find((blocker) => field.byId.has(blocker.id));
  return (
    <article className="tf-card" data-q={row.quadrant} aria-labelledby={`${uid}-card`}>
      <div className="tf-card__top">
        <span className="pf-badge" data-band={assessment.band}>{BAND_META[assessment.band].label}</span>
        <span className="tf-card__quad">{quadrantLabel(row.quadrant)}</span>
        <button type="button" className="tf-card__close" onClick={onClose}>
          <X size={16} weight="bold" aria-hidden="true" />
          <span className="sr-only">بستن کارت</span>
        </button>
      </div>
      <h3 id={`${uid}-card`} className="tf-card__title">{task.title}</h3>
      <dl className="tf-card__facts">
        <div><dt>امتیاز</dt><dd>{fa(assessment.score)} از ۱۰۰</dd></div>
        <div><dt>موعد</dt><dd data-kind={row.due.kind}>{row.due.label}</dd></div>
        {row.subtasks && <div><dt>زیرکار</dt><dd>{fa(row.subtasks.done)} از {fa(row.subtasks.total)}</dd></div>}
        {!row.subtasks && task.estimateMin ? <div><dt>تخمین</dt><dd>{fa(task.estimateMin)} دقیقه</dd></div> : null}
      </dl>
      <p className="tf-card__why">چرا این ارتفاع: {explainAssessment(assessment, 3)}</p>
      {row.blocked && (
        <p className="tf-card__note" data-kind="blocked">
          منتظر {row.blockers.slice(0, 2).map((blocker) => `«${blocker.title}»`).join(' و ')} است.
          {blockerOnMap && (
            <button type="button" className="tf-link" onClick={() => onSelectTask(blockerOnMap.id)}>رفتن به «{blockerOnMap.title}»</button>
          )}
        </p>
      )}
      {assessment.unblocks > 0 && <p className="tf-card__note">{fa(assessment.unblocks)} کار منتظر این است.</p>}
      <div className="tf-card__actions">
        {onComplete && (
          <button type="button" className="pf-btn pf-btn--primary" onClick={() => onComplete(task)}>
            <Check size={16} aria-hidden="true" />
            <span>انجام شد</span>
          </button>
        )}
        {onFocus && !row.blocked && (
          <button type="button" className="pf-btn" onClick={() => onFocus(task)}>
            <Timer size={16} aria-hidden="true" />
            <span>تمرکز روی این</span>
          </button>
        )}
        {onReschedule && canMoveToTomorrow(row) && (
          <button type="button" className="pf-btn" onClick={() => onReschedule(task, tomorrowOf(todayKey))}>
            <Calendar size={16} aria-hidden="true" />
            <span>{row.due.kind === 'none' ? 'برای فردا' : 'فردا'}</span>
          </button>
        )}
        <button type="button" className="pf-btn" onClick={() => onOpenTask(task.id)}>باز کردن</button>
        {onMoveQuadrant && (
          <button type="button" className="pf-btn" aria-expanded={moveOpen} onClick={onToggleMove}>
            <ArrowLeftRight size={16} aria-hidden="true" />
            <span>ناحیهٔ دیگر</span>
          </button>
        )}
      </div>
      {moveOpen && onMoveQuadrant && (
        <div className="tf-card__move" role="group" aria-label="انتقال به ناحیهٔ دیگر">
          <p className="tf-card__fine">ناحیه تصمیم خودت است؛ نقشه هیچ کاری را خودش جابه‌جا نمی‌کند.</p>
          {QUADRANTS.filter((q) => q !== row.quadrant).map((q) => (
            <button key={q} type="button" className="tf-move" data-q={q} onClick={() => onMoveQuadrant(task, q)}>
              <span className="tf-quad__dot" aria-hidden="true" />
              <span>{quadrantLabel(q)}</span>
              <span className="tf-move__note">{QUADRANT_FIELD[q].note}</span>
            </button>
          ))}
        </div>
      )}
    </article>
  );
}

/* ---------------------------------------------------------------------------
   The no-WebGL picture: the same field drawn as an oblique SVG, with the same
   colours and marks, rising once where motion is welcome. Decorative for
   assistive tech: the list, the card and the table carry the content.
   --------------------------------------------------------------------------- */
const FX = (x: number, z: number) => 160 + x * 126 * (1 + 0.1 * z);
const FY = (z: number) => 104 + z * 62;

function TaskFieldFallback({ field, selectedQ, selectedId }: { field: TaskFieldData; selectedQ: EisenhowerQuadrant | null; selectedId: string | null }) {
  const tile = (q: EisenhowerQuadrant) => {
    const { urgent, important } = QUADRANT_FIELD[q];
    const x0 = urgent ? 0.03 : -1;
    const x1 = urgent ? 1 : -0.03;
    const z0 = important ? -1 : 0.03;
    const z1 = important ? -0.03 : 1;
    return [[x0, z0], [x1, z0], [x1, z1], [x0, z1]].map(([x, z]) => `${FX(x, z).toFixed(1)},${FY(z).toFixed(1)}`).join(' ');
  };
  const rows = [...field.drawn].sort((a, b) => a.z - b.z);
  const at = new Map(rows.map((row) => [row.id, row]));
  const top = (row: FieldTask) => FY(row.z) - Math.max(3, row.height * 66);
  return (
    <svg className="tf-fallback" viewBox="0 0 320 200" aria-hidden="true" focusable="false">
      {QUADRANTS.map((q) => (
        <polygon key={q} className="tf-fallback__tile" data-q={q} data-quadrant={q} data-selected={selectedQ === q ? 'true' : undefined} data-dim={selectedQ && selectedQ !== q ? 'true' : undefined} points={tile(q)} />
      ))}
      <line className="tf-fallback__axis" x1={FX(-1.04, 0)} x2={FX(1.04, 0)} y1={FY(0)} y2={FY(0)} />
      <line className="tf-fallback__axis" x1={FX(0, -1.04)} x2={FX(0, 1.04)} y1={FY(-1.04)} y2={FY(1.04)} />
      {rows.map((row, index) => {
        const cx = FX(row.x, row.z);
        const base = FY(row.z);
        const w = Math.max(5, field.footprint * 126 * (1 + 0.1 * row.z) * 0.92);
        const h = Math.max(3, row.height * 66);
        const fill = row.subtasks ? row.subtasks.done / row.subtasks.total : 1;
        const ring = row.due.kind === 'overdue' ? 'overdue' : row.due.kind === 'today' ? 'today' : null;
        return (
          <g
            key={row.id}
            className="tf-fallback__pillar"
            data-q={row.quadrant}
            data-task-id={row.id}
            data-quadrant={row.quadrant}
            data-blocked={row.blocked ? 'true' : undefined}
            data-selected={selectedId === row.id ? 'true' : undefined}
            data-dim={(selectedQ && selectedQ !== row.quadrant) || (selectedId && selectedId !== row.id) ? 'true' : undefined}
            style={{ animationDelay: `${Math.min(index * 22, 800)}ms` }}
          >
            {ring && <ellipse className="tf-fallback__ring" data-kind={ring} cx={cx.toFixed(1)} cy={base.toFixed(1)} rx={(w * 0.95).toFixed(1)} ry={(w * 0.4).toFixed(1)} />}
            <rect className="tf-fallback__glass" x={(cx - w / 2).toFixed(1)} y={(base - h).toFixed(1)} width={w.toFixed(1)} height={h.toFixed(1)} rx="1.5" />
            {!row.blocked && fill > 0 && <rect className="tf-fallback__body" x={(cx - w / 2).toFixed(1)} y={(base - h * fill).toFixed(1)} width={w.toFixed(1)} height={(h * fill).toFixed(1)} rx="1.5" />}
            <ellipse className="tf-fallback__cap" data-progress={row.inProgress ? 'true' : undefined} cx={cx.toFixed(1)} cy={(base - h).toFixed(1)} rx={(w / 2).toFixed(1)} ry={(w / 4).toFixed(1)} />
          </g>
        );
      })}
      {rows.filter((row) => row.blocked).flatMap((row) => row.blockers.filter((blocker) => at.has(blocker.id)).map((blocker) => {
        const other = at.get(blocker.id)!;
        return <line key={`${row.id}-${blocker.id}`} className="tf-fallback__thread" x1={FX(row.x, row.z).toFixed(1)} y1={top(row).toFixed(1)} x2={FX(other.x, other.z).toFixed(1)} y2={top(other).toFixed(1)} />;
      }))}
    </svg>
  );
}
