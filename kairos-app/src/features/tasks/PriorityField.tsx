import { useMemo, useState } from 'react';
import type { Goal, Task } from '@/types/domain';
import { Check, ChevronDown, Pulse, Timer } from '@/components/ui/icons';
import { BAND_META, explainAssessment, type PriorityAssessment, type PriorityBand, rankTasks, workloadToday } from '@/lib/priorityModel';
import { fa } from '@/lib/persianDigits';

/**
 * The priority field: what to do next and exactly why. It ranks open tasks with
 * the explainable model in lib/priorityModel (importance first, then urgency,
 * dependencies, effort, momentum and the day's load) and never edits a task —
 * the user's own priority, quadrant and dates stay as they set them.
 */

export const BAND_ORDER: PriorityBand[] = ['now', 'next', 'later', 'blocked'];

interface PriorityFieldProps {
  tasks: Task[];
  goals: Goal[];
  todayKey: string;
  capacityMinutes: number;
  band: PriorityBand | 'all';
  onBand: (band: PriorityBand | 'all') => void;
  onOpen: (task: Task) => void;
  onComplete: (task: Task) => void;
  onFocus: (task: Task) => void;
}

export function usePriorityRanking(tasks: Task[], goals: Goal[], todayKey: string, capacityMinutes: number) {
  return useMemo(() => {
    const ranked = rankTasks(tasks, { todayKey, goals, capacityMinutes });
    const byId = new Map<string, PriorityAssessment>(ranked.map((row) => [row.task.id, row]));
    return { ranked, byId };
  }, [tasks, goals, todayKey, capacityMinutes]);
}

export function PriorityField({ tasks, goals, todayKey, capacityMinutes, band, onBand, onOpen, onComplete, onFocus }: PriorityFieldProps) {
  const { ranked } = usePriorityRanking(tasks, goals, todayKey, capacityMinutes);
  const [why, setWhy] = useState(false);
  const top = ranked.find((row) => row.band !== 'blocked') ?? null;
  const counts = useMemo(() => {
    const result: Record<PriorityBand, number> = { now: 0, next: 0, later: 0, blocked: 0 };
    for (const row of ranked) result[row.band] += 1;
    return result;
  }, [ranked]);
  const load = useMemo(() => workloadToday(tasks, todayKey, capacityMinutes), [tasks, todayKey, capacityMinutes]);

  if (ranked.length === 0) return null;

  return (
    <section className="pf-field flagship-panel" aria-labelledby="pf-title">
      <div className="pf-head">
        <h2 id="pf-title" className="pf-h2">میدان اولویت</h2>
        <span className="pf-load" data-over={load.overloaded ? 'true' : undefined}>
          <Pulse size={14} aria-hidden="true" />
          برنامهٔ امروز {fa(load.plannedMinutes)} از {fa(load.capacityMinutes)} دقیقه
          {load.unestimated > 0 ? `، ${fa(load.unestimated)} کار بدون تخمین (۳۰ دقیقه حساب شد)` : ''}
        </span>
      </div>

      {top && (
        <article className="pf-pick" data-band={top.band} aria-labelledby="pf-pick-title">
          <div className="pf-pick__top">
            <span className="pf-badge" data-band={top.band}>{BAND_META[top.band].label}</span>
            <span className="pf-score" aria-label={`امتیاز ${fa(top.score)} از ۱۰۰`}>{fa(top.score)}</span>
          </div>
          <p className="pf-eyebrow">پیشنهاد بعدی</p>
          <h3 id="pf-pick-title" className="pf-pick__title">{top.task.title}</h3>
          <p className="pf-why">چرا: {explainAssessment(top, 3)}</p>
          <button type="button" className="pf-more" aria-expanded={why} onClick={() => setWhy((value) => !value)}>
            <span>{why ? 'بستن جزئیات امتیاز' : 'جزئیات امتیاز'}</span>
            <ChevronDown size={14} aria-hidden="true" />
          </button>
          {why && (
            <ul className="pf-factors" aria-label="سهم هر عامل در امتیاز">
              {top.factors.map((factor) => (
                <li key={factor.id} data-tone={factor.tone}>
                  <span>{factor.label}</span>
                  <span className="pf-points">{factor.points > 0 ? `+${fa(factor.points)}` : factor.points < 0 ? `−${fa(-factor.points)}` : '—'}</span>
                </li>
              ))}
            </ul>
          )}
          <div className="pf-actions">
            <button type="button" className="pf-btn pf-btn--primary" onClick={() => onFocus(top.task)}>
              <Timer size={16} aria-hidden="true" />
              <span>شروع تمرکز روی این</span>
            </button>
            <button type="button" className="pf-btn" onClick={() => onComplete(top.task)}>
              <Check size={16} aria-hidden="true" />
              <span>انجام شد</span>
            </button>
            <button type="button" className="pf-btn" onClick={() => onOpen(top.task)}>باز کردن</button>
          </div>
        </article>
      )}

      <div className="pf-bands" role="group" aria-label="صافی اولویت">
        <button type="button" className="pf-band" aria-pressed={band === 'all'} onClick={() => onBand('all')}>
          <span className="pf-band__label">همه</span>
          <span className="pf-band__count">{fa(ranked.length)}</span>
        </button>
        {BAND_ORDER.map((id) => (
          <button key={id} type="button" className="pf-band" data-band={id} aria-pressed={band === id} disabled={counts[id] === 0 && band !== id} onClick={() => onBand(band === id ? 'all' : id)}>
            <span className="pf-band__label">{BAND_META[id].label}</span>
            <span className="pf-band__count">{fa(counts[id])}</span>
          </button>
        ))}
      </div>
      <p className="pf-fine">فقط پیشنهاد است: اولویت، ناحیه و موعدی که خودت گذاشته‌ای دست نمی‌خورد.</p>
    </section>
  );
}

/** The one-line reason shown under a task when the list is ordered by priority. */
export function PriorityBadge({ assessment }: { assessment: PriorityAssessment }) {
  return (
    <span className="pf-row">
      <span className="pf-badge" data-band={assessment.band}>{BAND_META[assessment.band].label}</span>
      <span className="pf-row__why">{explainAssessment(assessment, 2)}</span>
    </span>
  );
}
