import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import App from '@/App';
import { db } from '@/lib/db';
import { getTodayKey } from '@/lib/date';
import { completeFirstRun } from '@/test/helpers/firstRun';
import { archiveAssistantBatch, assistantBatchTasks, createConfirmedTodayTasks, parseTaskLines, validateTaskTitles, wantsTodayTaskList } from '@/lib/assistantTaskDraft';

beforeEach(async () => {
  window.localStorage.clear();
  await db.tasks.clear();
  await db.undoHistory.clear();
  await db.focusSessions.clear();
  await db.activeRun.clear();
  await db.eventHistory.clear();
  await db.assistantHistory.clear();
  await db.settings.clear();
});

describe('assistant task creation', () => {
  it('recognises creation requests without intercepting questions or other days', () => {
    expect(wantsTodayTaskList('برای امروز لیست وظایف بساز')).toBe(true);
    expect(wantsTodayTaskList('وظایف امروز چیست؟')).toBe(false);
    expect(wantsTodayTaskList('برای فردا لیست وظایف بساز')).toBe(false);
    expect(wantsTodayTaskList('برای امروز و فردا لیست وظایف بساز')).toBe(false);
    expect(wantsTodayTaskList('امروز لیست وظایف را حذف کن')).toBe(false);
  });

  it('validates input and never writes without a valid explicit confirmation', async () => {
    expect(parseTaskLines('۱. گزارش\n- تماس\n\n')).toEqual(['گزارش', 'تماس']);
    expect(validateTaskTitles(['گزارش', 'گزارش'])).toBeTruthy();
    expect(validateTaskTitles(Array(21).fill('کار'))).toBeTruthy();
    await expect(createConfirmedTodayTasks(['گزارش'], getTodayKey(), false)).rejects.toThrow();
    await expect(createConfirmedTodayTasks(['گزارش'], '2020-01-01', true)).rejects.toThrow();
    expect(await db.tasks.count()).toBe(0);
  });

  it('rolls back the whole batch if a task ID collides', async () => {
    const spy = vi.spyOn(crypto, 'randomUUID').mockReturnValue('11111111-1111-4111-8111-111111111111');
    try {
      await expect(createConfirmedTodayTasks(['یک', 'دو'], getTodayKey(), true)).rejects.toThrow();
      expect(await db.tasks.count()).toBe(0);
      expect(await db.eventHistory.count()).toBe(0);
    } finally { spy.mockRestore(); }
  });

  it('persists a batch and archives unchanged tasks atomically after explicit confirmation', async () => {
    const tasks = await createConfirmedTodayTasks(['گزارش', 'تماس'], getTodayKey(), true);
    const entry = (await db.undoHistory.toArray()).find((row) => row.kind === 'assistant.task.batch')!;
    expect(assistantBatchTasks(entry)?.map((row) => row.id)).toEqual(tasks.map((row) => row.id));
    await expect(archiveAssistantBatch(entry, false, null)).rejects.toThrow(/تأیید/);
    expect((await db.tasks.toArray()).every((row) => !row.archived)).toBe(true);
    const concurrent = await Promise.allSettled([archiveAssistantBatch(entry, true, null), archiveAssistantBatch(entry, true, null)]);
    expect(concurrent.filter((result) => result.status === 'fulfilled')).toHaveLength(1);
    expect(await db.tasks.count()).toBe(2);
    expect((await db.tasks.toArray()).every((row) => row.archived)).toBe(true);
    expect((await db.undoHistory.get(entry.id))?.undoneAt).toBeTruthy();
    expect((await db.undoHistory.toArray()).filter((row) => row.kind === 'task.archive')).toHaveLength(2);
    const { undoEntry } = await import('@/lib/undo');
    const restore = (await db.undoHistory.toArray()).find((row) => row.kind === 'task.archive')!;
    expect((await undoEntry(restore.id)).ok).toBe(true);
    expect((await db.tasks.get(restore.entityId))?.archived).toBe(false);
  });

  it('aborts the entire batch if a task was edited, linked to a session, or is the live timer task', async () => {
    const tasks = await createConfirmedTodayTasks(['یک', 'دو'], getTodayKey(), true);
    const entry = (await db.undoHistory.toArray()).find((row) => row.kind === 'assistant.task.batch')!;
    await expect(archiveAssistantBatch(entry, true, tasks[0].id)).rejects.toThrow(/تایمر/);
    await db.tasks.update(tasks[0].id, { description: 'ویرایش' });
    await expect(archiveAssistantBatch(entry, true, null)).rejects.toThrow(/تغییر/);
    expect((await db.tasks.toArray()).every((row) => !row.archived)).toBe(true);
    await db.tasks.put(tasks[0]);
    await db.focusSessions.put({ id: 'focus', mode: 'free', durationMinutes: 1, durationSeconds: 60, dateKey: getTodayKey(), taskId: tasks[1].id, taskTitleSnapshot: tasks[1].title, completedNaturally: false, startedAt: new Date().toISOString(), endedAt: new Date().toISOString() });
    await expect(archiveAssistantBatch(entry, true, null)).rejects.toThrow(/مرتبط/);
    expect((await db.tasks.toArray()).every((row) => !row.archived)).toBe(true);
  });

  it('rejects linked dependencies and stale confirmation without partially archiving', async () => {
    const tasks = await createConfirmedTodayTasks(['یک', 'دو'], getTodayKey(), true);
    const entry = (await db.undoHistory.toArray()).find((row) => row.kind === 'assistant.task.batch')!;
    await db.tasks.add({ ...tasks[0], id: 'dependent', title: 'وابسته', dependsOn: [tasks[1].id] });
    await expect(archiveAssistantBatch(entry, true, null)).rejects.toThrow(/مرتبط/);
    expect((await db.tasks.toArray()).every((row) => !row.archived)).toBe(true);
    await db.tasks.delete('dependent');
    await db.undoHistory.update(entry.id, { label: 'تغییر هم‌زمان' });
    await expect(archiveAssistantBatch(entry, true, null)).rejects.toThrow(/تغییر/);
    expect((await db.tasks.toArray()).every((row) => !row.archived)).toBe(true);
  });

  it('rolls back archive and its ledger on a later storage failure', async () => {
    await createConfirmedTodayTasks(['یک', 'دو'], getTodayKey(), true);
    const entry = (await db.undoHistory.toArray()).find((row) => row.kind === 'assistant.task.batch')!;
    const fail = vi.spyOn(db.undoHistory, 'bulkAdd').mockRejectedValueOnce(new Error('disk full'));
    try {
      await expect(archiveAssistantBatch(entry, true, null)).rejects.toThrow();
      expect((await db.tasks.toArray()).every((row) => !row.archived)).toBe(true);
      expect((await db.undoHistory.get(entry.id))?.undoneAt).toBeNull();
      expect(await db.eventHistory.where('kind').equals('task.archived').count()).toBe(0);
    } finally { fail.mockRestore(); }
  });

  it('rolls back task creation if its undo record cannot be stored', async () => {
    const fail = vi.spyOn(db.undoHistory, 'add').mockRejectedValueOnce(new Error('disk full'));
    try {
      await expect(createConfirmedTodayTasks(['گزارش'], getTodayKey(), true)).rejects.toThrow();
      expect(await db.tasks.count()).toBe(0);
      expect(await db.eventHistory.count()).toBe(0);
    } finally { fail.mockRestore(); }
  });

  it('does not expose a batch to the generic undo manager', async () => {
    await createConfirmedTodayTasks(['گزارش'], getTodayKey(), true);
    const entry = (await db.undoHistory.toArray()).find((row) => row.kind === 'assistant.task.batch')!;
    const { undoEntry } = await import('@/lib/undo');
    expect((await undoEntry(entry.id)).reason).toBe('not-restorable');
    expect(await db.tasks.count()).toBe(1);
  });

  it('asks for details, previews, supports cancel, and saves exactly what is confirmed', async () => {
    render(<App />);
    fireEvent.click(screen.getByRole('status', { name: /kairos/i }));
    await completeFirstRun();
    await screen.findByTestId('home-ready');
    fireEvent.click(within(screen.getByRole('navigation', { name: 'ناوبری اصلی' })).getByRole('button', { name: 'دستیار' }));
    const dialog = await screen.findByRole('region', { name: 'مرکز فرمان' });
    fireEvent.change(within(dialog).getByLabelText('فرمان'), { target: { value: 'برای امروز لیست وظایف بساز' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'بپرس' }));
    const draft = await within(dialog).findByRole('region', { name: 'ساخت فهرست وظایف امروز' });
    fireEvent.change(within(draft).getByLabelText('عنوان وظایف'), { target: { value: 'گزارش\nتماس' } });
    fireEvent.click(within(draft).getByRole('button', { name: 'پیش‌نمایش' }));
    expect(within(draft).getByRole('region', { name: 'پیش‌نمایش وظایف' })).toHaveTextContent('گزارش');
    expect(await db.tasks.count()).toBe(0);
    fireEvent.click(within(draft).getByRole('button', { name: 'انصراف' }));
    expect(await db.tasks.count()).toBe(0);
    fireEvent.click(within(dialog).getByRole('button', { name: 'برای امروز لیست وظایف بساز' }));
    const newDraft = await within(dialog).findByRole('region', { name: 'ساخت فهرست وظایف امروز' });
    fireEvent.change(within(newDraft).getByLabelText('عنوان وظایف'), { target: { value: 'گزارش\nتماس' } });
    fireEvent.click(within(newDraft).getByRole('button', { name: 'پیش‌نمایش' }));
    fireEvent.click(within(newDraft).getByRole('button', { name: 'تأیید و ساخت وظایف' }));
    await waitFor(async () => expect(await db.tasks.count()).toBe(2));
    const tasks = await db.tasks.toArray();
    expect(tasks.map((task) => task.title).sort()).toEqual(['تماس', 'گزارش'].sort());
    expect(tasks.every((task) => task.dueDate === getTodayKey() && task.dueTime === null && !task.reminderEnabled)).toBe(true);
    await waitFor(async () => expect(await db.eventHistory.where('kind').equals('task.created').count()).toBe(2));
    fireEvent.click(await within(dialog).findByRole('button', { name: 'بازگردانی ساخت فهرست' }));
    const confirm = within(dialog).getByRole('region', { name: 'تأیید بایگانی فهرست' });
    expect(confirm).toHaveTextContent('گزارش');
    fireEvent.click(within(confirm).getByRole('button', { name: 'انصراف' }));
    expect((await db.tasks.toArray()).every((row) => !row.archived)).toBe(true);
    fireEvent.click(within(dialog).getByRole('button', { name: 'بازگردانی ساخت فهرست' }));
    fireEvent.click(within(dialog).getByRole('button', { name: 'تأیید بایگانی فهرست' }));
    await waitFor(async () => expect((await db.tasks.toArray()).every((row) => row.archived)).toBe(true));
    expect(await db.tasks.count()).toBe(2);
  });
});
