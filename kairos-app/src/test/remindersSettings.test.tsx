import { beforeEach, describe, expect, it } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { AppProvider } from '@/context/AppContext';
import { createTask, db, ensureSettings } from '@/lib/db';
import { addDays, getTodayKey } from '@/lib/date';
import { ReminderCenter } from '@/features/reminders/ReminderCenter';
import { SettingsPage } from '@/features/settings/SettingsPage';
import { settingRowId } from '@/features/settings/settingsIndex';

/**
 * The reminders live in Settings → «روی گوشی» (R22): four tap-to-open cards
 * instead of a room. The behaviour under test is the room's, unchanged.
 */

beforeEach(async () => {
  window.localStorage.clear();
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
  await ensureSettings();
});

const card = (anchor: string) => document.getElementById(settingRowId(anchor))?.querySelector('details') as HTMLDetailsElement;

/** Opens a card the way a person does, by its title line. */
function openCard(title: string): HTMLDetailsElement {
  const summary = screen.getByText(title, { selector: '.kz-row__title' }).closest('summary') as HTMLElement;
  fireEvent.click(summary);
  const details = summary.closest('details') as HTMLDetailsElement;
  expect(details.open).toBe(true);
  return details;
}

describe('reminders in Settings → «روی گوشی»', () => {
  it('creates a reminder, shows it as a compact card that opens into its message, and completes it', async () => {
    render(<AppProvider><ReminderCenter /></AppProvider>);
    await screen.findByText('برنامهٔ یادآورها', { selector: '.kz-row__title' });
    // Every card starts closed; its title line says what is inside.
    expect(card('reminder-plan').open).toBe(false);
    expect(card('reminder-plan').querySelector('summary')).toHaveTextContent('در هفت روز آینده یادآوری نیست');
    const plan = openCard('برنامهٔ یادآورها');
    expect(within(plan).getByText(/برای کارها از ویرایش کار یادآور بگذار/)).toBeInTheDocument();

    fireEvent.click(within(plan).getByRole('button', { name: 'یادآور تازه' }));
    const form = within(plan).getByRole('form', { name: 'یادآور تازه' });
    fireEvent.change(within(form).getByLabelText('عنوان'), { target: { value: 'تماس با مادر' } });
    fireEvent.click(within(form).getByRole('button', { name: 'فردا' }));
    fireEvent.change(within(form).getByLabelText('ساعت'), { target: { value: '10:00' } });
    fireEvent.click(within(form).getByRole('button', { name: 'بالا' }));
    fireEvent.click(within(form).getByRole('button', { name: 'ساختن یادآور' }));

    await waitFor(async () => expect(await db.reminders.count()).toBe(1));
    const saved = (await db.reminders.toArray())[0];
    expect(saved).toMatchObject({ title: 'تماس با مادر', dateKey: addDays(getTodayKey(), 1), time: '10:00', priority: 'high', active: true });

    const toggle = await within(plan).findByRole('button', { name: /تماس با مادر/ });
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
    expect(within(plan).getByRole('heading', { level: 3, name: /فردا/ })).toBeInTheDocument();
    expect(plan.querySelector('summary')).toHaveTextContent('تا هفت روز ۱');
    fireEvent.click(toggle);
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
    const alert = toggle.closest('li') as HTMLElement;
    expect(within(alert).getByText(/چرا این لحن/)).toBeInTheDocument();
    expect(alert.querySelector('blockquote')?.textContent).toContain('تماس با مادر');

    fireEvent.click(within(alert).getByRole('button', { name: 'انجام شد' }));
    await waitFor(async () => expect((await db.reminders.get(saved.id))?.active).toBe(false));
    await waitFor(() => expect(within(plan).queryByRole('button', { name: /تماس با مادر/ })).toBeNull());
    const history = openCard('وضعیت ارسال و تاریخچه');
    await waitFor(() => expect(within(history).getByText('انجام شد', { selector: '.rm-log__event' })).toBeInTheDocument());
    // «یادآورهای خودت» keeps the finished reminder, marked as such.
    const mine = openCard('یادآورهای خودت');
    expect(within(mine).getByText('تماس با مادر')).toBeInTheDocument();
    expect(mine.querySelector('summary')).toHaveTextContent('۰ فعال، ۱ خاموش یا تمام‌شده');
  }, 30_000);

  it('plans task alerts from the real task and lets the user push one to tomorrow', async () => {
    const task = await createTask({
      title: 'ارسال گزارش', description: '', dueDate: addDays(getTodayKey(), 1), dueTime: '11:00', priority: 'high', quadrant: 'q1',
      category: 'work', tags: [], status: 'todo', subtasks: [], recurrence: 'none', reminderEnabled: true, reminderOffsetMin: 0,
    });
    render(<AppProvider><ReminderCenter /></AppProvider>);
    await screen.findByText('برنامهٔ یادآورها', { selector: '.kz-row__title' });
    const plan = openCard('برنامهٔ یادآورها');
    const toggle = await within(plan).findByRole('button', { name: /ارسال گزارش/ });
    fireEvent.click(toggle);
    const alert = toggle.closest('li') as HTMLElement;
    fireEvent.click(within(alert).getByRole('button', { name: 'فردا' }));
    await waitFor(async () => expect(await db.tasks.get(task.id)).toMatchObject({ dueDate: addDays(getTodayKey(), 2), postponeCount: 1 }));
  }, 30_000);

  it('sets the voice and quiet hours, and says plainly what a browser can deliver', async () => {
    render(<AppProvider><ReminderCenter /></AppProvider>);
    await screen.findByText('برنامهٔ یادآورها', { selector: '.kz-row__title' });
    const delivery = openCard('وضعیت ارسال و تاریخچه');
    expect(within(delivery).getByText(/اعلان فقط وقتی برنامه باز است/)).toBeInTheDocument();

    const voice = openCard('لحن و ساعت سکوت');
    fireEvent.click(within(voice).getByRole('button', { name: 'همیشه ملایم' }));
    await waitFor(async () => expect((await db.settings.get('default'))?.reminderTone).toBe('gentle'));
    fireEvent.click(within(voice).getByRole('button', { name: /ساعت سکوت خاموش است/ }));
    await waitFor(async () => expect((await db.settings.get('default'))?.quietHoursEnabled).toBe(true));
    fireEvent.change(within(voice).getByLabelText('از'), { target: { value: '22:30' } });
    await waitFor(async () => expect((await db.settings.get('default'))?.quietStart).toBe('22:30'));
    // The card's title line follows the saved settings.
    await waitFor(() => expect(voice.querySelector('summary')).toHaveTextContent('لحن همیشه ملایم، ساعت سکوت ۲۲:۳۰ تا ۰۷:۰۰'));
    // Six sample lines, one per tone, all naming the item.
    expect(within(voice).getAllByRole('listitem')).toHaveLength(6);
  }, 30_000);

  it('opens «روی گوشی» at the plan when another place links to the reminders, and search lands on quiet hours', async () => {
    const { requestRoomLink } = await import('@/lib/roomLinks');
    requestRoomLink('reminders');
    render(<AppProvider><SettingsPage /></AppProvider>);
    await waitFor(() => expect(screen.getByRole('button', { name: /^روی گوشی/ })).toHaveAttribute('aria-expanded', 'true'), { timeout: 10000 });
    await waitFor(() => expect(card('reminder-plan').open).toBe(true));
    expect(card('reminder-tone').open).toBe(false);
    // Nothing here repeats the rows above: one permission row, one on/off switch.
    expect(screen.getAllByText('مجوز اعلان سیستم')).toHaveLength(1);
    expect(screen.getAllByRole('switch', { name: 'یادآوری وظایف و پایان تمرکز' })).toHaveLength(1);

    const box = screen.getByRole('searchbox', { name: 'جست‌وجوی تنظیمات' });
    fireEvent.change(box, { target: { value: 'ساعت سکوت' } });
    const results = screen.getByRole('list', { name: 'نتیجه‌های جست‌وجوی تنظیمات' });
    const hit = within(results).getAllByRole('button').find((button) => /ساعت سکوت یادآورها/.test(button.textContent ?? ''));
    expect(hit, 'a quiet-hours result').toBeDefined();
    expect(hit).not.toHaveTextContent('در بخش');
    fireEvent.click(hit!);
    // The card around the quiet-hours row opens; the row itself is the landing point.
    await waitFor(() => expect(card('reminder-tone').open).toBe(true));
    expect(card('reminder-tone').contains(document.getElementById(settingRowId('quiet-hours')))).toBe(true);
  }, 30_000);
});
