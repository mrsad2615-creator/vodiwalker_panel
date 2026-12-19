import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import App from '@/App';
import { SmartLens } from '@/components/intel/SmartLens';
import { addDays, getTodayKey } from '@/lib/date';
import { clearAllUserData, createTask, db, ensureSettings } from '@/lib/db';
import type { Task } from '@/types/domain';
import { completeFirstRun } from '@/test/helpers/firstRun';

/**
 * The smart lens renders the on-device signals of a room. It must work inside
 * the app (with navigation actions) and standalone (pages rendered without the
 * provider, as many tests do), stay quiet for screen readers (no live regions)
 * and always show its evidence behind «چرا؟».
 */

const BASE: Omit<Task, 'id' | 'createdAt' | 'updatedAt' | 'completedAt' | 'completedDate' | 'postponeCount' | 'archived'> = {
  title: 'تمدید قرارداد',
  description: '',
  dueDate: null,
  dueTime: null,
  priority: 'high',
  quadrant: 'q1',
  category: 'work',
  tags: [],
  status: 'todo',
  subtasks: [],
  recurrence: 'none',
  reminderEnabled: false,
  reminderOffsetMin: 0,
};

beforeEach(async () => {
  window.localStorage.clear();
  await clearAllUserData();
  await db.settings.clear();
  await ensureSettings();
});

describe('SmartLens standalone', () => {
  it('names itself, explains every signal and offers no navigation outside the app shell', async () => {
    await createTask({ ...BASE, dueDate: addDays(getTodayKey(), -2) });
    render(<SmartLens section="tasks" />);
    const lens = await screen.findByRole('region', { name: 'لنز هوشمند' });
    expect(within(lens).getByRole('heading', { level: 2, name: 'لنز هوشمند' })).toBeInTheDocument();
    await waitFor(() => expect(lens.querySelector('[data-signal="next-task"]')).not.toBeNull());
    const card = lens.querySelector<HTMLElement>('[data-signal="next-task"]') as HTMLElement;
    expect(card).toHaveAttribute('data-kind', 'suggestion');
    expect(card).toHaveTextContent('تمدید قرارداد');
    expect(card).toHaveTextContent('اطمینان بالا');
    // Evidence is one tap away and names the reasons.
    const why = within(card).getByText('چرا؟');
    expect(why.closest('details')).not.toHaveAttribute('open');
    fireEvent.click(why);
    expect(why.closest('details')).toHaveAttribute('open');
    expect(card).toHaveTextContent('عقب افتاده');
    // Quiet: no live regions, and no navigation without the shell.
    expect(lens.querySelectorAll('[role="status"], [role="alert"], [aria-live]')).toHaveLength(0);
    expect(within(lens).queryAllByRole('button')).toHaveLength(0);
  });

  it('admits when it is still learning instead of guessing', async () => {
    render(<SmartLens section="focus" />);
    const lens = await screen.findByRole('region', { name: 'لنز هوشمند' });
    await waitFor(() => expect(lens.querySelector('[data-signal="ideal-length"]')).toHaveAttribute('data-kind', 'learning'));
    expect(lens.querySelector('[data-signal="ideal-length"]')).toHaveAttribute('data-confidence', 'low');
  });
});

describe('SmartLens in the app', () => {
  it('opens on home after the hero and its action takes you to the room it is about', async () => {
    await createTask({ ...BASE, dueDate: getTodayKey() });
    render(<App />);
    fireEvent.click(screen.getByRole('status', { name: /kairos/i }));
    await completeFirstRun();
    const home = screen.getByTestId('home-ready');
    const lens = await within(home).findByRole('region', { name: 'لنز هوشمند' });
    // Order: the flagship hero first, then the lens.
    const hero = home.querySelector('.flagship-hero') as HTMLElement;
    expect(hero.compareDocumentPosition(lens) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    const next = await waitFor(() => {
      const card = lens.querySelector<HTMLElement>('[data-signal="next-task"]');
      if (!card) throw new Error('waiting for the next-task signal');
      return card;
    });
    fireEvent.click(within(next).getByRole('button', { name: 'باز کردن وظایف' }));
    await waitFor(() => expect(document.documentElement.dataset.section).toBe('tasks'));
  }, 60_000);
});
