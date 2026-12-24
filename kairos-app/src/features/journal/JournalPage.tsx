import { useEffect, useMemo, useRef, useState } from 'react';
import type { JournalMoment, JournalMomentKind, JournalMomentLinks } from '@/types/domain';
import { FlagshipHero } from '@/components/ui/FlagshipHero';
import { ConfirmDeleteButton } from '@/components/ui/ConfirmDeleteButton';
import {
  ChevronLeft, ChevronRight, ClockCounterClockwise, Edit3, Feather, LinkSimple, NotePencil, Plus, Quotes, Search, Star, Trash2,
} from '@/components/ui/icons';
import { useApp } from '@/context/AppContext';
import { upsertJournalEntry } from '@/lib/db';
import { addDays, formatJalaaliFull, formatJalaaliShort, getPersianWeekdayIndex, getTodayKey, PERSIAN_WEEKDAYS_SHORT } from '@/lib/date';
import { computeJournalStats, MOODS } from '@/lib/journal';
import { ENERGY_LEVELS, MOMENT_KIND_ORDER, MOMENT_KINDS, momentClock, momentDateKey, reflectionPrompt, searchJournal, summarizeDay } from '@/lib/journalModel';
import { addMoment, deleteMoment, toggleMomentImportant, updateMoment } from '@/lib/journalMoments';
import { clearJournalDay, JOURNAL_DAY_EVENT, peekJournalDay } from '@/lib/journalFocus';
import { fa } from '@/lib/persianDigits';
import { useFocusSessions, useHabitLogs, useHabits, useJournal, useJournalMoments, useTasks } from '@/lib/queries';
import { sectionEyebrow } from '@/lib/sections';
import { JournalSheet } from './JournalSheet';

/**
 * The journal room: one page per day. The day's own mood and energy, what
 * really happened (counted from tasks, habits and focus), one honest question,
 * and a timeline of moments in the user's words. Moments keep their earlier
 * wording when edited; nothing here writes text the user did not write.
 */

const faDate = (value: string) => value.replace(/\d+/g, (digit) => fa(digit));

function dayTitle(dateKey: string, todayKey: string): string {
  if (dateKey === todayKey) return 'امروز';
  if (dateKey === addDays(todayKey, -1)) return 'دیروز';
  const info = formatJalaaliFull(dateKey);
  return `${info.weekday} ${fa(info.day)} ${info.month}`;
}

export function JournalPage() {
  const { pushToast, setActiveTab, settings } = useApp();
  const todayKey = getTodayKey();
  const [dateKey, setDateKey] = useState(() => peekJournalDay() ?? todayKey);
  const entries = useJournal();
  const moments = useJournalMoments();
  const tasks = useTasks();
  const habits = useHabits();
  const habitLogs = useHabitLogs();
  const focusSessions = useFocusSessions();
  const [sheetOpen, setSheetOpen] = useState(false);
  const timelineRef = useRef<HTMLElement>(null);

  useEffect(() => {
    clearJournalDay();
    const onDay = (event: Event) => {
      const next = (event as CustomEvent<string>).detail;
      if (typeof next === 'string') {
        setDateKey(next);
        clearJournalDay();
      }
    };
    window.addEventListener(JOURNAL_DAY_EVENT, onDay);
    return () => window.removeEventListener(JOURNAL_DAY_EVENT, onDay);
  }, []);

  const entry = entries.find((row) => row.dateKey === dateKey) ?? null;
  const stats = useMemo(() => computeJournalStats(entries, todayKey), [entries, todayKey]);
  const summary = useMemo(
    () => summarizeDay(dateKey, { tasks, habits, habitLogs, focusSessions, moments, entry }),
    [dateKey, tasks, habits, habitLogs, focusSessions, moments, entry]
  );
  const weekMoments = useMemo(() => moments.filter((row) => row.dateKey > addDays(todayKey, -7)).length, [moments, todayKey]);
  const prompt = dateKey === todayKey ? reflectionPrompt(summary, { focusGoal: settings.dailyFocusGoalMinutes, hour: new Date().getHours() }) : null;

  const strip = useMemo(() => {
    const keys = Array.from({ length: 14 }, (_, i) => addDays(todayKey, -(13 - i)));
    if (!keys.includes(dateKey)) keys.unshift(dateKey);
    const moodByDay = new Map(entries.map((row) => [row.dateKey, row.mood]));
    const countByDay = new Map<string, number>();
    for (const moment of moments) countByDay.set(moment.dateKey, (countByDay.get(moment.dateKey) ?? 0) + 1);
    return keys.map((key) => ({ key, mood: moodByDay.get(key) ?? null, count: countByDay.get(key) ?? 0 }));
  }, [todayKey, dateKey, entries, moments]);

  const stripRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    stripRef.current?.querySelector<HTMLElement>('[aria-current="date"]')?.scrollIntoView?.({ block: 'nearest', inline: 'center' });
  }, [dateKey]);

  const setMood = async (mood: number) => {
    try {
      await upsertJournalEntry(dateKey, { mood });
    } catch {
      pushToast({ title: 'حال روز ثبت نشد', description: 'دوباره امتحان کن؛ چیزی تغییر نکرد.', tone: 'warning' });
    }
  };
  const setEnergy = async (energy: number) => {
    if (!entry) return;
    try {
      await upsertJournalEntry(dateKey, { energy });
    } catch {
      pushToast({ title: 'انرژی روز ثبت نشد', description: 'دوباره امتحان کن؛ چیزی تغییر نکرد.', tone: 'warning' });
    }
  };

  const goDay = (delta: number) => {
    const next = addDays(dateKey, delta);
    if (next > todayKey) return;
    setDateKey(next);
  };

  return (
    <div className="jr-page space-y-4 pb-2">
      <FlagshipHero
        section="journal"
        icon={NotePencil}
        eyebrow={sectionEyebrow('journal')}
        title="ژورنال"
        meta={<span>روزهایت به زبان خودت؛ فقط روی همین دستگاه.</span>}
        stats={[
          { label: 'زنجیرهٔ نوشتن', value: <>{fa(stats.streak)}<span className="flagship-unit">روز</span></>, tone: 'accent' },
          { label: 'لحظه‌های هفته', value: fa(weekMoments) },
          { label: 'روزهای نوشته‌شده', value: fa(stats.total) },
        ]}
      />

      <nav className="jr-days" aria-label="روزهای ژورنال">
        <button type="button" className="jr-days__step" onClick={() => goDay(-1)}>
          <ChevronRight size={18} aria-hidden="true" />
          <span>روز قبل</span>
        </button>
        <div ref={stripRef} className="jr-days__strip">
          {strip.map((day) => {
            const mood = day.mood ? MOODS.find((row) => row.value === day.mood) : null;
            return (
              <button
                key={day.key}
                type="button"
                className="jr-day"
                aria-current={day.key === dateKey ? 'date' : undefined}
                data-mood={day.mood ?? undefined}
                onClick={() => setDateKey(day.key)}
              >
                <span className="jr-day__wd">{day.key === todayKey ? 'امروز' : PERSIAN_WEEKDAYS_SHORT[getPersianWeekdayIndex(day.key)]}</span>
                <span className="jr-day__num">{faDate(formatJalaaliShort(day.key).split(' ')[0])}</span>
                <span className="jr-day__marks" aria-hidden="true">
                  {mood && <span className="jr-day__mood" />}
                  {day.count > 0 && <span className="jr-day__count">{fa(day.count)}</span>}
                </span>
                <span className="sr-only">{mood ? `، حال ${mood.label}` : ''}{day.count ? `، ${fa(day.count)} لحظه` : ''}</span>
              </button>
            );
          })}
        </div>
        <button type="button" className="jr-days__step" onClick={() => goDay(1)} disabled={dateKey >= todayKey}>
          <span>روز بعد</span>
          <ChevronLeft size={18} aria-hidden="true" />
        </button>
      </nav>

      <section className="jr-day-panel flagship-panel" aria-labelledby="jr-day-title">
        <div className="jr-day-panel__head">
          <h2 id="jr-day-title" className="jr-h2">{dayTitle(dateKey, todayKey)}</h2>
          <span className="jr-muted">{faDate(formatJalaaliFull(dateKey).compact)}</span>
          {dateKey !== todayKey && (
            <button type="button" className="jr-chip" onClick={() => setDateKey(todayKey)}>برگشت به امروز</button>
          )}
        </div>

        <div className="jr-scales">
          <div role="group" aria-label="حال روز" className="jr-scale">
            <span className="jr-scale__label">حال</span>
            {MOODS.map((option) => (
              <button key={option.value} type="button" className="jr-pill" aria-pressed={entry?.mood === option.value} onClick={() => void setMood(option.value)}>
                {option.label}
              </button>
            ))}
          </div>
          <div role="group" aria-label="انرژی روز" className="jr-scale">
            <span className="jr-scale__label">انرژی</span>
            {ENERGY_LEVELS.map((option) => (
              <button key={option.value} type="button" className="jr-pill" disabled={!entry} aria-pressed={entry?.energy === option.value} onClick={() => void setEnergy(option.value)}>
                {option.label}
              </button>
            ))}
          </div>
          {!entry && <p className="jr-hint">اول حال روز را انتخاب کن؛ انرژی بدون آن ثبت نمی‌شود تا چیزی به جای تو حدس زده نشود.</p>}
        </div>

        <DaySummaryView summary={summary} onOpen={setActiveTab} />

        {prompt && (
          <div className="jr-prompt">
            <Quotes size={18} aria-hidden="true" />
            <p>{prompt}</p>
          </div>
        )}

        <div className="jr-entry">
          <div className="jr-entry__text">
            <span className="jr-scale__label">یادداشت روز</span>
            {entry?.highlight || entry?.note ? (
              <>
                {entry.highlight && <p className="jr-entry__highlight">{entry.highlight}</p>}
                {entry.note && <p className="jr-entry__note">{entry.note}</p>}
              </>
            ) : (
              <p className="jr-muted">هنوز چیزی برای این روز ننوشته‌ای.</p>
            )}
          </div>
          <button type="button" className="jr-chip" onClick={() => setSheetOpen(true)}>
            <Edit3 size={16} aria-hidden="true" />
            <span>{entry?.highlight || entry?.note ? 'ویرایش یادداشت' : 'نوشتن یادداشت'}</span>
          </button>
        </div>
      </section>

      <MomentComposer key={dateKey} dateKey={dateKey} todayKey={todayKey} summary={summary} prompt={prompt} />

      <section ref={timelineRef} className="jr-timeline" aria-labelledby="jr-timeline-title">
        <h2 id="jr-timeline-title" className="jr-h2">لحظه‌های {dayTitle(dateKey, todayKey)}</h2>
        {summary.moments.length === 0 ? (
          <p className="jr-empty">
            <Feather size={18} aria-hidden="true" />
            <span>هنوز لحظه‌ای ثبت نشده. یک برد کوچک یا یک فکر کافی است.</span>
          </p>
        ) : (
          <ol className="jr-timeline__list">
            {summary.moments.map((moment) => (
              <MomentCard key={moment.id} moment={moment} tasks={tasks} habits={habits} />
            ))}
          </ol>
        )}
      </section>

      <JournalSearch
        onPick={(day) => {
          setDateKey(day);
          window.requestAnimationFrame(() => timelineRef.current?.scrollIntoView?.({ block: 'start' }));
        }}
        todayKey={todayKey}
      />

      <JournalSheet open={sheetOpen} dateKey={dateKey} entry={entry} onClose={() => setSheetOpen(false)} />
    </div>
  );
}

function DaySummaryView({ summary, onOpen }: { summary: ReturnType<typeof summarizeDay>; onOpen: (tab: 'tasks' | 'habits' | 'focus') => void }) {
  const items = [
    { id: 'tasks' as const, label: 'کار انجام‌شده', value: fa(summary.tasksDone.length) },
    { id: 'habits' as const, label: 'عادت', value: summary.habitsScheduled ? `${fa(summary.habitsScheduledDone)} از ${fa(summary.habitsScheduled)}` : fa(summary.habitsDone.length) },
    { id: 'focus' as const, label: 'دقیقهٔ تمرکز', value: fa(summary.focusMinutes) },
  ];
  return (
    <div className="jr-summary">
      <span className="jr-scale__label">آنچه واقعاً گذشت</span>
      <div className="jr-summary__grid">
        {items.map((item) => (
          <button key={item.id} type="button" className="jr-stat" onClick={() => onOpen(item.id)}>
            <span className="jr-stat__value">{item.value}</span>
            <span className="jr-stat__label">{item.label}</span>
          </button>
        ))}
      </div>
      {summary.tasksDone.length > 0 && (
        <ul className="jr-summary__list" aria-label="کارهای تمام‌شده">
          {summary.tasksDone.slice(0, 4).map((task) => <li key={task.id}>{task.title}</li>)}
          {summary.tasksDone.length > 4 && <li className="jr-muted">و {fa(summary.tasksDone.length - 4)} کار دیگر</li>}
        </ul>
      )}
      {summary.postponed.length > 0 && (
        <p className="jr-muted">عقب‌افتاده در این روز: {summary.postponed.slice(0, 2).map((task) => `«${task.title}»`).join('، ')}</p>
      )}
    </div>
  );
}

function MomentComposer({ dateKey, todayKey, summary, prompt }: { dateKey: string; todayKey: string; summary: ReturnType<typeof summarizeDay>; prompt: string | null }) {
  const { pushToast } = useApp();
  const [kind, setKind] = useState<JournalMomentKind>('moment');
  const [text, setText] = useState('');
  const [important, setImportant] = useState(false);
  const [links, setLinks] = useState<JournalMomentLinks>({});
  const [saving, setSaving] = useState(false);
  const fieldId = 'jr-compose-text';

  const linkable = [
    ...summary.tasksDone.slice(0, 6).map((task) => ({ key: 'taskIds' as const, id: task.id, label: task.title })),
    ...summary.habitsDone.slice(0, 6).map((habit) => ({ key: 'habitIds' as const, id: habit.id, label: habit.name })),
    ...summary.focusSessions.slice(0, 4).map((session) => ({ key: 'focusSessionIds' as const, id: session.id, label: `تمرکز ${fa(Math.round(session.durationSeconds ? session.durationSeconds / 60 : session.durationMinutes))} دقیقه` })),
  ];
  const toggleLink = (key: keyof JournalMomentLinks, id: string) => {
    setLinks((current) => {
      const list = current[key] ?? [];
      return { ...current, [key]: list.includes(id) ? list.filter((value) => value !== id) : [...list, id] };
    });
  };

  const save = async () => {
    if (!text.trim() || saving) return;
    setSaving(true);
    try {
      // A moment for another day keeps that day; for today it carries the real time.
      const at = dateKey === todayKey ? undefined : new Date(`${dateKey}T12:00:00`).toISOString();
      await addMoment({ kind, text, important, links, at });
      setText('');
      setImportant(false);
      setLinks({});
      pushToast({ title: 'لحظه ثبت شد', description: MOMENT_KINDS[kind].label, tone: 'success' });
    } catch {
      pushToast({ title: 'لحظه ثبت نشد', description: 'متن هنوز اینجاست؛ دوباره امتحان کن.', tone: 'warning' });
    } finally {
      setSaving(false);
    }
  };

  return (
    <section className="jr-compose flagship-panel" aria-labelledby="jr-compose-title">
      <h2 id="jr-compose-title" className="jr-h2">لحظهٔ تازه</h2>
      <div role="group" aria-label="نوع لحظه" className="jr-kinds">
        {MOMENT_KIND_ORDER.map((value) => (
          <button key={value} type="button" className="jr-pill" data-kind={value} aria-pressed={kind === value} onClick={() => setKind(value)}>
            {MOMENT_KINDS[value].label}
          </button>
        ))}
      </div>
      <label htmlFor={fieldId} className="sr-only">متن لحظه</label>
      <textarea
        id={fieldId}
        className="jr-textarea"
        rows={3}
        value={text}
        maxLength={20000}
        placeholder={kind === 'reflection' && prompt ? prompt : MOMENT_KINDS[kind].hint}
        onChange={(event) => setText(event.target.value)}
      />
      {linkable.length > 0 && (
        <div className="jr-links" role="group" aria-label="پیوند به کارها، عادت‌ها و تمرکز همین روز">
          <LinkSimple size={16} aria-hidden="true" />
          {linkable.map((item) => (
            <button key={`${item.key}:${item.id}`} type="button" className="jr-link" aria-pressed={(links[item.key] ?? []).includes(item.id)} onClick={() => toggleLink(item.key, item.id)}>
              {item.label}
            </button>
          ))}
        </div>
      )}
      <div className="jr-compose__foot">
        <button type="button" className="jr-chip" aria-pressed={important} onClick={() => setImportant((value) => !value)}>
          <Star size={16} weight={important ? 'fill' : 'regular'} aria-hidden="true" />
          <span>مهم</span>
        </button>
        <button type="button" className="jr-save" disabled={!text.trim() || saving} onClick={() => void save()}>
          <Plus size={16} aria-hidden="true" />
          <span>{saving ? 'در حال ثبت' : 'ثبت لحظه'}</span>
        </button>
      </div>
    </section>
  );
}

function MomentCard({ moment, tasks, habits }: { moment: JournalMoment; tasks: ReturnType<typeof useTasks>; habits: ReturnType<typeof useHabits> }) {
  const { pushToast } = useApp();
  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState(moment.text);
  const [showHistory, setShowHistory] = useState(false);
  const taskNames = (moment.links?.taskIds ?? []).map((id) => tasks.find((task) => task.id === id)?.title).filter(Boolean) as string[];
  const habitNames = (moment.links?.habitIds ?? []).map((id) => habits.find((habit) => habit.id === id)?.name).filter(Boolean) as string[];
  const revisions = moment.revisions ?? [];
  const fieldId = `jr-edit-${moment.id}`;

  const save = async () => {
    if (!draft.trim()) return;
    try {
      await updateMoment(moment.id, { text: draft });
      setEditing(false);
    } catch {
      pushToast({ title: 'ویرایش ثبت نشد', description: 'متن قبلی سر جایش ماند.', tone: 'warning' });
    }
  };

  return (
    <li className="jr-moment" data-kind={moment.kind} data-important={moment.important ? 'true' : undefined}>
      <div className="jr-moment__rail" aria-hidden="true" />
      <div className="jr-moment__body">
        <div className="jr-moment__head">
          <span className="jr-moment__kind">{MOMENT_KINDS[moment.kind].label}</span>
          <time className="jr-moment__time" dateTime={moment.at}>{fa(momentClock(moment))}</time>
          {moment.important && <span className="jr-moment__flag">مهم</span>}
        </div>
        {editing ? (
          <div className="jr-moment__edit">
            <label htmlFor={fieldId} className="sr-only">ویرایش لحظه</label>
            <textarea id={fieldId} className="jr-textarea" rows={3} value={draft} onChange={(event) => setDraft(event.target.value)} />
            <div className="jr-compose__foot">
              <button type="button" className="jr-chip" onClick={() => { setDraft(moment.text); setEditing(false); }}>انصراف</button>
              <button type="button" className="jr-save" disabled={!draft.trim()} onClick={() => void save()}>ذخیرهٔ ویرایش</button>
            </div>
          </div>
        ) : (
          <p className="jr-moment__text">{moment.text}</p>
        )}
        {(taskNames.length > 0 || habitNames.length > 0 || (moment.links?.focusSessionIds?.length ?? 0) > 0) && (
          <p className="jr-moment__links">
            <LinkSimple size={14} aria-hidden="true" />
            <span>{[...taskNames.map((name) => `کار «${name}»`), ...habitNames.map((name) => `عادت «${name}»`), ...((moment.links?.focusSessionIds?.length ?? 0) > 0 ? [`${fa(moment.links!.focusSessionIds!.length)} جلسهٔ تمرکز`] : [])].join('، ')}</span>
          </p>
        )}
        {!editing && (
          <div className="jr-moment__actions">
            <button type="button" className="jr-icon-btn" aria-pressed={moment.important} onClick={() => void toggleMomentImportant(moment.id)}>
              <Star size={16} weight={moment.important ? 'fill' : 'regular'} aria-hidden="true" />
              <span>{moment.important ? 'مهم است' : 'مهم کن'}</span>
            </button>
            <button type="button" className="jr-icon-btn" onClick={() => { setDraft(moment.text); setEditing(true); }}>
              <Edit3 size={16} aria-hidden="true" />
              <span>ویرایش</span>
            </button>
            {revisions.length > 0 && (
              <button type="button" className="jr-icon-btn" aria-expanded={showHistory} onClick={() => setShowHistory((value) => !value)}>
                <ClockCounterClockwise size={16} aria-hidden="true" />
                <span>نسخه‌های قبلی ({fa(revisions.length)})</span>
              </button>
            )}
            <ConfirmDeleteButton
              label="حذف لحظه"
              description="این لحظه برای همیشه حذف شود؟ نسخه‌های قبلی‌اش هم پاک می‌شوند."
              onConfirm={() => deleteMoment(moment.id, moment.updatedAt)}
              onError={() => pushToast({ title: 'حذف انجام نشد', description: 'لحظه در این فاصله تغییر کرده بود؛ دوباره نگاه کن.', tone: 'warning' })}
              className="jr-icon-btn jr-icon-btn--danger"
            >
              <Trash2 size={16} aria-hidden="true" />
              <span>حذف</span>
            </ConfirmDeleteButton>
          </div>
        )}
        {showHistory && revisions.length > 0 && (
          <ol className="jr-history" aria-label="نسخه‌های قبلی">
            {[...revisions].reverse().map((revision) => {
              const day = momentDateKey(revision);
              return (
                <li key={revision.at}>
                  <time dateTime={revision.at}>{fa(momentClock(revision))}{day ? `، ${faDate(formatJalaaliShort(day))}` : ''}</time>
                  <p>{revision.text}</p>
                </li>
              );
            })}
          </ol>
        )}
      </div>
    </li>
  );
}

function JournalSearch({ onPick, todayKey }: { onPick: (dateKey: string) => void; todayKey: string }) {
  const entries = useJournal();
  const moments = useJournalMoments();
  const [query, setQuery] = useState('');
  const [kind, setKind] = useState<JournalMomentKind | 'all'>('all');
  const [importantOnly, setImportantOnly] = useState(false);
  const active = query.trim().length > 0 || kind !== 'all' || importantOnly;
  const hits = useMemo(() => (active ? searchJournal(query, entries, moments, { kind, importantOnly }).slice(0, 40) : []), [active, query, entries, moments, kind, importantOnly]);

  return (
    <section className="jr-search flagship-panel" aria-labelledby="jr-search-title">
      <h2 id="jr-search-title" className="jr-h2">جست‌وجو در ژورنال</h2>
      <div className="jr-search__field">
        <Search size={16} aria-hidden="true" />
        <label htmlFor="jr-search-input" className="sr-only">جست‌وجو در لحظه‌ها و یادداشت‌ها</label>
        <input id="jr-search-input" type="search" value={query} placeholder="یک کلمه از روزهایت…" onChange={(event) => setQuery(event.target.value)} />
      </div>
      <div className="jr-kinds" role="group" aria-label="صافی نوع">
        <button type="button" className="jr-pill" aria-pressed={kind === 'all'} onClick={() => setKind('all')}>همه</button>
        {MOMENT_KIND_ORDER.map((value) => (
          <button key={value} type="button" className="jr-pill" aria-pressed={kind === value} onClick={() => setKind(value)}>{MOMENT_KINDS[value].label}</button>
        ))}
        <button type="button" className="jr-pill" aria-pressed={importantOnly} onClick={() => setImportantOnly((value) => !value)}>فقط مهم‌ها</button>
      </div>
      {active && (
        <p className="jr-muted" role="status">{hits.length ? `${fa(hits.length)} نتیجه` : 'چیزی پیدا نشد.'}</p>
      )}
      {hits.length > 0 && (
        <ul className="jr-hits">
          {hits.map((hit) => (
            <li key={`${hit.source}:${hit.id}`}>
              <button type="button" className="jr-hit" onClick={() => onPick(hit.dateKey)}>
                <span className="jr-hit__meta">
                  {dayTitle(hit.dateKey, todayKey)}
                  {hit.kind ? `، ${MOMENT_KINDS[hit.kind].label}` : '، یادداشت روز'}
                  {hit.important ? '، مهم' : ''}
                </span>
                <span className="jr-hit__text">{hit.text}</span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
