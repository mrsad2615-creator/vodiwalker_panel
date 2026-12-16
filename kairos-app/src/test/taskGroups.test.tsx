import { beforeEach, describe, expect, it } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { AppProvider } from '@/context/AppContext';
import { TasksPage } from '@/features/tasks/TasksPage';
import { createTask, db } from '@/lib/db';
import { addDays, getTodayKey } from '@/lib/date';

const taskInput = {
  description: '', dueTime: null, priority: 'medium' as const, quadrant: 'q2' as const,
  category: 'work' as const, tags: [], status: 'todo' as const, subtasks: [], recurrence: 'none' as const,
  reminderEnabled: false, reminderOffsetMin: 0,
};

beforeEach(async () => {
  localStorage.clear();
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
});

describe('task due-date groups', () => {
  it('keeps task completion state available as a pressed state to assistive technology', async () => {
    await createTask({ ...taskInput, title: 'تکمیل قابل دسترس', dueDate: getTodayKey() });
    render(<AppProvider><TasksPage /></AppProvider>);
    const completion = await screen.findByRole('button', { name: /^تکمیل تکمیل قابل دسترس$/ });
    expect(completion).toHaveAttribute('aria-pressed', 'false');
    fireEvent.click(completion);
    await waitFor(() => expect(screen.getByRole('button', { name: 'بازگرداندن تکمیل قابل دسترس' })).toHaveAttribute('aria-pressed', 'true'));
  });

  it('keeps overdue, today and upcoming work distinct with their own visual hierarchy', async () => {
    const today = getTodayKey();
    await Promise.all([
      createTask({ ...taskInput, title: 'کار عقب‌افتاده', dueDate: addDays(today, -1) }),
      createTask({ ...taskInput, title: 'کار امروز', dueDate: today }),
      createTask({ ...taskInput, title: 'کار پیش‌رو', dueDate: addDays(today, 2) }),
    ]);

    const { container } = render(<AppProvider><TasksPage /></AppProvider>);
    await waitFor(() => expect(container.querySelector('#tasks-group-upcoming')).not.toBeNull());

    const overdue = container.querySelector('#tasks-group-overdue');
    const dueToday = container.querySelector('#tasks-group-today');
    const upcoming = container.querySelector('#tasks-group-upcoming');
    expect(overdue).toHaveClass('tasks-list-group--overdue');
    expect(dueToday).toHaveClass('tasks-list-group--today');
    expect(upcoming).toHaveClass('tasks-list-group--upcoming');
    expect(within(overdue as HTMLElement).getByText('کار عقب‌افتاده')).toBeInTheDocument();
    expect(within(dueToday as HTMLElement).getByText('کار امروز')).toBeInTheDocument();
    expect(within(upcoming as HTMLElement).getByText('کار پیش‌رو')).toBeInTheDocument();
    expect(within(overdue as HTMLElement).getByText('مهلت گذشته · نیازمند بازتنظیم اولویت')).toBeInTheDocument();
    expect(within(dueToday as HTMLElement).getByText('تمرکز این روز · کارهای زمان‌دار')).toBeInTheDocument();
  });
});
