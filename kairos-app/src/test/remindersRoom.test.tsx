import { beforeEach, describe, expect, it } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { AppProvider } from '@/context/AppContext';
import { createTask, db, ensureSettings } from '@/lib/db';
import { addDays, getTodayKey } from '@/lib/date';
import { RemindersPage } from '@/features/reminders/RemindersPage';

beforeEach(async () => {
  window.localStorage.clear();
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
  await ensureSettings();
});

describe('reminders room', () => {
  it('creates a reminder, shows it as a compact card that opens into its message, and completes it', async () => {
    render(<AppProvider><RemindersPage /></AppProvider>);
    await screen.findByRole('heading', { level: 1, name: 'یادآورها' });
    expect(screen.getByText(/در هفت روز آینده یادآوری نیست/)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'یادآور تازه' }));
    const form = screen.getByRole('form', { name: 'یادآور تازه' });
    fireEvent.change(within(form).getByLabelText('عنوان'), { target: { value: 'تماس با مادر' } });
    fireEvent.click(within(form).getByRole('button', { name: 'فردا' }));
    fireEvent.change(within(form).getByLabelText('ساعت'), { target: { value: '10:00' } });
    fireEvent.click(within(form).getByRole('button', { name: 'بالا' }));
    fireEvent.click(within(form).getByRole('button', { name: 'ساختن یادآور' }));

    await waitFor(async () => expect(await db.reminders.count()).toBe(1));
    const saved = (await db.reminders.toArray())[0];
    expect(saved).toMatchObject({ title: 'تماس با مادر', dateKey: addDays(getTodayKey(), 1), time: '10:00', priority: 'high', active: true });

    const agenda = screen.getByRole('region', { name: 'برنامهٔ یادآورها' });
    const toggle = await within(agenda).findByRole('button', { name: /تماس با مادر/ });
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
    expect(within(agenda).getByRole('heading', { level: 3, name: /فردا/ })).toBeInTheDocument();
    fireEvent.click(toggle);
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
    const card = toggle.closest('li') as HTMLElement;
    expect(within(card).getByText(/چرا این لحن/)).toBeInTheDocument();
    expect(card.querySelector('blockquote')?.textContent).toContain('تماس با مادر');

    fireEvent.click(within(card).getByRole('button', { name: 'انجام شد' }));
    await waitFor(async () => expect((await db.reminders.get(saved.id))?.active).toBe(false));
    await waitFor(() => expect(within(agenda).queryByRole('button', { name: /تماس با مادر/ })).toBeNull());
    const history = screen.getByRole('region', { name: 'تاریخچه' });
    await waitFor(() => expect(within(history).getByText('انجام شد')).toBeInTheDocument());
  }, 30_000);

  it('plans task alerts from the real task and lets the user push one to tomorrow', async () => {
    const task = await createTask({
      title: 'ارسال گزارش', description: '', dueDate: addDays(getTodayKey(), 1), dueTime: '11:00', priority: 'high', quadrant: 'q1',
      category: 'work', tags: [], status: 'todo', subtasks: [], recurrence: 'none', reminderEnabled: true, reminderOffsetMin: 0,
    });
    render(<AppProvider><RemindersPage /></AppProvider>);
    const agenda = await screen.findByRole('region', { name: 'برنامهٔ یادآورها' });
    const toggle = await within(agenda).findByRole('button', { name: /ارسال گزارش/ });
    fireEvent.click(toggle);
    const card = toggle.closest('li') as HTMLElement;
    fireEvent.click(within(card).getByRole('button', { name: 'فردا' }));
    await waitFor(async () => expect(await db.tasks.get(task.id)).toMatchObject({ dueDate: addDays(getTodayKey(), 2), postponeCount: 1 }));
  }, 30_000);

  it('sets the voice and quiet hours, and says plainly what a browser can deliver', async () => {
    render(<AppProvider><RemindersPage /></AppProvider>);
    await screen.findByRole('heading', { level: 1, name: 'یادآورها' });
    const status = screen.getByRole('region', { name: 'وضعیت ارسال' });
    expect(within(status).getByText(/اعلان فقط وقتی برنامه باز است/)).toBeInTheDocument();

    const voice = screen.getByRole('region', { name: 'لحن و ساعت سکوت' });
    fireEvent.click(within(voice).getByRole('button', { name: 'همیشه ملایم' }));
    await waitFor(async () => expect((await db.settings.get('default'))?.reminderTone).toBe('gentle'));
    fireEvent.click(within(voice).getByRole('button', { name: /ساعت سکوت خاموش است/ }));
    await waitFor(async () => expect((await db.settings.get('default'))?.quietHoursEnabled).toBe(true));
    fireEvent.change(within(voice).getByLabelText('از'), { target: { value: '22:30' } });
    await waitFor(async () => expect((await db.settings.get('default'))?.quietStart).toBe('22:30'));
    // Six sample lines, one per tone, all naming the item.
    expect(within(voice).getAllByRole('listitem')).toHaveLength(6);
  }, 30_000);
});
