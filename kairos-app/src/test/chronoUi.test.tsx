import { completeFirstRun } from '@/test/helpers/firstRun';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import App from '@/App';
import { createTask, db } from '@/lib/db';

/**
 * The Chrono UI as a reader meets it: four modes on a rule, the plan laid out as a
 * rail, and one switch that means "keep going".
 */

async function openFocus() {
  render(<App />);
  fireEvent.click(screen.getByRole('status', { name: /kairos/i }));
    await completeFirstRun();
  await waitFor(() => expect(screen.getByText('پیشرفت امروز')).toBeInTheDocument());
  fireEvent.click(screen.getByRole('button', { name: 'بیشتر' }));
  fireEvent.click(await screen.findByRole('button', { name: 'بخش تمرکز' }));
  await waitFor(() => expect(screen.getByText('محیط تمرکز')).toBeInTheDocument(), { timeout: 10000 });
}

afterEach(() => vi.restoreAllMocks());

describe('Chrono Core — the focus screen', () => {
  beforeEach(async () => {
    window.localStorage.clear();
    await db.transaction(
      'rw',
      [db.tasks, db.habits, db.habitLogs, db.focusSessions, db.goals, db.settings, db.activeRun],
      async () => {
        await Promise.all([
          db.tasks.clear(),
          db.habits.clear(),
          db.habitLogs.clear(),
          db.focusSessions.clear(),
          db.goals.clear(),
          db.settings.clear(),
          db.activeRun.clear(),
        ]);
      }
    );
  });

  it('shows unrecorded time separately and saves it without inventing a session', async () => {
    let now = 1_800_000_000_000;
    vi.spyOn(Date, 'now').mockImplementation(() => now);
    await openFocus();
    const status = screen.getByRole('region', { name: 'نمای واقعی جلسه' });
    expect(within(status).getByText('آمادهٔ شروع')).toBeInTheDocument();
    expect(await db.focusSessions.count()).toBe(0);
    fireEvent.click(within(screen.getByRole('region', { name: 'صحنهٔ تمرکز' })).getByRole('button', { name: 'شروع تمرکز' }));
    await waitFor(() => expect(within(status).getByText('در حال اجرا')).toBeInTheDocument());
    now += 75_000;
    fireEvent.focus(window);
    const save = await within(status).findByRole('button', { name: 'پایان جلسه و ثبت زمان باقی‌مانده' });
    expect(await db.focusSessions.count()).toBe(0);
    fireEvent.click(save);
    await waitFor(async () => expect(await db.focusSessions.count()).toBe(1));
    const [row] = await db.focusSessions.toArray();
    expect(row.durationSeconds).toBe(75);
    await waitFor(() => expect(within(status).getByText('آمادهٔ شروع')).toBeInTheDocument());
    expect(within(status).queryByRole('button', { name: 'پایان جلسه و ثبت زمان باقی‌مانده' })).not.toBeInTheDocument();
  });

  it('keeps the task attached to an active session after task completion', async () => {
    let now = 1_800_000_000_000;
    vi.spyOn(Date, 'now').mockImplementation(() => now);
    const task = await createTask({ title: 'گزارش مهم', description: '', dueDate: null, dueTime: null, priority: 'medium', quadrant: 'q2', category: 'work', tags: [], status: 'todo', subtasks: [], recurrence: 'none', reminderEnabled: false, reminderOffsetMin: 0 });
    await openFocus();
    const select = screen.getByLabelText('وظیفهٔ این جلسه');
    await within(select).findByRole('option', { name: 'گزارش مهم' });
    fireEvent.change(select, { target: { value: task.id } });
    await waitFor(() => expect(select).toHaveValue(task.id));
    fireEvent.click(within(screen.getByRole('region', { name: 'صحنهٔ تمرکز' })).getByRole('button', { name: 'شروع تمرکز' }));
    await waitFor(() => expect(select).toBeDisabled());
    fireEvent.click(screen.getByRole('button', { name: 'تکمیل وظیفهٔ مرتبط' }));
    await waitFor(async () => expect((await db.tasks.get(task.id))?.status).toBe('completed'));
    await waitFor(() => expect(select).toHaveValue(task.id));
    expect(screen.getByText(/برای جلوگیری از نسبت‌دادن نادرست زمان/)).toBeInTheDocument();
    now += 75_000;
    fireEvent.focus(window);
    const status = screen.getByRole('region', { name: 'نمای واقعی جلسه' });
    fireEvent.click(await within(status).findByRole('button', { name: 'پایان جلسه و ثبت زمان باقی‌مانده' }));
    await waitFor(async () => expect(await db.focusSessions.count()).toBe(1));
    const [record] = await db.focusSessions.toArray();
    expect(record.taskId).toBe(task.id);
    expect(record.durationSeconds).toBe(75);
  });

  it('does not display free focus when the linked task disappears mid-session', async () => {
    const task = await createTask({ title: 'وظیفهٔ ناپدیدشده', description: '', dueDate: null, dueTime: null, priority: 'medium', quadrant: 'q2', category: 'work', tags: [], status: 'todo', subtasks: [], recurrence: 'none', reminderEnabled: false, reminderOffsetMin: 0 });
    await openFocus();
    const select = screen.getByLabelText('وظیفهٔ این جلسه');
    await within(select).findByRole('option', { name: task.title });
    fireEvent.change(select, { target: { value: task.id } });
    fireEvent.click(within(screen.getByRole('region', { name: 'صحنهٔ تمرکز' })).getByRole('button', { name: 'شروع تمرکز' }));
    await db.tasks.delete(task.id);
    expect(await within(select).findByRole('option', { name: 'وظیفهٔ حذف یا پنهان‌شده' })).toHaveValue(task.id);
    expect(select).toHaveValue(task.id);
  });

  it('puts the clock before secondary options and keeps sound controls mounted when collapsed', async () => {
    await openFocus();
    const stage = screen.getByRole('region', { name: 'صحنهٔ تمرکز' });
    const plan = screen.getByRole('region', { name: 'برنامهٔ جلسه' });
    expect(stage.compareDocumentPosition(plan) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    const sound = screen.getByText('فضای صوتی و تنفس').closest('details');
    expect(sound).not.toHaveAttribute('open');
    fireEvent.click(screen.getByText('فضای صوتی و تنفس'));
    expect(sound).toHaveAttribute('open');
    expect(screen.getByText('فضای صوتی تمرکز (آفلاین)')).toBeInTheDocument();
  });

  it('offers all four modes, each with its own configuration', async () => {
    await openFocus();

    for (const label of ['پومودورو', 'بلوک‌های عمیق', 'شمارش معکوس', 'زمان‌سنج آزاد']) {
      expect(screen.getByRole('button', { name: new RegExp(label) })).toBeInTheDocument();
    }
    // The hint is the real configuration, not decoration.
    expect(screen.getByRole('button', { name: /پومودورو/ })).toHaveTextContent('25/5');
  });

  it('lays the session plan out as a rail you can jump around', async () => {
    await openFocus();

    const plan = screen.getByRole('region', { name: 'برنامهٔ جلسه' });
    const chips = within(plan).getAllByRole('button');
    // Default pomodoro: four cycles × (focus + break).
    expect(chips).toHaveLength(8);
    expect(chips[0]).toHaveAccessibleName(/بخش 1: تمرکز، 25 دقیقه/);
    expect(chips[0]).toHaveAttribute('aria-current', 'step');

    // Jumping to the fourth segment moves the "now" marker with it.
    fireEvent.click(chips[3]);
    await waitFor(() =>
      expect(
        within(screen.getByRole('region', { name: 'برنامهٔ جلسه' })).getAllByRole('button')[3]
      ).toHaveAttribute('aria-current', 'step')
    );
  });

  it('requires confirmation before discarding a running session', async () => {
    await openFocus();
    const stage = screen.getByRole('region', { name: 'صحنهٔ تمرکز' });
    fireEvent.click(within(stage).getByRole('button', { name: 'شروع تمرکز' }));
    fireEvent.click(within(stage).getByRole('button', { name: 'بازنشانی تایمر' }));
    const confirmation = screen.getByRole('dialog', { name: 'تأیید تغییر جلسه' });
    expect(within(confirmation).getByText(/زمان ثبت‌نشده/)).toBeInTheDocument();
    fireEvent.click(within(confirmation).getByRole('button', { name: 'انصراف' }));
    expect(within(stage).getByRole('button', { name: 'توقف موقت' })).toBeInTheDocument();
    fireEvent.click(within(stage).getByRole('button', { name: 'بازنشانی تایمر' }));
    fireEvent.click(within(screen.getByRole('dialog', { name: 'تأیید تغییر جلسه' })).getByRole('button', { name: 'تأیید' }));
    await waitFor(() => expect(within(stage).getByRole('button', { name: 'شروع تمرکز' })).toBeInTheDocument());
  });

  it('requires confirmation to delete a focus session', async () => {
    await db.focusSessions.put({ id: 'session-1', mode: 'free', durationMinutes: 10, durationSeconds: 600, dateKey: '2026-01-01', taskId: null, taskTitleSnapshot: null, completedNaturally: false, startedAt: '2026-01-01T00:00:00Z', endedAt: '2026-01-01T00:10:00Z' });
    await openFocus();
    // The ledger arrives through a live query, and role queries over the whole app are slower in jsdom 27;
    // the default 1 s wait can run out on a loaded runner.
    fireEvent.click(await screen.findByRole('button', { name: 'حذف جلسه' }, { timeout: 5000 }));
    expect(await db.focusSessions.get('session-1')).toBeDefined();
    fireEvent.click(within(screen.getByRole('dialog', { name: 'تأیید تغییر جلسه' })).getByRole('button', { name: 'انصراف' }));
    expect(await db.focusSessions.get('session-1')).toBeDefined();
    fireEvent.click(screen.getByRole('button', { name: 'حذف جلسه' }));
    fireEvent.click(within(screen.getByRole('dialog', { name: 'تأیید تغییر جلسه' })).getByRole('button', { name: 'تأیید' }));
    await waitFor(async () => expect(await db.focusSessions.get('session-1')).toBeUndefined());
  });

  it('rebuilds the plan when the mode changes', async () => {
    await openFocus();

    fireEvent.click(screen.getByRole('button', { name: /بلوک‌های عمیق/ }));

    await waitFor(() => {
      const plan = screen.getByRole('region', { name: 'برنامهٔ جلسه' });
      const chips = within(plan).getAllByRole('button');
      // Four 45-minute blocks with three rests between them.
      expect(chips).toHaveLength(7);
      expect(chips[0]).toHaveAccessibleName(/بلوک 1، 45 دقیقه/);
    });
  });

  it('keeps the no-interruption offer native-only and opt-in', async () => {
    await openFocus();
    // The web build must not pretend it can silence a phone.
    expect(
      screen.queryByRole('switch', { name: 'بدون مزاحمت در جلسه' })
    ).toBeNull();

    await waitFor(async () => {
      const settings = await db.settings.get('default');
      expect(settings?.dndInFocus).toBe(false);
      expect(settings?.autoAdvance).toBe(false);
    });
  });

  it('toggles auto-advance as a real switch and stores the choice', async () => {
    await openFocus();

    const toggle = screen.getByRole('switch', { name: 'ادامهٔ خودکار بخش‌ها' });
    expect(toggle).toHaveAttribute('aria-checked', 'false');

    fireEvent.click(toggle);
    await waitFor(() =>
      expect(screen.getByRole('switch', { name: 'ادامهٔ خودکار بخش‌ها' })).toHaveAttribute(
        'aria-checked',
        'true'
      )
    );
    expect(screen.getByText(/بدون توقف از تمرکز به استراحت/)).toBeInTheDocument();

    await waitFor(async () => {
      const settings = await db.settings.get('default');
      expect(settings?.autoAdvance).toBe(true);
    });
  });
});
