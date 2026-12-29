import { useEffect, useMemo, useRef, useState, useSyncExternalStore, type ReactNode, type Ref } from 'react';
import type { KairosReminder, RecurrenceRule, ReminderPriority, ReminderLogEvent } from '@/types/domain';
import { ConfirmDeleteButton } from '@/components/ui/ConfirmDeleteButton';
import { JalaliDatePicker } from '@/components/ui/JalaliDatePicker';
import {
  BellRinging, BellSimpleZ, Check, ChevronDown, ClockCounterClockwise, Edit3, ListChecks, MoonStars, Plus, Trash2, type PhosphorIcon,
} from '@/components/ui/icons';
import { SettingList } from '@/components/settings/kit';
import { useAppActions } from '@/context/AppContext';
import { settingRowId } from '@/features/settings/settingsIndex';
import { updateSettings } from '@/lib/db';
import { addDays, formatJalaaliShort, getTodayKey } from '@/lib/date';
import { RECURRENCE_LABELS } from '@/lib/format';
import { readDeviceReminderCounts, readReminderSyncStatus, SNOOZE_MINUTES, subscribeReminderSync } from '@/lib/notifications';
import { fa, faClock } from '@/lib/persianDigits';
import { useHabitLogs, useHabits, useReminderLog, useReminders, useTasks, useSettings } from '@/lib/queries';
import { AGENDA_META, agendaBucket, planReminders, type AgendaBucket, type PlannedReminder } from '@/lib/reminderPlan';
import { composeMessage, TONE_META } from '@/lib/reminderVoice';
import {
  completeFromReminder, createReminder, deleteReminder, postponeFromReminder, snoozeFromReminder, updateReminder,
} from '@/lib/reminderStore';
import { Capacitor } from '@capacitor/core';

/**
 * The reminders, inside Settings → «روی گوشی» (R22: reminders were always a
 * Settings matter, so this is that row upgraded, not a room of its own).
 * Four tap-to-open cards: what KAIROS will say in the next seven days (each
 * alert is one line that opens into its message and actions), the reminders
 * you made, tone and quiet hours, and delivery with its history. The system
 * permission and the on/off switch stay the rows above; they are not repeated.
 * Delivery numbers come from the system itself (alerts waiting, the last
 * sync), never from guesses. Settings search lands on each card by its row id.
 */

const BUCKETS: AgendaBucket[] = ['missed', 'soon', 'today', 'tomorrow', 'later'];
const SOURCE_LABEL = { task: 'کار', habit: 'عادت', custom: 'یادآور' } as const;
const EVENT_LABEL: Record<ReminderLogEvent, string> = {
  scheduled: 'زمان‌بندی شد',
  delivered: 'فرستاده شد',
  opened: 'باز شد',
  done: 'انجام شد',
  snoozed: 'به تعویق افتاد',
  postponed: 'به فردا رفت',
  deferred: 'به بعد از ساعت سکوت رفت',
  skipped: 'امروز نه',
};

const faDate = (value: string) => value.replace(/\d+/g, (digit) => fa(digit));
const SYNC_SOURCE: Record<string, string> = { task: 'کارها', habit: 'عادت‌ها', custom: 'یادآورهای خودت' };

function clockOf(date: Date): string {
  return faClock(date.getHours() * 60 + date.getMinutes());
}

function whenLabel(at: Date, todayKey: string): string {
  const key = `${at.getFullYear()}-${String(at.getMonth() + 1).padStart(2, '0')}-${String(at.getDate()).padStart(2, '0')}`;
  if (key === todayKey) return clockOf(at);
  if (key === addDays(todayKey, 1)) return `فردا ${clockOf(at)}`;
  return `${faDate(formatJalaaliShort(key))}، ${clockOf(at)}`;
}

function useNow(stepMs = 30_000): Date {
  const [now, setNow] = useState(() => new Date());
  useEffect(() => {
    const timer = window.setInterval(() => setNow(new Date()), stepMs);
    return () => window.clearInterval(timer);
  }, [stepMs]);
  return now;
}

export function ReminderCenter() {
  const { pushToast, openEditTask, setActiveTab } = useAppActions();
  const settings = useSettings();
  const tasks = useTasks();
  const habits = useHabits();
  const habitLogs = useHabitLogs();
  const reminders = useReminders();
  const log = useReminderLog();
  const now = useNow();
  const todayKey = getTodayKey(now);
  const [device, setDevice] = useState<{ pending: number; delivered: number | null } | null>(null);
  const sync = useSyncExternalStore(subscribeReminderSync, readReminderSyncStatus, readReminderSyncStatus);
  const [open, setOpen] = useState<string | null>(null);
  const [editing, setEditing] = useState<KairosReminder | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const planRef = useRef<HTMLDetailsElement>(null);

  useEffect(() => {
    let alive = true;
    void readDeviceReminderCounts().then((counts) => { if (alive) setDevice(counts); });
    return () => { alive = false; };
  }, [sync, settings.notificationsEnabled]);

  const plan = useMemo(
    () => planReminders({ tasks, habits, habitLogs, reminders, settings, now, includePast: true, horizonDays: 7 }),
    [tasks, habits, habitLogs, reminders, settings, now]
  );
  const grouped = useMemo(() => {
    const map = new Map<AgendaBucket, PlannedReminder[]>();
    for (const row of plan) {
      const bucket = agendaBucket(row.at, now);
      // A missed alert stays only while its item is still open (the plan already drops done items).
      map.set(bucket, [...(map.get(bucket) ?? []), row]);
    }
    return map;
  }, [plan, now]);
  const todayCount = plan.filter((row) => agendaBucket(row.at, now) !== 'tomorrow' && agendaBucket(row.at, now) !== 'later').length;
  const native = Capacitor.isNativePlatform();
  const active = reminders.filter((row) => row.active).length;
  const tone = settings.reminderTone ?? 'auto';
  const quiet = settings.quietHoursEnabled ? `${fa(settings.quietStart ?? '23:00')} تا ${fa(settings.quietEnd ?? '07:00')}` : 'خاموش';

  const act = async (row: PlannedReminder, action: 'done' | 'snooze' | 'later') => {
    const target = { source: row.source, entityId: row.entityId, title: row.title, dateKey: row.key.split(':').pop() };
    try {
      if (action === 'done') await completeFromReminder(target);
      else if (action === 'snooze') await snoozeFromReminder(target, SNOOZE_MINUTES);
      else await postponeFromReminder(target);
      setOpen(null);
      pushToast({
        title: action === 'done' ? 'انجام شد' : action === 'snooze' ? `${fa(SNOOZE_MINUTES)} دقیقهٔ دیگر یادت می‌اندازم` : row.source === 'habit' ? 'برای امروز کنار گذاشته شد' : 'به فردا رفت',
        description: row.title,
        tone: action === 'done' ? 'success' : 'default',
      });
    } catch {
      pushToast({ title: 'انجام نشد', description: 'چیزی تغییر نکرد؛ دوباره امتحان کن.', tone: 'warning' });
    }
  };

  // The form sits in the plan card; «ویرایش» in «یادآورهای خودت» opens that card and brings the form into view.
  const edit = (row: KairosReminder | null) => {
    setEditing(row);
    setFormOpen(true);
    if (planRef.current) planRef.current.open = true;
    window.requestAnimationFrame(() => planRef.current?.querySelector('.rm-form')?.scrollIntoView?.({ block: 'nearest' }));
  };

  const deliverySummary = native
    ? `${device ? fa(device.pending) : '—'} در صف دستگاه، ${fa(log.length)} رویداد${sync.ok ? '' : '، همگام‌سازی ناموفق'}`
    : `فقط با برنامهٔ باز، ${fa(log.length)} رویداد`;

  return (
    <div className="rm-page rm-center">
      <SettingList label="یادآورها" footer="هر یادآور از وضعیت واقعی همان کار حرف می‌زند؛ با لحنی که خودت انتخاب می‌کنی.">
        <Fold
          anchor="reminder-plan"
          foldRef={planRef}
          icon={BellRinging}
          title="برنامهٔ یادآورها"
          summary={plan.length ? `امروز ${fa(todayCount)}، تا هفت روز ${fa(plan.length)}` : 'در هفت روز آینده یادآوری نیست'}
          warn={!settings.notificationsEnabled && plan.length > 0}
        >
          {!settings.notificationsEnabled && plan.length > 0 && (
            <p className="rm-warn" role="status">یادآورها خاموش‌اند؛ تا روشنشان نکنی، این‌ها فرستاده نمی‌شوند.</p>
          )}
          <div className="rm-head">
            <button type="button" className="rm-btn rm-btn--primary" onClick={() => edit(null)}>
              <Plus size={16} aria-hidden="true" />
              <span>یادآور تازه</span>
            </button>
          </div>
          {formOpen && (
            <ReminderForm
              key={editing?.id ?? 'new'}
              initial={editing}
              todayKey={todayKey}
              onDone={() => { setFormOpen(false); setEditing(null); }}
            />
          )}
          {plan.length === 0 ? (
            <p className="rm-empty">
              <BellSimpleZ size={18} aria-hidden="true" />
              <span>در هفت روز آینده یادآوری نیست. برای کارها از ویرایش کار یادآور بگذار، برای عادت‌ها ساعت یادآوری، یا همین‌جا یک یادآور تازه بساز.</span>
            </p>
          ) : (
            BUCKETS.filter((bucket) => grouped.get(bucket)?.length).map((bucket) => (
              <div key={bucket} className="rm-group" data-bucket={bucket}>
                <h3 className="rm-h3">{AGENDA_META[bucket]} <span className="rm-count">{fa(grouped.get(bucket)!.length)}</span></h3>
                <ul className="rm-list">
                  {grouped.get(bucket)!.map((row) => {
                    const expanded = open === row.key;
                    const custom = row.source === 'custom' ? reminders.find((item) => item.id === row.entityId) : undefined;
                    const task = row.source === 'task' ? tasks.find((item) => item.id === row.entityId) : undefined;
                    return (
                      <li key={row.key} className="rm-card" data-expanded={expanded ? 'true' : undefined} data-priority={row.priority}>
                        <button type="button" className="rm-card__toggle" aria-expanded={expanded} onClick={() => setOpen(expanded ? null : row.key)}>
                          <span className="rm-card__time">{whenLabel(row.at, todayKey)}</span>
                          <span className="rm-card__title">{row.title}</span>
                          <span className="rm-card__tags">
                            <span className="rm-tag">{SOURCE_LABEL[row.source]}</span>
                            <span className="rm-tag rm-tag--tone" data-tone={row.message.tone}>{TONE_META[row.message.tone].label}</span>
                          </span>
                          <ChevronDown size={16} aria-hidden="true" className="rm-card__chev" />
                        </button>
                        {expanded && (
                          <div className="rm-card__body">
                            <blockquote className="rm-message">
                              <strong>{row.message.title}</strong>
                              <span>{row.message.body}</span>
                            </blockquote>
                            {row.deferred && row.originalAt && <p className="rm-hint"><MoonStars size={14} aria-hidden="true" /> ساعت سکوت: از {clockOf(row.originalAt)} به {clockOf(row.at)} منتقل شد.</p>}
                            <p className="rm-hint">چرا این لحن: {TONE_META[row.message.tone].hint}{row.voice.postponeCount ? `؛ ${fa(row.voice.postponeCount)} بار عقب افتاده` : ''}{row.voice.streak ? `؛ زنجیرهٔ ${fa(row.voice.streak)} روزه` : ''}</p>
                            <div className="rm-actions">
                              <button type="button" className="rm-btn rm-btn--primary" onClick={() => void act(row, 'done')}><Check size={16} aria-hidden="true" /><span>انجام شد</span></button>
                              <button type="button" className="rm-btn" onClick={() => void act(row, 'snooze')}><span>{fa(SNOOZE_MINUTES)} دقیقه بعد</span></button>
                              <button type="button" className="rm-btn" onClick={() => void act(row, 'later')}><span>{row.source === 'habit' ? 'امروز نه' : 'فردا'}</span></button>
                              {task && <button type="button" className="rm-btn" onClick={() => openEditTask(task)}><Edit3 size={16} aria-hidden="true" /><span>ویرایش کار</span></button>}
                              {row.source === 'habit' && <button type="button" className="rm-btn" onClick={() => setActiveTab('habits')}><span>رفتن به عادت‌ها</span></button>}
                              {custom && <button type="button" className="rm-btn" onClick={() => edit(custom)}><Edit3 size={16} aria-hidden="true" /><span>ویرایش یادآور</span></button>}
                            </div>
                          </div>
                        )}
                      </li>
                    );
                  })}
                </ul>
              </div>
            ))
          )}
        </Fold>

        <Fold
          anchor="reminder-custom"
          icon={ListChecks}
          title="یادآورهای خودت"
          summary={reminders.length ? `${fa(active)} فعال${reminders.length > active ? `، ${fa(reminders.length - active)} خاموش یا تمام‌شده` : ''}` : 'هنوز یادآوری نساخته‌ای'}
        >
          {reminders.length > 0
            ? <CustomList reminders={reminders} onEdit={edit} />
            : <p className="rm-hint">یادآوری که خودت می‌سازی (مثلاً «تماس با مادر») این‌جا می‌آید. از دکمهٔ «یادآور تازه» در برنامهٔ یادآورها بساز.</p>}
        </Fold>

        <Fold
          anchor="reminder-tone"
          icon={MoonStars}
          title="لحن و ساعت سکوت"
          summary={`لحن ${tone === 'gentle' ? 'همیشه ملایم' : 'متناسب با وضعیت'}، ساعت سکوت ${quiet}`}
        >
          <VoiceSettings plan={plan} />
        </Fold>

        <Fold anchor="reminder-history" icon={ClockCounterClockwise} title="وضعیت ارسال و تاریخچه" summary={deliverySummary} warn={!sync.ok}>
          <dl className="rm-facts">
            {native ? (
              <>
                <div><dt>در صف دستگاه</dt><dd>{device ? fa(device.pending) : '—'}</dd></div>
                <div><dt>در نوار اعلان</dt><dd>{device?.delivered != null ? fa(device.delivered) : '—'}</dd></div>
                <div><dt>آخرین همگام‌سازی</dt><dd>{sync.at ? `${clockOf(new Date(sync.at))}${sync.ok ? '' : '، خطا'}` : 'هنوز نه'}</dd></div>
              </>
            ) : (
              <div className="rm-facts__wide"><dt>این مرورگر</dt><dd>اعلان فقط وقتی برنامه باز است فرستاده می‌شود؛ نسخهٔ اندروید زمان‌بندی دستگاه را دارد.</dd></div>
            )}
          </dl>
          {!sync.ok && <p className="rm-warn" role="status">آخرین همگام‌سازی {SYNC_SOURCE[(sync.error ?? '').split(':')[0]] ?? 'یادآورها'} با سیستم ناموفق بود؛ با تغییر بعدی دوباره امتحان می‌شود.</p>}
          {log.length === 0 ? (
            <p className="rm-hint">هنوز رویدادی ثبت نشده. هر «انجام شد»، تعویق یا ارسال این‌جا می‌آید (فقط روی همین دستگاه).</p>
          ) : (
            <ol className="rm-log" aria-label="تاریخچهٔ یادآورها">
              {log.slice(0, 30).map((row) => (
                <li key={row.id}>
                  <time dateTime={row.at}>{whenLabel(new Date(row.at), todayKey)}</time>
                  <span className="rm-log__event">{EVENT_LABEL[row.event]}</span>
                  <span className="rm-log__title">{row.title || SOURCE_LABEL[row.source]}</span>
                </li>
              ))}
            </ol>
          )}
        </Fold>
      </SettingList>
    </div>
  );
}

/**
 * One reminder card: a Settings row whose first child is a disclosure, so a
 * search hit on the row opens it (SettingsPage.openEntry).
 */
function Fold({ anchor, icon: Icon, title, summary, warn = false, foldRef, children }: {
  anchor: string; icon: PhosphorIcon; title: string; summary: string; warn?: boolean; foldRef?: Ref<HTMLDetailsElement>; children: ReactNode;
}) {
  return (
    <div id={settingRowId(anchor)} className="kz-row rm-fold-row" data-setting-row={anchor}>
      <details ref={foldRef} className="rm-fold">
        <summary className="rm-fold__summary">
          <span className="kz-row__icon" aria-hidden="true"><Icon size={17} weight="duotone" /></span>
          <span className="kz-row__copy">
            <span className="kz-row__title">{title}</span>
            <span className="kz-row__hint" data-tone={warn ? 'warn' : undefined}>{summary}</span>
          </span>
          <ChevronDown size={16} aria-hidden="true" className="rm-fold__chev" />
        </summary>
        <div className="rm-fold__body">{children}</div>
      </details>
    </div>
  );
}

function VoiceSettings({ plan }: { plan: PlannedReminder[] }) {
  const settings = useSettings();
  const tone = settings.reminderTone ?? 'auto';
  const sampleTitle = plan.find((row) => row.source !== 'habit')?.title ?? plan[0]?.title ?? 'مرور درس';
  const samples = [
    composeMessage({ source: 'task', kind: 'due', title: sampleTitle, seed: 's1', hour: 10 }),
    composeMessage({ source: 'task', kind: 'lead', title: sampleTitle, seed: 's2', minutesBefore: 30, important: true, hour: 9 }),
    composeMessage({ source: 'task', kind: 'due', title: sampleTitle, seed: 's3', postponeCount: 4, important: true, hour: 16, gentle: tone === 'gentle' }),
    composeMessage({ source: 'task', kind: 'due', title: sampleTitle, seed: 's4', postponeCount: 1, hour: 15, gentle: tone === 'gentle' }),
    composeMessage({ source: 'habit', kind: 'habit', title: sampleTitle, seed: 's5', recentSlips: 2, hour: 19 }),
    composeMessage({ source: 'habit', kind: 'celebrate', title: sampleTitle, seed: 's6', streak: 5, hour: 20 }),
  ];
  return (
    <div className="rm-voice">
      <div className="rm-row" role="group" aria-label="لحن یادآورها">
        <button type="button" className="rm-btn" aria-pressed={tone === 'auto'} onClick={() => void updateSettings({ reminderTone: 'auto' })}>لحن متناسب با وضعیت</button>
        <button type="button" className="rm-btn" aria-pressed={tone === 'gentle'} onClick={() => void updateSettings({ reminderTone: 'gentle' })}>همیشه ملایم</button>
      </div>
      <p className="rm-hint">{tone === 'gentle' ? 'لحن جدی و شوخ کنار گذاشته شده؛ یادآورها فقط دوستانه، مهربان یا انگیزشی‌اند.' : 'لحن از وضعیت واقعی می‌آید: چند بار عقب افتاده، چقدر به موعد نزدیک است، زنجیره‌ات، و ساعت روز.'}</p>
      <details className="rm-samples">
        <summary>نمونهٔ شش لحن با عنوان «{sampleTitle}»</summary>
        <ul>
          {samples.map((sample, index) => (
            <li key={index} data-tone={sample.tone}>
              <span className="rm-tag rm-tag--tone" data-tone={sample.tone}>{TONE_META[sample.tone].label}</span>
              <strong>{sample.title}</strong>
              <span>{sample.body}</span>
            </li>
          ))}
        </ul>
      </details>
      <div id={settingRowId('quiet-hours')} data-setting-row="quiet-hours" className="rm-quiet">
        <button type="button" className="rm-btn" aria-pressed={settings.quietHoursEnabled === true} onClick={() => void updateSettings({ quietHoursEnabled: !settings.quietHoursEnabled })}>
          <MoonStars size={16} aria-hidden="true" />
          <span>{settings.quietHoursEnabled ? 'ساعت سکوت روشن است' : 'ساعت سکوت خاموش است'}</span>
        </button>
        <label className="rm-time">
          <span>از</span>
          <input type="time" value={settings.quietStart ?? '23:00'} onChange={(event) => event.target.value && void updateSettings({ quietStart: event.target.value })} />
        </label>
        <label className="rm-time">
          <span>تا</span>
          <input type="time" value={settings.quietEnd ?? '07:00'} onChange={(event) => event.target.value && void updateSettings({ quietEnd: event.target.value })} />
        </label>
      </div>
      <p className="rm-hint">یادآوری که در ساعت سکوت بیفتد، سر پایان آن فرستاده می‌شود؛ حذف نمی‌شود.</p>
    </div>
  );
}

function ReminderForm({ initial, todayKey, onDone }: { initial: KairosReminder | null; todayKey: string; onDone: () => void }) {
  const { pushToast } = useAppActions();
  const [title, setTitle] = useState(initial?.title ?? '');
  const [note, setNote] = useState(initial?.note ?? '');
  const [dateKey, setDateKey] = useState(initial?.dateKey ?? todayKey);
  const [time, setTime] = useState(initial?.time ?? (() => {
    const next = new Date(Date.now() + 60 * 60_000);
    return `${String(next.getHours()).padStart(2, '0')}:00`;
  }));
  const [repeat, setRepeat] = useState<RecurrenceRule>(initial?.repeat ?? 'none');
  const [priority, setPriority] = useState<ReminderPriority>(initial?.priority ?? 'normal');
  const [pickDate, setPickDate] = useState(false);
  const [saving, setSaving] = useState(false);

  const save = async () => {
    if (!title.trim() || saving) return;
    setSaving(true);
    try {
      if (initial) await updateReminder(initial.id, { title, note, dateKey, time, repeat, priority });
      else await createReminder({ title, note, dateKey, time, repeat, priority });
      pushToast({ title: initial ? 'یادآور به‌روز شد' : 'یادآور ساخته شد', description: title.trim(), tone: 'success' });
      onDone();
    } catch {
      pushToast({ title: 'ذخیره نشد', description: 'عنوان، تاریخ و ساعت را بررسی کن.', tone: 'warning' });
    } finally {
      setSaving(false);
    }
  };

  const quickDays = [
    { key: todayKey, label: 'امروز' },
    { key: addDays(todayKey, 1), label: 'فردا' },
    { key: addDays(todayKey, 2), label: 'پس‌فردا' },
  ];

  return (
    <form className="rm-form flagship-panel" onSubmit={(event) => { event.preventDefault(); void save(); }} aria-label={initial ? 'ویرایش یادآور' : 'یادآور تازه'}>
      <label className="rm-field">
        <span>عنوان</span>
        <input type="text" value={title} maxLength={300} onChange={(event) => setTitle(event.target.value)} placeholder="مثلاً تماس با مادر" />
      </label>
      <div className="rm-field">
        <span id="rm-form-day">روز</span>
        <div className="rm-row" role="group" aria-labelledby="rm-form-day">
          {quickDays.map((day) => (
            <button key={day.key} type="button" className="rm-btn" aria-pressed={dateKey === day.key} onClick={() => { setDateKey(day.key); setPickDate(false); }}>{day.label}</button>
          ))}
          <button type="button" className="rm-btn" aria-pressed={pickDate || !quickDays.some((day) => day.key === dateKey)} onClick={() => setPickDate((value) => !value)}>
            {quickDays.some((day) => day.key === dateKey) ? 'روز دیگر' : faDate(formatJalaaliShort(dateKey))}
          </button>
        </div>
        {pickDate && <JalaliDatePicker value={dateKey} allowClear={false} onChange={(value) => { if (value) { setDateKey(value); setPickDate(false); } }} />}
      </div>
      <label className="rm-field rm-field--inline">
        <span>ساعت</span>
        <input type="time" value={time} required onChange={(event) => setTime(event.target.value)} />
      </label>
      <label className="rm-field rm-field--inline">
        <span>تکرار</span>
        <select value={repeat} onChange={(event) => setRepeat(event.target.value as RecurrenceRule)}>
          {(Object.keys(RECURRENCE_LABELS) as RecurrenceRule[]).map((rule) => <option key={rule} value={rule}>{RECURRENCE_LABELS[rule]}</option>)}
        </select>
      </label>
      <div className="rm-field">
        <span id="rm-form-priority">اهمیت</span>
        <div className="rm-row" role="group" aria-labelledby="rm-form-priority">
          {([['high', 'بالا'], ['normal', 'معمولی'], ['low', 'کم']] as const).map(([value, label]) => (
            <button key={value} type="button" className="rm-btn" aria-pressed={priority === value} onClick={() => setPriority(value)}>{label}</button>
          ))}
        </div>
      </div>
      <label className="rm-field">
        <span>یادداشت (اختیاری)</span>
        <textarea rows={2} value={note} maxLength={2000} onChange={(event) => setNote(event.target.value)} />
      </label>
      <div className="rm-row">
        <button type="submit" className="rm-btn rm-btn--primary" disabled={!title.trim() || saving}>{saving ? 'در حال ذخیره' : initial ? 'ذخیرهٔ تغییرات' : 'ساختن یادآور'}</button>
        <button type="button" className="rm-btn" onClick={onDone}>انصراف</button>
      </div>
    </form>
  );
}

function CustomList({ reminders, onEdit }: { reminders: KairosReminder[]; onEdit: (row: KairosReminder) => void }) {
  const { pushToast } = useAppActions();
  const sorted = [...reminders].sort((a, b) => Number(b.active) - Number(a.active) || `${a.dateKey} ${a.time}`.localeCompare(`${b.dateKey} ${b.time}`));
  return (
    <div className="rm-custom">
      <ul className="rm-custom__list">
        {sorted.map((row) => (
          <li key={row.id} className="rm-custom__row" data-active={row.active ? 'true' : 'false'}>
            <div className="rm-custom__main">
              <span className="rm-card__title">{row.title}</span>
              <span className="rm-hint">
                {faDate(formatJalaaliShort(row.dateKey))}، {fa(row.time)}
                {row.repeat !== 'none' ? `، ${RECURRENCE_LABELS[row.repeat]}` : ''}
                {row.doneCount ? `، ${fa(row.doneCount)} بار انجام` : ''}
                {row.active ? '' : '، تمام‌شده'}
              </span>
            </div>
            <div className="rm-actions">
              <button type="button" className="rm-btn" aria-pressed={row.active} onClick={() => void updateReminder(row.id, { active: !row.active })}>{row.active ? 'فعال' : 'غیرفعال'}</button>
              <button type="button" className="rm-btn" onClick={() => onEdit(row)}><Edit3 size={16} aria-hidden="true" /><span>ویرایش</span></button>
              <ConfirmDeleteButton
                label="حذف یادآور"
                description={`یادآور «${row.title}» حذف شود؟`}
                onConfirm={() => deleteReminder(row.id)}
                onError={() => pushToast({ title: 'حذف انجام نشد', description: 'دوباره امتحان کن.', tone: 'warning' })}
                className="rm-btn rm-btn--danger"
              >
                <Trash2 size={16} aria-hidden="true" />
                <span>حذف</span>
              </ConfirmDeleteButton>
            </div>
          </li>
        ))}
      </ul>
    </div>
  );
}
