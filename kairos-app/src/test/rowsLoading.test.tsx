import { beforeEach, describe, expect, it } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { AppProvider } from '@/context/AppContext';
import { HabitsPage } from '@/features/habits/HabitsPage';
import { TasksPage } from '@/features/tasks/TasksPage';
import { db } from '@/lib/db';
import { rowsReady, useTasks } from '@/lib/queries';

// "Still reading" and "empty" are different states. An empty state rendered for
// the frames before the first rows arrive reads as content vanishing and coming
// back; R24 replaces it with placeholder rows.

beforeEach(async () => {
  localStorage.clear();
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
});

function Probe({ seen }: { seen: string[] }) {
  const tasks = useTasks();
  seen.push(`${rowsReady('tasks')}:${tasks.length}`);
  return null;
}

describe('loading is not empty', () => {
  it('reports readiness in the same render that receives the first rows, even for an empty table', async () => {
    const seen: string[] = [];
    render(<Probe seen={seen} />);
    expect(seen[0]).toBe('false:0');
    await waitFor(() => expect(seen).toContain('true:0'));
    // Never "ready" before the read finished.
    expect(seen.indexOf('true:0')).toBeGreaterThan(0);
  });

  it('Tasks shows placeholder rows first, then its empty state, never the empty state first', async () => {
    render(<AppProvider><TasksPage /></AppProvider>);
    expect(screen.getByRole('status', { name: 'در حال خواندن داده‌ها' })).toBeInTheDocument();
    expect(screen.queryByText('وظیفه‌ای مطابق فیلتر فعلی یافت نشد')).toBeNull();
    expect(await screen.findByText('وظیفه‌ای مطابق فیلتر فعلی یافت نشد')).toBeInTheDocument();
    expect(screen.queryByRole('status', { name: 'در حال خواندن داده‌ها' })).toBeNull();
  });

  it('Habits shows placeholder rows first, then its empty state', async () => {
    render(<AppProvider><HabitsPage /></AppProvider>);
    expect(screen.getAllByRole('status', { name: 'در حال خواندن داده‌ها' }).length).toBeGreaterThan(0);
    expect(screen.queryByText('هنوز عادتی تعریف نکرده‌اید')).toBeNull();
    expect(await screen.findByText('هنوز عادتی تعریف نکرده‌اید')).toBeInTheDocument();
  });
});
