import { useMemo, type CSSProperties } from 'react';
import { useLiveQuery } from 'dexie-react-hooks';
import { useOptionalApp } from '@/context/AppContext';
import { db } from '@/lib/db';
import { getTodayKey } from '@/lib/date';
import { fa } from '@/lib/persianDigits';
import { useSettings, visibleChildren, visibleRows } from '@/lib/queries';
import { sectionIntel, type IntelConfidence, type IntelInput, type IntelKind } from '@/lib/sectionIntel';
import { useEffectiveMotion } from '@/lib/useEffectiveMotion';
import { useMinuteStamp } from '@/components/scenes/useMinuteClock';
import type { NavTab } from '@/types/domain';

const KIND_LABEL: Record<IntelKind, string> = {
  alert: 'هشدار هوشمند',
  suggestion: 'پیشنهاد',
  forecast: 'پیش‌بینی',
  pattern: 'الگو',
  learning: 'در حال یادگیری',
};

const CONFIDENCE_LABEL: Record<IntelConfidence, string> = {
  high: 'اطمینان بالا',
  medium: 'اطمینان متوسط',
  low: 'اطمینان کم',
};

type IntelRows = Pick<IntelInput, 'tasks' | 'habits' | 'habitLogs' | 'sessions' | 'projects' | 'stages' | 'notes'>;
type RowKind = keyof IntelRows;

/** The tables each room's engine reads (lib/sectionIntel); nothing else is loaded. */
const ROOM_ROWS: Record<NavTab, readonly RowKind[]> = {
  dashboard: ['tasks', 'habits', 'habitLogs', 'sessions'],
  planner: ['tasks', 'sessions'],
  assistant: ['tasks', 'habits', 'habitLogs', 'sessions'],
  tasks: ['tasks'],
  habits: ['habits', 'habitLogs'],
  focus: ['sessions'],
  motivation: ['tasks', 'sessions'],
  projects: ['projects', 'stages', 'tasks'],
  calendar: ['tasks'],
  analytics: ['tasks', 'sessions'],
  settings: ['tasks', 'habits', 'habitLogs', 'sessions', 'projects', 'stages', 'notes'],
  knowledge: ['notes'],
};

const NO_ROWS: IntelRows = { tasks: [], habits: [], habitLogs: [], sessions: [], projects: [], stages: [], notes: [] };

/**
 * One live query per lens, reading only what the room needs and honouring the
 * sample-data visibility exactly like the rooms themselves (lib/queries).
 * Dexie re-runs it when any table it read changes.
 */
async function loadRows(section: NavTab): Promise<IntelRows> {
  const wants = new Set(ROOM_ROWS[section] ?? ROOM_ROWS.dashboard);
  const [tasks, habits, habitLogs, sessions, projects, stages, notes] = await Promise.all([
    wants.has('tasks') ? visibleRows(db.tasks) : NO_ROWS.tasks,
    wants.has('habits') ? visibleRows(db.habits) : NO_ROWS.habits,
    wants.has('habitLogs') ? visibleChildren(db.habitLogs, db.habits, (row) => row.habitId) : NO_ROWS.habitLogs,
    wants.has('sessions') ? visibleRows(db.focusSessions) : NO_ROWS.sessions,
    wants.has('projects') ? visibleRows(db.projects) : NO_ROWS.projects,
    wants.has('stages') ? visibleChildren(db.projectStages, db.projects, (row) => row.projectId) : NO_ROWS.stages,
    wants.has('notes') ? db.knowledgeNotes.toArray() : NO_ROWS.notes,
  ]);
  return { tasks, habits, habitLogs, sessions, projects, stages, notes };
}

/**
 * The room's smart lens: up to three on-device signals (alert, suggestion,
 * forecast, pattern) with a meter, an honest confidence and a «چرا؟» that
 * shows the evidence. All computation is local (lib/sectionIntel) and the
 * prediction refreshes once a minute; nothing leaves the device.
 */
export function SmartLens({ section, className = '' }: { section: NavTab; className?: string }) {
  // Pages are also rendered standalone (tests, previews): read the settings row
  // directly and offer navigation only when the app shell is there to do it.
  const navigate = useOptionalApp()?.setActiveTab;
  const settings = useSettings();
  // `undefined` until the first read lands: the lens waits instead of flashing
  // "still learning" cards computed from empty tables.
  const rows = useLiveQuery(() => loadRows(section), [section]);
  const motion = useEffectiveMotion(settings);
  const minute = useMinuteStamp();

  const signals = useMemo(() => {
    if (!rows) return [];
    const now = new Date(minute * 60_000);
    return sectionIntel(section, { now, todayKey: getTodayKey(now), ...rows, settings, motion });
  }, [section, minute, rows, settings, motion]);

  if (!signals.length) return null;
  const lead = signals[0];

  return (
    <section className={`smart-lens ${className}`} data-lens={section} data-lead={lead.kind} aria-label="لنز هوشمند">
      <div className="smart-lens__head">
        <span className="smart-lens__core" aria-hidden="true">
          <i />
          <i />
          <i />
        </span>
        <div className="smart-lens__heading">
          <h2 className="smart-lens__title">لنز هوشمند</h2>
          <p className="smart-lens__sub">تحلیل روی همین دستگاه · بی‌نیاز از اینترنت</p>
        </div>
        <span className="smart-lens__count" aria-hidden="true">{fa(signals.length)}</span>
      </div>
      <ul className="smart-lens__list" data-count={signals.length}>
        {signals.map((signal, index) => (
          <li
            key={signal.id}
            className="smart-lens__card"
            data-signal={signal.id}
            data-kind={signal.kind}
            data-confidence={signal.confidence}
            style={{ '--i': index } as CSSProperties}
          >
            <div className="smart-lens__meta">
              <span className="smart-lens__kind">{KIND_LABEL[signal.kind]}</span>
              <span className="smart-lens__confidence">{CONFIDENCE_LABEL[signal.confidence]}</span>
            </div>
            <p className="smart-lens__headline">{signal.title}</p>
            <p className="smart-lens__detail">{signal.detail}</p>
            {typeof signal.meter === 'number' && (
              <span className="smart-lens__meter" aria-hidden="true">
                <span style={{ transform: `scaleX(${Math.min(1, Math.max(0.02, signal.meter)).toFixed(3)})` }} />
              </span>
            )}
            <div className="smart-lens__foot">
              <details className="smart-lens__why">
                <summary>چرا؟</summary>
                <p>{signal.why}</p>
              </details>
              {navigate && signal.action && signal.action.tab !== section && (
                <button type="button" className="smart-lens__action" onClick={() => navigate(signal.action!.tab)}>
                  {signal.action.label}
                </button>
              )}
            </div>
          </li>
        ))}
      </ul>
    </section>
  );
}
