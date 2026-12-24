import { useState } from 'react';
import { beforeEach, describe, expect, it } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import type { FocusSession, Habit, HabitLog, JournalMoment, Task } from '@/types/domain';
import { AppProvider, useApp } from '@/context/AppContext';
import { db, ensureSettings, exportBackup, importBackup, upsertJournalEntry } from '@/lib/db';
import { validateBackup } from '@/lib/backupValidation';
import { getTodayKey } from '@/lib/date';
import { addMoment, deleteMoment, toggleMomentImportant, updateMoment } from '@/lib/journalMoments';
import { foldPersian, momentClock, momentDateKey, reflectionPrompt, searchJournal, summarizeDay } from '@/lib/journalModel';
import { JournalView } from '@/features/journal/JournalView';
import { DashboardPage } from '@/features/dashboard/DashboardPage';

/** Holds the day the way Home does, so the journal can be exercised on its own. */
function JournalHarness() {
  const [dateKey, setDateKey] = useState(getTodayKey());
  return <JournalView dateKey={dateKey} onDateKeyChange={setDateKey} />;
}
function HomeHarness() {
  const { ready } = useApp();
  return ready ? <DashboardPage /> : null;
}

beforeEach(async () => {
  window.localStorage.clear();
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
  await ensureSettings();
});

describe('journal timeline writes', () => {
  it('never stores an empty moment and trims what it keeps', async () => {
    await expect(addMoment({ kind: 'win', text: '   ' })).rejects.toThrow('empty-moment');
    const moment = await addMoment({ kind: 'win', text: '  اولین برد  ', important: true, mood: 9, energy: 4, links: { taskIds: ['a', 'a', ''] } });
    expect(moment).toMatchObject({ text: 'اولین برد', important: true, mood: null, energy: 4, links: { taskIds: ['a'] }, dateKey: getTodayKey() });
    await expect(updateMoment(moment.id, { text: '  ' })).rejects.toThrow('empty-moment');
    expect((await db.journalMoments.get(moment.id))?.text).toBe('اولین برد');
  });

  it('keeps every earlier wording when a moment is edited (newest last, at most 20)', async () => {
    const moment = await addMoment({ kind: 'reflection', text: 'نسخهٔ ۰' });
    for (let index = 1; index <= 22; index++) await updateMoment(moment.id, { text: `نسخهٔ ${index}` });
    const saved = await db.journalMoments.get(moment.id);
    expect(saved?.text).toBe('نسخهٔ 22');
    expect(saved?.revisions).toHaveLength(20);
    expect(saved?.revisions?.at(-1)?.text).toBe('نسخهٔ 21');
    // A change that does not touch the text adds no revision.
    await updateMoment(moment.id, { important: true });
    expect((await db.journalMoments.get(moment.id))?.revisions).toHaveLength(20);
  });

  it('a stale delete is refused; importance toggles', async () => {
    const moment = await addMoment({ kind: 'idea', text: 'ایده' });
    await toggleMomentImportant(moment.id);
    expect((await db.journalMoments.get(moment.id))?.important).toBe(true);
    await expect(deleteMoment(moment.id, 'not-the-version-on-screen')).rejects.toThrow('moment-changed');
    const fresh = await db.journalMoments.get(moment.id);
    await deleteMoment(moment.id, fresh!.updatedAt);
    expect(await db.journalMoments.get(moment.id)).toBeUndefined();
  });

  it('moments and reminders travel in backups (format v7); empty moments are rejected', async () => {
    const moment = await addMoment({ kind: 'gratitude', text: 'سپاس' });
    const backup = await exportBackup();
    expect(backup.version).toBe(7);
    expect(backup.journalMoments).toEqual([moment]);
    expect(() => validateBackup({ ...backup, journalMoments: [{ ...moment, text: '  ' }] })).toThrow('invalid-backup');
    await db.journalMoments.clear();
    await importBackup(backup);
    expect(await db.journalMoments.get(moment.id)).toEqual(moment);
  });
});

describe('journal model', () => {
  const todayKey = '2026-12-19';
  const doneTask = { id: 't', title: 'فصل سه', status: 'completed', completedDate: todayKey, archived: false, postponeCount: 0, dueDate: todayKey } as Task;
  const pushed = { id: 'p', title: 'گزارش', status: 'todo', archived: false, postponeCount: 2, dueDate: todayKey } as Task;
  const habit = { id: 'h', name: 'پیاده‌روی', archived: false, scheduleType: 'daily', scheduledDays: [0, 1, 2, 3, 4, 5, 6], startDate: '2026-01-01' } as Habit;
  const weekly = { id: 'w', name: 'شنا', archived: false, scheduleType: 'weekly_target', scheduledDays: [], startDate: '2026-01-01' } as unknown as Habit;
  const logs = [{ habitId: 'w', dateKey: todayKey, status: 'completed' } as HabitLog];
  const focus = [{ id: 'f', dateKey: todayKey, durationMinutes: 0, durationSeconds: 1500 } as FocusSession];

  it('summarizes what really happened, counting scheduled habits apart from weekly ones', () => {
    const summary = summarizeDay(todayKey, { tasks: [doneTask, pushed], habits: [habit, weekly], habitLogs: logs, focusSessions: focus, moments: [] });
    expect(summary.tasksDone.map((task) => task.id)).toEqual(['t']);
    expect(summary.habitsScheduled).toBe(1);
    expect(summary.habitsScheduledDone).toBe(0);
    expect(summary.habitsDone.map((row) => row.id)).toEqual(['w']);
    expect(summary.focusMinutes).toBe(25);
    expect(summary.postponed.map((task) => task.id)).toEqual(['p']);
  });

  it('asks one question chosen from the day, gentlest first', () => {
    const base = summarizeDay(todayKey, { tasks: [doneTask, pushed], habits: [], habitLogs: [], focusSessions: [], moments: [] });
    expect(reflectionPrompt({ ...base, mood: 1 })).toContain('سخت بود');
    expect(reflectionPrompt(base)).toContain('«گزارش»');
    expect(reflectionPrompt({ ...base, postponed: [] })).toContain('«فصل سه»');
  });

  it('dates an earlier wording by the local day, the same clock as its time', () => {
    const saved = process.env.TZ;
    process.env.TZ = 'Asia/Tehran';
    try {
      // 21:30 UTC on 22 Dec 2026 is 01:00 on 23 Dec (2 Dey) in Tehran.
      const revision = { at: '2026-12-22T21:30:00.000Z', text: 'نسخهٔ قبلی' };
      expect(momentClock(revision)).toBe('01:00');
      expect(momentDateKey(revision)).toBe('2026-12-23');
      expect(momentDateKey({ at: 'not a date' })).toBeNull();
    } finally {
      if (saved === undefined) delete process.env.TZ;
      else process.env.TZ = saved;
    }
  });

  it('searches moments and day notes with Persian folding and filters', () => {
    const moments = [
      { id: 'm1', dateKey: '2026-12-18', at: '2026-12-18T10:00:00.000Z', kind: 'win', text: 'كتاب را تمام كردم', important: true },
      { id: 'm2', dateKey: '2026-12-19', at: '2026-12-19T10:00:00.000Z', kind: 'idea', text: 'ایده‌ای برای سفر', important: false },
    ] as JournalMoment[];
    const entries = [{ id: 'journal-2026-12-17', dateKey: '2026-12-17', mood: 3, note: 'روز کتاب', highlight: '' }] as never[];
    expect(foldPersian('كتاب‌ها ۱۲')).toBe('کتابها 12');
    expect(searchJournal('کتاب', entries, moments).map((hit) => hit.id)).toEqual(['m1', 'journal-2026-12-17']);
    expect(searchJournal('', entries, moments, { importantOnly: true }).map((hit) => hit.id)).toEqual(['m1']);
    expect(searchJournal('', entries, moments, { kind: 'idea' }).map((hit) => hit.id)).toEqual(['m2']);
  });
});

describe('«ژورنال امروز» on Home', () => {
  it('writes a moment with its kind, shows it on the timeline and keeps the old wording after an edit', async () => {
    render(<AppProvider><JournalHarness /></AppProvider>);
    const composer = await screen.findByRole('region', { name: 'لحظهٔ تازه' });
    fireEvent.click(within(composer).getByRole('button', { name: 'برد' }));
    fireEvent.change(within(composer).getByLabelText('متن لحظه'), { target: { value: 'تمرین را کامل کردم' } });
    fireEvent.click(within(composer).getByRole('button', { name: 'ثبت لحظه' }));

    const timeline = await screen.findByRole('region', { name: /لحظه‌های امروز/ });
    await waitFor(() => expect(within(timeline).getByText('تمرین را کامل کردم')).toBeInTheDocument());
    expect(within(timeline).getByText('برد')).toBeInTheDocument();

    fireEvent.click(within(timeline).getByRole('button', { name: 'ویرایش' }));
    fireEvent.change(within(timeline).getByLabelText('ویرایش لحظه'), { target: { value: 'تمرین را دو بار کامل کردم' } });
    fireEvent.click(within(timeline).getByRole('button', { name: 'ذخیرهٔ ویرایش' }));
    await waitFor(() => expect(within(timeline).getByText('تمرین را دو بار کامل کردم')).toBeInTheDocument());
    fireEvent.click(await within(timeline).findByRole('button', { name: /نسخه‌های قبلی/ }));
    expect(within(timeline).getByRole('list', { name: 'نسخه‌های قبلی' })).toHaveTextContent('تمرین را کامل کردم');
  }, 30_000);

  it('records the day\'s mood, then allows energy, and finds moments by search', async () => {
    await addMoment({ kind: 'idea', text: 'سفر به شمال' });
    render(<AppProvider><JournalHarness /></AppProvider>);
    await screen.findByRole('region', { name: 'لحظهٔ تازه' });
    const energy = screen.getByRole('group', { name: 'انرژی روز' });
    expect(within(energy).getAllByRole('button')[0]).toBeDisabled();
    fireEvent.click(within(screen.getByRole('group', { name: 'حال روز' })).getAllByRole('button')[3]);
    await waitFor(async () => expect((await db.journal.get(`journal-${getTodayKey()}`))?.mood).toBe(4));
    await waitFor(() => expect(within(energy).getAllByRole('button')[0]).not.toBeDisabled());
    fireEvent.click(within(energy).getAllByRole('button')[1]);
    await waitFor(async () => expect((await db.journal.get(`journal-${getTodayKey()}`))?.energy).toBe(2));

    fireEvent.change(screen.getByLabelText('جست‌وجو در لحظه‌ها و یادداشت‌ها'), { target: { value: 'شمال' } });
    expect(await screen.findByText('۱ نتیجه')).toBeInTheDocument();
  }, 30_000);

  it('opens over Home on the day another place asked for, and again from its card on today', async () => {
    await upsertJournalEntry('2026-12-01', { mood: 5, highlight: 'روز خوب' });
    const { requestJournalDay } = await import('@/lib/journalFocus');
    requestJournalDay('2026-12-01');
    render(<AppProvider><HomeHarness /></AppProvider>);
    // No journal room: the sheet opens on Home itself (the view is a lazy chunk).
    const sheet = await screen.findByRole('dialog', { name: 'ژورنال' }, { timeout: 20000 });
    expect(await within(sheet).findByText('روز خوب', {}, { timeout: 10000 })).toBeInTheDocument();
    fireEvent.click(within(sheet).getByRole('button', { name: 'بستن' }));
    await waitFor(() => expect(screen.queryByRole('dialog', { name: 'ژورنال' })).toBeNull(), { timeout: 5000 });
    expect(screen.getByText('ژورنال امروز')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'لحظه‌ها و تاریخچه' }));
    const again = await screen.findByRole('dialog', { name: 'ژورنال' }, { timeout: 10000 });
    expect(await within(again).findByRole('heading', { name: 'امروز' }, { timeout: 10000 })).toBeInTheDocument();
    expect(within(again).queryByText('روز خوب')).toBeNull();
  }, 60_000);
});
