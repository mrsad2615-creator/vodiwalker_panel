import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import { AppProvider } from '@/context/AppContext';
import { CalendarPage } from '@/features/calendar/CalendarPage';
import { addDays, dateKeyToJalaali, getJalaaliMonthDaysCount, getTodayKey, jalaaliToDateKey, shiftJalaaliMonth } from '@/lib/date';
import { createTask, db } from '@/lib/db';

beforeEach(async () => {
  localStorage.clear();
  await db.transaction('rw', db.tables, () => Promise.all(db.tables.map((table) => table.clear())));
});

const day = (key: string) => document.querySelector<HTMLElement>(`.calendar-day[data-date-key="${key}"]`);

async function focusedDay(key: string) {
  await waitFor(() => expect(document.activeElement).toHaveAttribute('data-date-key', key));
  expect(document.activeElement).toHaveAttribute('aria-pressed', 'true');
  return document.activeElement as HTMLElement;
}

describe('calendar month grid', () => {
  it('moves the selected day with the keyboard (RTL arrows, weeks, months, Home)', async () => {
    render(<AppProvider><CalendarPage /></AppProvider>);
    const today = getTodayKey();
    await waitFor(() => expect(day(today)).not.toBeNull());
    // Exactly one day is a tab stop.
    expect(document.querySelectorAll('.calendar-day[tabindex="0"]')).toHaveLength(1);
    expect(day(today)).toHaveAttribute('tabindex', '0');

    fireEvent.keyDown(day(today)!, { key: 'ArrowLeft' });
    let current = await focusedDay(addDays(today, 1));
    fireEvent.keyDown(current, { key: 'ArrowRight' });
    current = await focusedDay(today);
    fireEvent.keyDown(current, { key: 'ArrowDown' });
    current = await focusedDay(addDays(today, 7));
    fireEvent.keyDown(current, { key: 'ArrowUp' });
    current = await focusedDay(today);

    const j = dateKeyToJalaali(today);
    const next = shiftJalaaliMonth(j.jy, j.jm, 1);
    const sameDayNextMonth = jalaaliToDateKey(next.jy, next.jm, Math.min(j.jd, getJalaaliMonthDaysCount(next.jy, next.jm)));
    fireEvent.keyDown(current, { key: 'PageDown' });
    current = await focusedDay(sameDayNextMonth);
    expect(document.querySelector('.calendar-grid')).toHaveAttribute('data-slide', 'next');
    fireEvent.keyDown(current, { key: 'Home' });
    await focusedDay(today);
    expect(document.querySelector('.calendar-grid')).toHaveAttribute('data-slide', 'prev');
  });

  it('marks workload density on busy days only', async () => {
    const today = getTodayKey();
    for (const title of ['کار اول', 'کار دوم']) {
      await createTask({ title, description: '', dueDate: today, dueTime: null, priority: 'medium', quadrant: 'q2', category: 'work', tags: [], status: 'todo', subtasks: [], recurrence: 'none', reminderEnabled: false, reminderOffsetMin: 0 });
    }
    render(<AppProvider><CalendarPage /></AppProvider>);
    await waitFor(() => expect(day(today)).toHaveAttribute('data-load', '3'));
    const quiet = addDays(today, dateKeyToJalaali(today).jd === 1 ? 1 : -1);
    expect(day(quiet)).toHaveAttribute('data-load', '0');
    expect(screen.getAllByText('تقویم و برنامه‌ریزی')).toHaveLength(1);
  });
});
