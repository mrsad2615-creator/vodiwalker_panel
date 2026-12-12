import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { AppProvider } from '@/context/AppContext';
import { CommandCenter } from '@/features/assistant/CommandCenter';
import { createTask, db, ensureSettings, updateSettings } from '@/lib/db';
import { readAssistantSnapshot } from '@/lib/assistantSnapshot';
import * as snapshotModule from '@/lib/assistantSnapshot';
import { addDays, getTodayKey } from '@/lib/date';
import { applyConfirmedChange, previewChange } from '@/lib/assistantActions';
import { createConfirmedTodayTasks } from '@/lib/assistantTaskDraft';

async function makeTask(title: string, sample = false) {
  return createTask({ title, sample, description: '', dueDate: null, dueTime: null, priority: 'medium', quadrant: 'q2', category: 'work', tags: [], status: 'todo', subtasks: [], recurrence: 'none', reminderEnabled: false, reminderOffsetMin: 0 });
}

beforeEach(async () => {
  window.localStorage.clear();
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
});

afterEach(() => vi.restoreAllMocks());

describe('assistant local snapshot and recovery', () => {
  it('fails closed when settings are unavailable', async () => {
    await makeTask('خصوصی');
    expect(await readAssistantSnapshot()).toBeNull();
  });

  it('hides sample tasks and their linked sessions, including older unmarked child rows', async () => {
    await ensureSettings();
    const sample = await makeTask('نمونه', true);
    await makeTask('واقعی');
    await db.focusSessions.put({ id: 'linked', mode: 'free', durationMinutes: 2, durationSeconds: 120, dateKey: '2026-11-20', taskId: sample.id, taskTitleSnapshot: 'نمونه', completedNaturally: false, startedAt: '2026-11-20T10:00:00Z', endedAt: '2026-11-20T10:02:00Z' });
    await updateSettings({ sampleVisible: false });
    let snapshot = await readAssistantSnapshot();
    expect(snapshot?.tasks.map((row) => row.title)).toEqual(['واقعی']);
    expect(snapshot?.sessions).toHaveLength(0);
    await updateSettings({ sampleVisible: true });
    snapshot = await readAssistantSnapshot();
    expect(snapshot?.tasks).toHaveLength(2);
    expect(snapshot?.sessions).toHaveLength(1);
    expect(await db.focusSessions.count()).toBe(1);
  });

  it('shows live, model-free suggestions without leaking hidden sample data or changing tasks', async () => {
    await ensureSettings();
    const hidden = await makeTask('نمونه محرمانه', true);
    await db.tasks.update(hidden.id, { dueDate: getTodayKey() });
    const task = await makeTask('کار واقعی');
    await db.tasks.update(task.id, { dueDate: getTodayKey() });
    await updateSettings({ sampleVisible: false });
    render(<AppProvider><CommandCenter /></AppProvider>);
    const panel = await screen.findByRole('region', { name: 'پیشنهادهای دستیار' });
    expect(within(panel).getByText(/کار واقعی/)).toBeInTheDocument();
    expect(within(panel).queryByText(/نمونه محرمانه/)).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'گفت‌وگوی مدل محلی' })).not.toBeInTheDocument();
    expect((await db.tasks.get(task.id))?.status).toBe('todo');
    await db.tasks.update(task.id, { status: 'completed' });
    await waitFor(() => expect(within(panel).queryByText(/کار واقعی/)).not.toBeInTheDocument());
    expect(within(panel).getByText('از یک قدم کوچک شروع کن')).toBeInTheDocument();
  });

  it('offers a guarded assistant edit undo after remount, not only in memory', async () => {
    await ensureSettings();
    const original = await makeTask('گزارش');
    const id = await applyConfirmedChange(previewChange('task.high', original), true);
    const first = render(<AppProvider><CommandCenter /></AppProvider>);
    expect(await screen.findByText(/آخرین ویرایش دستیار: گزارش/)).toBeInTheDocument();
    first.unmount();
    render(<AppProvider><CommandCenter /></AppProvider>);
    fireEvent.click(await screen.findByRole('button', { name: 'بازگرداندن این ویرایش دستیار' }));
    await waitFor(async () => expect(await db.tasks.get(original.id)).toEqual(original));
    expect((await db.undoHistory.get(id))?.undoneAt).toBeTruthy();
  });

  it('offers batch reversal after remount without deleting tasks', async () => {
    await ensureSettings();
    const tasks = await createConfirmedTodayTasks(['کار اول', 'کار دوم'], getTodayKey(), true);
    const first = render(<AppProvider><CommandCenter /></AppProvider>);
    expect(await screen.findByRole('button', { name: 'بازگردانی ساخت فهرست' })).toBeInTheDocument();
    first.unmount();
    render(<AppProvider><CommandCenter /></AppProvider>);
    fireEvent.click(await screen.findByRole('button', { name: 'بازگردانی ساخت فهرست' }));
    fireEvent.click(screen.getByRole('button', { name: 'تأیید بایگانی فهرست' }));
    await waitFor(async () => expect((await db.tasks.bulkGet(tasks.map((row) => row.id))).every((row) => row?.archived)).toBe(true));
    expect(await db.tasks.count()).toBe(2);
  });

  it('does not expose a hidden sample through the persisted undo label', async () => {
    await ensureSettings();
    const original = await makeTask('نام نمونه', true);
    await applyConfirmedChange(previewChange('task.high', original), true);
    await updateSettings({ sampleVisible: false });
    expect((await readAssistantSnapshot())?.lastChange).toBeNull();
    render(<AppProvider><CommandCenter /></AppProvider>);
    await screen.findByLabelText('فرمان');
    expect(screen.queryByText(/نام نمونه/)).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'بازگرداندن این ویرایش دستیار' })).not.toBeInTheDocument();
  });

  it('answers a follow-up from fresh local rows and explains the interpretation', async () => {
    await ensureSettings();
    render(<AppProvider><CommandCenter /></AppProvider>);
    const input = await screen.findByLabelText('فرمان');
    fireEvent.change(input, { target: { value: 'وظایف امروز چیست؟' } });
    fireEvent.click(screen.getByRole('button', { name: 'بپرس' }));
    await screen.findByText('کاری برای نمایش پیدا نشد');
    const row = await makeTask('کار جدید فردا');
    await db.tasks.update(row.id, { dueDate: addDays(getTodayKey(), 1) });
    fireEvent.change(input, { target: { value: 'و فردا چطور؟' } });
    fireEvent.click(screen.getByRole('button', { name: 'بپرس' }));
    expect(await screen.findByText('برداشت من: پرسش دربارهٔ وظایف فردا است.')).toBeInTheDocument();
    expect((await screen.findAllByText(/کار جدید فردا/)).length).toBeGreaterThan(0);
  });

  it('does not fabricate an answer when a fresh snapshot read fails', async () => {
    await ensureSettings();
    render(<AppProvider><CommandCenter /></AppProvider>);
    const input = await screen.findByLabelText('فرمان');
    vi.spyOn(snapshotModule, 'readAssistantSnapshot').mockRejectedValueOnce(new Error('disk error'));
    fireEvent.change(input, { target: { value: 'وظایف امروز چیست؟' } });
    fireEvent.click(screen.getByRole('button', { name: 'بپرس' }));
    expect(await screen.findByText(/خواندن داده‌های دستیار انجام نشد/)).toBeInTheDocument();
    expect(await db.assistantHistory.count()).toBe(0);
    expect(input).toHaveValue('وظایف امروز چیست؟');
  });

  it('hides an open change preview if its sample row becomes hidden', async () => {
    await ensureSettings();
    await updateSettings({ sampleVisible: true });
    const original = await makeTask('کار نمونه', true);
    render(<AppProvider><CommandCenter /></AppProvider>);
    const input = await screen.findByLabelText('فرمان');
    fireEvent.change(input, { target: { value: 'وظیفه کار نمونه را تکمیل کن' } });
    fireEvent.click(screen.getByRole('button', { name: 'بپرس' }));
    fireEvent.click(await screen.findByRole('button', { name: 'کار نمونه · نمونه' }));
    expect(screen.getByRole('region', { name: 'پیش‌نمایش تغییر' })).toHaveTextContent('کار نمونه');
    await updateSettings({ sampleVisible: false });
    await waitFor(() => expect(screen.queryByRole('region', { name: 'پیش‌نمایش تغییر' })).not.toBeInTheDocument());
    expect(screen.queryByRole('button', { name: 'تأیید تغییر' })).not.toBeInTheDocument();
    expect(await db.tasks.get(original.id)).toEqual(original);
  });

  it('routes a medical request away from data commands and does not write tasks', async () => {
    await ensureSettings();
    const original = await makeTask('گزارش');
    render(<AppProvider><CommandCenter /></AppProvider>);
    const input = await screen.findByLabelText('فرمان');
    fireEvent.change(input, { target: { value: 'برای تمرکز چه دارویی بخورم؟' } });
    fireEvent.click(screen.getByRole('button', { name: 'بپرس' }));
    expect(await screen.findByText('برای این موضوع کمک تخصصی بگیر')).toBeInTheDocument();
    expect(await db.tasks.get(original.id)).toEqual(original);
    expect(await db.undoHistory.count()).toBe(0);
  });
});
